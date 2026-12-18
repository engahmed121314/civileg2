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
        val reason: String? = null,
        /** True when the design load came from the plan's take-down, not the number typed on the type. */
        val loadFromPlan: Boolean = false,
        /** The factored load the design ran on, kN. */
        val designLoadKn: Double = 0.0,
        /** The service load the design ran on, kN; footings only. */
        val designServiceKn: Double? = null,
        /** The element that governed its type's design, when the take-down gave the load. */
        val governingMark: String? = null,
        /**
         * The engine's own refusal for this element, naming the inputs it did not get; null when the design
         * passed. It is the engine's string, not this file's wording, so a renderer that prints it says exactly
         * what the design said and cannot form a second opinion about the same element.
         */
        val refusal: String? = null,
        /** The highest check the design reported as a share of its capacity; null when no ratio was formed. */
        val utilization: Double? = null,
        /** The designed section, mm: width x depth for a column, length x width for a footing. */
        val widthMm: Double? = null,
        val depthMm: Double? = null,
        /** The reinforcement the design reported, in the engine's own notation. Empty when it reported none. */
        val reinforcement: String = "",
        /** The element's cost from the rates the engineer typed; null when a rate it needs has not been entered. */
        val cost: Double? = null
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
        val footingSizes: Map<String, Pair<Double, Double>> = emptyMap()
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

    fun compute(state: PlanState, takeDown: PlanLoadPath.Result? = null): PlanQuantityTable {
        // A type is one section for every element that uses it, so its design runs on the heaviest element of
        // that type. With no take-down the typed number on the type stands, exactly as before.
        val columnGoverning = takeDown?.let { PlanLoadPath.governingColumnLoads(state, it) }.orEmpty()
        val footingGoverning = takeDown?.let { PlanLoadPath.governingFootingLoads(state, it) }.orEmpty()
        val rows = ArrayList<ElementRow>()
        val bbs = ArrayList<BbsEntry>()
        val failures = ArrayList<TypeFailure>()
        // A column is designed per clear height, so two storeys of the same clear height share one design call.
        val colCache = HashMap<Pair<String, Double>, Result<CalculatorEngine.ColumnResult>>()
        val ftgCache = HashMap<String, Result<CalculatorEngine.FootingResult>>()
        var blocked: String? = null

        for (e in state.elements) {
            val mark = state.markOf(e)
            when (e.kind) {
                PlanElementKind.COLUMN -> {
                    val t = state.columnType(e.typeId) ?: continue
                    val governing = columnGoverning[t.id]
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
                    var refusal: String? = null
                    // The row prints one section and one bar set for the whole column, and the storeys can
                    // disagree: a column with a different clear height per storey is designed once per height.
                    // The result reported is the governing one - the storey with the highest utilization - so
                    // the row shows the design a reviewer has to look at, rather than whichever storey happened
                    // to be designed last.
                    var governingStorey: CalculatorEngine.ColumnResult? = null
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
                        val res = colCache.getOrPut(t.id to clear) { runCatching { designColumn(t, clear, governing?.factoredKn ?: t.puKn) } }
                        res.onFailure { addFailure(failures, t.name, it) }
                        val r = res.getOrNull()
                        // A type that cannot be designed at all gets a failure line and no row, as before: a row of
                        // volumes for a section the engine refused would be a number nobody stands behind.
                        if (r == null) { confirmed = false; designFailed = true; continue }
                        // The engine's own words for a design it could not assess, kept for the renderer. A design
                        // that was assessed and failed a check has no refusal: it has a verdict, and a different one.
                        if (refusal == null && !r.confirmedSafe && r.slendernessNotAssessedInputs.isNotBlank()) {
                            refusal = r.slendernessNotAssessedInputs
                        }
                        val candidate = columnUtilization(r) ?: -1.0
                        val current = governingStorey?.let { columnUtilization(it) } ?: -1.0
                        if (governingStorey == null || candidate > current) governingStorey = r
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
                    rows += ElementRow(
                        mark, e.kind, t.name,
                        concreteM3 = concrete,
                        formworkM2 = formwork,
                        bbsSteelKg = steel,
                        designConfirmed = confirmed,
                        storeyCount = state.storeys.size,
                        heightMm = state.totalHeightMm,
                        reason = if (missingDepth.isEmpty()) null else
                            "no structural depth on ${missingDepth.joinToString(", ")}: slenderness and steel were not computed there",
                        loadFromPlan = governing != null,
                        designLoadKn = governing?.factoredKn ?: t.puKn,
                        governingMark = governing?.mark,
                        refusal = refusal,
                        utilization = governingStorey?.let { columnUtilization(it) },
                        widthMm = governingStorey?.width,
                        depthMm = governingStorey?.depth,
                        reinforcement = governingStorey?.let { columnReinforcement(it) }.orEmpty(),
                        cost = elementCost(state, concrete, steel, formwork)
                    )
                }
                PlanElementKind.FOOTING -> {
                    val t = state.footingType(e.typeId) ?: continue
                    val governing = footingGoverning[t.id]
                    val pu = governing?.factoredKn ?: t.pKn
                    val ps = governing?.serviceKn ?: t.serviceKn
                    val res = ftgCache.getOrPut(t.id) { runCatching { designFooting(t, pu, ps) } }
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
                        designConfirmed = r.isSafe,
                        loadFromPlan = governing != null,
                        designLoadKn = pu,
                        designServiceKn = ps,
                        governingMark = governing?.mark,
                        utilization = r.utilizationRatio.takeIf { it > 0.0 },
                        widthMm = r.length,
                        depthMm = r.width,
                        reinforcement = footingReinforcement(r),
                        cost = elementCost(
                            state,
                            boq.firstOrNull { it.unit == "m3" }?.quantity ?: r.concreteVolume,
                            entries.sumOf { it.totalWeightKg },
                            boq.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0
                        )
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
            footingSizes = ftgCache.mapNotNull { (k, v) -> v.getOrNull()?.let { k to (it.length to it.width) } }.toMap()
        )
    }

    /**
     * The highest of the ratios the column design reported: axial against axial capacity, and each moment
     * against its capacity. Null when none of them could be formed - a ratio that was never formed is not zero.
     */
    private fun columnUtilization(r: CalculatorEngine.ColumnResult): Double? {
        val ratios = ArrayList<Double>(3)
        if (r.axialCapacity > 0.0) ratios += r.appliedAxial / r.axialCapacity
        if (r.mxCapacity > 0.0) ratios += r.mx / r.mxCapacity
        if (r.myCapacity > 0.0) ratios += r.my / r.myCapacity
        return ratios.maxOrNull()
    }

    private fun columnReinforcement(r: CalculatorEngine.ColumnResult): String {
        val main = r.reinforcement
        val stirrup = r.stirrups
        val mainText = if (main.numBars > 0) "${main.numBars}\u00D8${main.diameter}" else ""
        val stirrupText = if (stirrup.diameter > 0) "\u00D8${stirrup.diameter}@${stirrup.spacing.toInt()}" else ""
        return listOf(mainText, stirrupText).filter { it.isNotEmpty() }.joinToString(" + ")
    }

    private fun footingReinforcement(r: CalculatorEngine.FootingResult): String {
        val bottom = r.reinforcementBottom
        val main = if (bottom.numBars > 0) "${bottom.numBars}\u00D8${bottom.diameter}" else ""
        val mesh = if (r.barsX > 0 && r.barDiameter > 0) "${r.barsX}\u00D8${r.barDiameter} x ${r.barsY}\u00D8${r.barDiameter}" else ""
        return listOf(main, mesh).filter { it.isNotEmpty() }.distinct().joinToString(" + ")
    }

    /**
     * An element's cost from the three rates the plan carries, by the same rule PlanBoq prices with: a rate
     * that has not been entered leaves the cost null rather than summing the rates that were.
     */
    private fun elementCost(state: PlanState, concreteM3: Double, steelKg: Double, formworkM2: Double): Double? {
        val prices = state.prices
        val concreteRate = prices.concretePerM3?.takeIf { it > 0.0 }
        val steelRate = prices.steelPerTon?.takeIf { it > 0.0 }
        val formworkRate = prices.formworkPerM2?.takeIf { it > 0.0 }
        var cost = 0.0
        if (concreteM3 > 0.0) {
            if (concreteRate == null) return null
            cost += concreteM3 * concreteRate
        }
        if (steelKg > 0.0) {
            if (steelRate == null) return null
            cost += steelKg / 1000.0 * steelRate
        }
        if (formworkM2 > 0.0) {
            if (formworkRate == null) return null
            cost += formworkM2 * formworkRate
        }
        return cost
    }

    /**
     * The column design, with the bracing condition and the end ratios passed through exactly as the type
     * carries them. All three are null until the engineer enters them, and null stays null: an unstated
     * condition is reported as no verdict, never filled in with a default that would put a slenderness into a
     * design nobody chose.
     */
    private fun designColumn(t: ColumnTypeDef, clearHeightMm: Double, puKn: Double) = engine.designColumn(
        width = t.widthMm, depth = t.depthMm, pu = puKn,
        fcu = t.fcuMpa, fy = t.fyMpa, code = t.code, clearHeight = clearHeightMm,
        bracing = t.bracing, alpha1 = t.alpha1, alpha2 = t.alpha2
    )

    private fun designFooting(t: FootingTypeDef, puKn: Double, serviceKn: Double) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        // The loads are the take-down's, not the type's: the footing is designed on what the column above it
        // actually carries. The cover stays as master states it.
        p = puKn, ps = serviceKn, fcu = t.fcuMpa, fy = t.fyMpa, soil = t.soilKpa,
        colB = t.colBMm, colT = t.colTMm, code = t.code,
        // The take-off states the cover it measures the footing on: the app's rule for a member cast in ground. It used
        // to come from the engine's own default, which is the same number stated somewhere the take-off could not show.
        coverMm = if (t.code == DesignCode.ECP) com.civileg.app.domain.calculations.base.FootingCover.ECP_DEFAULT_MM else null
    )

    private fun addFailure(list: MutableList<TypeFailure>, name: String, e: Throwable) {
        list += TypeFailure(name, e.message ?: e.javaClass.simpleName)
    }

    companion object {
        /** The one reason a plan with columns and no storey can give, in the words the page prints. */
        const val BLOCKED_NO_STOREY =
            "No storey yet: a column's height is the storeys it runs through, so add a storey with its height and its structural depth"
    }
}
