package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode

/**
 * Builds the quantities table for a [PlanState] by calling the existing engine once per
 * type and the existing BBS and BOQ generators once per placed element.
 * No design formula lives here and no price is applied.
 *
 * A type whose design call throws gets a visible [TypeFailure]; its elements add nothing
 * to the totals, and [PlanQuantityTable.complete] is false.
 */
class PlanQuantities(private val engine: CalculatorEngine) {

    data class ElementRow(
        val mark: String,
        val kind: PlanElementKind,
        val typeName: String,
        val concreteM3: Double,
        val formworkM2: Double,
        val bbsSteelKg: Double,
        /** False when the design result is not a confirmed pass: the row is a quantity only. */
        val designConfirmed: Boolean,
        /** How many storeys this row covers. A footing is one-off and covers one. */
        val storeyCount: Int = 1,
        /** The height the row's volumes were computed over, mm: the sum of the storeys it covers. */
        val heightMm: Double = 0.0,
        /**
         * Why part of the row could not be computed, naming the storey that is short of a number; null when the
         * row is whole. A row that says which storey has no structural depth tells the engineer what to type.
         */
        val reason: String? = null
    )

    data class DiameterRow(val diameterMm: Int, val barCount: Int, val lengthM: Double, val weightKg: Double)

    /** One room on a storey: its number there, its type and its area from the grid. */
    data class RoomRow(val index: Int, val type: RoomType, val areaM2: Double)

    /**
     * The rooms of one storey, with the two figures a later price needs: the storey's total area and how many of
     * its rooms are bathrooms. Only storeys that exist appear here, so an area is never totalled without the
     * storey it belongs to.
     */
    data class StoreyAreas(val storeyId: Int, val areaM2: Double, val bathrooms: Int, val rooms: List<RoomRow>)

    data class TypeFailure(val typeName: String, val reason: String)

    data class PlanQuantityTable(
        val elements: List<ElementRow>,
        val bbs: List<BbsEntry>,
        val byDiameter: List<DiameterRow>,
        val totalConcreteM3: Double,
        val totalFormworkM2: Double,
        val totalBbsSteelKg: Double,
        val failures: List<TypeFailure>,
        /** The areas of every storey that exists, in storey order. Empty when the plan has no storey. */
        val storeys: List<StoreyAreas> = emptyList(),
        /**
         * Set when nothing about the columns could be computed at all, with the reason. Null when the plan has
         * no columns or when they were computed.
         */
        val blockedReason: String? = null,
        /** Designed plan size (width, depth) per column type id, mm, from the design result. */
        val columnSizes: Map<String, Pair<Double, Double>> = emptyMap(),
        /** Designed plan size (length, width) per footing type id, mm, from the design result. */
        val footingSizes: Map<String, Pair<Double, Double>> = emptyMap(),
        /**
         * What the take-off states about the cover the columns were sized on, one sentence per code the plan
         * designs, empty when no column was designed. The plan collects no exposure class, so the cover is the
         * engine constant and this says so; a reader who sees the steel but not this sentence has no way to tell
         * which cover produced it.
         */
        val columnCoverStatements: List<String> = emptyList()
    ) {
        val complete: Boolean
            get() = failures.isEmpty() && blockedReason == null && elements.none { it.reason != null }

        /**
         * True when there is nothing to total: the plan holds no element that produced a quantity and no
         * type failed to design.
         *
         * The page prints a sentence for this case instead of a total row of zeros, and the decision lives
         * here rather than in the screen so every reader of the table decides it the same way. A plan whose
         * every placed type failed is not this case: it has failures to show and no totals either.
         */
        val nothingPlaced: Boolean
            get() = elements.isEmpty() && failures.isEmpty() && blockedReason == null
    }

    fun compute(state: PlanState): PlanQuantityTable {
        val rows = ArrayList<ElementRow>()
        val bbs = ArrayList<BbsEntry>()
        val failures = ArrayList<TypeFailure>()
        // A column is designed per clear height, so two storeys of the same clear height share one design call.
        val colCache = HashMap<Pair<String, Double>, Result<CalculatorEngine.ColumnResult>>()
        val ftgCache = HashMap<String, Result<CalculatorEngine.FootingResult>>()
        var blocked: String? = null
        // The codes whose columns this table actually designed, so the cover statement below names only what it
        // applies to: a plan with no column gets no sentence about a column's cover.
        val designedColumnCodes = LinkedHashSet<DesignCode>()

        for (e in state.elements) {
            val mark = state.markOf(e)
            when (e.kind) {
                PlanElementKind.COLUMN -> {
                    val t = state.columnType(e.typeId) ?: continue
                    if (state.storeys.isEmpty()) {
                        // A column's height is the storeys it runs through. With no storey there is no height,
                        // and a height nobody entered is exactly what this table must not carry.
                        blocked = BLOCKED_NO_STOREY
                        continue
                    }
                    var concrete = 0.0
                    var formwork = 0.0
                    var steel = 0.0
                    var confirmed = true
                    var designFailed = false
                    val missingDepth = ArrayList<String>()
                    for (st in state.storeys) {
                        // Volumes are geometry: his section over his storey height, with or without a design.
                        val section = BoqEstimator.columnSectionRows(t.widthMm, t.depthMm, st.heightMm / 1000.0, mark)
                        concrete += section.firstOrNull { it.unit == "m3" }?.quantity ?: 0.0
                        formwork += section.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0
                        val clear = st.clearHeightMm
                        if (clear == null) {
                            // No structural depth: no clear height, so no slenderness and no bars for this
                            // storey. The volumes above still stand and the row names the storey.
                            confirmed = false
                            missingDepth += "storey ${st.id}"
                            continue
                        }
                        val res = colCache.getOrPut(t.id to clear) { runCatching { designColumn(t, clear) } }
                        res.onFailure { addFailure(failures, t.name, it) }
                        val r = res.getOrNull()
                        // A type that cannot be designed at all gets a failure line and no row, as before: a row of
                        // volumes for a section the engine refused would be a number nobody stands behind.
                        if (r == null) { confirmed = false; designFailed = true; continue }
                        // The bars run the physical height of the storey; the design used the clear height.
                        val entries = runCatching {
                            BbsGenerator.generateColumnBbs(mark, r, st.heightMm, fcuMpa = t.fcuMpa, fyMpa = t.fyMpa)
                        }.onFailure { addFailure(failures, t.name, it) }.getOrNull()
                        if (entries == null) { confirmed = false; designFailed = true; continue }
                        bbs += entries
                        steel += entries.sumOf { it.totalWeightKg }
                        if (!r.confirmedSafe) confirmed = false
                    }
                    if (designFailed) continue
                    designedColumnCodes += t.code
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = concrete,
                        formworkM2 = formwork,
                        bbsSteelKg = steel,
                        designConfirmed = confirmed,
                        storeyCount = state.storeys.size,
                        heightMm = state.totalHeightMm,
                        reason = if (missingDepth.isEmpty()) null else
                            "no structural depth on ${missingDepth.joinToString(", ")}: slenderness and steel were not computed there"
                    )
                }
                // A beam's span is the segment it sits on, and its volume is its own section over that length. Its
                // steel is not here: the beam page designs it, and a steel number this table invented would be the
                // page's number without the page's check.
                PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> {
                    val t = state.beamType(e.typeId) ?: continue
                    val lengthM = state.beamLengthMm(e) / 1000.0
                    if (lengthM <= 0.0) continue
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = t.widthMm / 1000.0 * t.depthMm / 1000.0 * lengthM,
                        formworkM2 = (2.0 * t.depthMm / 1000.0 + t.widthMm / 1000.0) * lengthM,
                        bbsSteelKg = 0.0,
                        designConfirmed = false,
                        reason = STEEL_NOT_DESIGNED_HERE
                    )
                }
                PlanElementKind.HORDI -> {
                    val t = state.hordiType(e.typeId) ?: continue
                    val areaM2 = state.bayAreaM2(e.gridI, e.gridJ)
                    if (areaM2 <= 0.0) continue
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = areaM2 * t.totalThicknessMm / 1000.0,
                        formworkM2 = areaM2,
                        bbsSteelKg = 0.0,
                        designConfirmed = false,
                        reason = STEEL_NOT_DESIGNED_HERE
                    )
                }
                // A raft covers the plot, so its area is the plot's and its formwork is the edge it exposes.
                PlanElementKind.RAFT -> {
                    val t = state.raftType(e.typeId) ?: continue
                    val areaM2 = state.plotAreaM2
                    if (areaM2 <= 0.0) continue
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = areaM2 * t.thicknessMm / 1000.0,
                        formworkM2 = state.plotPerimeterM * t.thicknessMm / 1000.0,
                        bbsSteelKg = 0.0,
                        designConfirmed = false,
                        reason = STEEL_NOT_DESIGNED_HERE
                    )
                }
                PlanElementKind.FOOTING -> {
                    val t = state.footingType(e.typeId) ?: continue
                    val res = ftgCache.getOrPut(t.id) { runCatching { designFooting(t) } }
                    res.onFailure { addFailure(failures, t.name, it) }
                    val r = res.getOrNull() ?: continue
                    val entries = runCatching { BbsGenerator.generateFootingBbs(mark, r) }
                        .onFailure { addFailure(failures, t.name, it) }.getOrNull() ?: continue
                    val boq = BoqEstimator.footingRows(r, mark)
                    bbs += entries
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                        formworkM2 = boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0,
                        bbsSteelKg = entries.sumOf { it.totalWeightKg },
                        designConfirmed = r.isSafe
                    )
                }
            }
        }

        val byDia = bbs.groupBy { it.diameter }.map { (d, list) ->
            DiameterRow(
                d,
                list.sumOf { it.count },
                list.sumOf { it.count * it.totalLengthPerBar } / 1000.0,
                list.sumOf { it.totalWeightKg }
            )
        }.sortedBy { it.diameterMm }

        return PlanQuantityTable(
            elements = rows,
            bbs = bbs,
            byDiameter = byDia,
            totalConcreteM3 = rows.sumOf { it.concreteM3 },
            totalFormworkM2 = rows.sumOf { it.formworkM2 },
            totalBbsSteelKg = rows.sumOf { it.bbsSteelKg },
            failures = failures.distinct(),
            blockedReason = blocked,
            storeys = state.storeys.map { st ->
                val rooms = st.rooms.mapIndexed { i, r -> RoomRow(i + 1, r.type, state.grid.roomAreaM2(r)) }
                StoreyAreas(
                    storeyId = st.id,
                    areaM2 = rooms.sumOf { it.areaM2 },
                    bathrooms = rooms.count { it.type == RoomType.BATHROOM },
                    rooms = rooms
                )
            },
            // One entry per type, whichever of its clear heights was designed last.
            columnSizes = colCache.mapNotNull { (k, v) -> v.getOrNull()?.let { k.first to (it.width to it.depth) } }
                .toMap(),
            footingSizes = ftgCache.mapNotNull { (k, v) -> v.getOrNull()?.let { k to (it.length to it.width) } }.toMap(),
            columnCoverStatements = designedColumnCodes.map {
                com.civileg.app.domain.calculations.column.ColumnCover.planStatement(it)
            }
        )
    }

    private fun designColumn(t: ColumnTypeDef, clearHeightMm: Double) = engine.designColumn(
        width = t.widthMm, depth = t.depthMm, pu = t.puKn,
        fcu = t.fcuMpa, fy = t.fyMpa, code = t.code, clearHeight = clearHeightMm,
        // Stated, not defaulted: the plan collects no exposure class and no durability row, so it takes the code's
        // constant cover - ColumnCover.mm, 40 mm for ECP and ACI and 50 mm for SBC - and the take-off prints
        // ColumnCover.planStatement so a reader knows which cover the steel beside it was sized on. Passing null
        // here is the decision, and the sentence is what says so; giving this parameter a default instead is what
        // let the omission go unstated.
        ecpCover = null
    )

    private fun designFooting(t: FootingTypeDef) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = t.pKn, ps = t.serviceKn, fcu = t.fcuMpa, fy = t.fyMpa, soil = t.soilKpa,
        colB = t.colBMm, colT = t.colTMm, code = t.code,
        // The take-off states the cover it measures the footing on: the app's rule for a member cast in ground. It used
        // to come from the engine's own default, which is the same number stated somewhere the take-off could not show.
        coverMm = if (t.code == DesignCode.ECP) com.civileg.app.domain.calculations.base.FootingCover.ECP_DEFAULT_MM else null
    )

    private fun addFailure(list: MutableList<TypeFailure>, name: String, e: Throwable) {
        list += TypeFailure(name, e.message ?: e.javaClass.simpleName)
    }

    companion object {
        /**
         * Why a beam, hordi or raft row carries no steel, in the words the page prints.
         *
         * The row is a quantity, not a design: concrete and formwork are geometry the plan holds, and steel comes
         * from the page that designs the element. A zero in the steel column would read as a measured zero, and the
         * page's own sentence already tells the reader that the totals exclude the rows that are short.
         */
        const val STEEL_NOT_DESIGNED_HERE =
            "concrete and formwork only: the steel comes from the page that designs this element, and that design has not been run on it"

        /** The one reason a plan with columns and no storey can give, in the words the page prints. */
        const val BLOCKED_NO_STOREY =
            "No storey yet: a column's height is the storeys it runs through, so add a storey with its height and its structural depth"
    }
}
