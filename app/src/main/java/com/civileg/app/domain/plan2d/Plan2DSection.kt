package com.civileg.app.domain.plan2d

import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices
import kotlin.math.max

/**
 * The cross-section on the building's facade: the columns of one grid line, the beams and slabs of every floor,
 * and the footings below them, each drawn with the reinforcement its own design produced.
 *
 * Three rules hold this file together, and every one of them exists because a drawing that breaks it reads as a
 * fact about the building that nobody computed:
 *
 * 1. No number here is a design number. Sections, bars, safety and quantities are read from the result the engine
 *    returned for that member, and a member the engine did not design carries no number at all - its card says
 *    which input is missing.
 * 2. The loads are the ones the app already designs with. The slab page seeds 2.5 dead and 3.0 live kN/m2 and the
 *    beam page 15.0 dead and 10.0 live kN/m, so the section uses those same standards, keeps them in
 *    [SectionSettings] where they are editable, and the card prints the pair it used.
 * 3. A cost is priced only from the rates the engineer typed on the plan ([PlanState.prices]). A member with a
 *    missing rate is NOT PRICED, never a partial sum: a total he did not put a price behind reads as his and is not.
 *
 * Levels: the plan's own storeys decide the floor heights where they exist, because the column designs were
 * computed against them. A plan with no storey yet falls back to [SectionSettings.storeyHeightMm], the standard
 * height, and the page says so. The foundation depth has no home in the plan, so it always comes from the settings.
 */
class Plan2DSection(private val engine: CalculatorEngine) {

    /** Where a member sits in the drawing, in model millimetres. y is up: ground is 0.0 and a footing is negative. */
    data class SectionRect(val x0Mm: Double, val y0Mm: Double, val x1Mm: Double, val y1Mm: Double) {
        val widthMm: Double get() = x1Mm - x0Mm
        val heightMm: Double get() = y1Mm - y0Mm

        fun contains(xMm: Double, yMm: Double, toleranceMm: Double = 0.0): Boolean =
            xMm >= x0Mm - toleranceMm && xMm <= x1Mm + toleranceMm &&
                yMm >= y0Mm - toleranceMm && yMm <= y1Mm + toleranceMm
    }

    /** One drawn bar line. [group] says which bars of the design it stands for, so the card can name them. */
    data class SectionBar(
        val group: BarGroup,
        val diameterMm: Int,
        val count: Int,
        val x0Mm: Double,
        val y0Mm: Double,
        val x1Mm: Double,
        val y1Mm: Double
    )

    /**
     * Which bars a drawn line stands for. The labels are keys, not text: each surface prints them in its own
     * language, the way the rest of the app does.
     */
    enum class BarGroup { COLUMN_MAIN, COLUMN_TIE, BEAM_TOP, BEAM_BOTTOM, BEAM_STIRRUP, SLAB_MAIN, SLAB_SECONDARY, SLAB_TOP, FOOTING_BOTTOM }

    /** Why a member carries no design. Each one names an input the engineer can supply. */
    enum class Gap {
        /** The plan has no grid yet, so there is no facade to cut. */
        NO_GRID,
        /** No column sits on the section line, so there is nothing to cut through. */
        NO_COLUMN_ON_LINE,
        /** The storey has no structural depth, so there is no clear height and no floor thickness. */
        NO_STOREY_DEPTH,
        /** No column type on the plan, so no strength or load was ever entered to design with. */
        NO_MATERIALS,
        /** The engine refused the member; its own message is on the card. */
        ENGINE_REFUSED,
        /** A rate the card's cost line needs was not typed on the plan. */
        NOT_PRICED
    }

    /**
     * One check the engine returned that did not pass, with the numbers it compared.
     *
     * [name] is the engine's own label for the check, never one invented here: the card's job is to say which check
     * failed, and a name this file made up would point the engineer at a check nobody ran.
     */
    data class FailingCheck(
        val name: String,
        val value: Double? = null,
        val limit: Double? = null,
        val unit: String = "",
        /** The engine's own reason when the check produced no number to compare, in both languages. */
        val noteAr: String? = null,
        val noteEn: String? = null
    )

    sealed interface Verdict {
        data object Safe : Verdict
        /**
         * A design result exists and a check in it did not pass. [failing] names those checks; it is empty only when
         * the engine itself named none, and the card then says the result failed without inventing a check.
         */
        data class NotSafe(val failing: List<FailingCheck> = emptyList()) : Verdict
        /** No verdict, and why. Never rendered as a pass. */
        data class NotDesigned(val gap: Gap, val engineMessage: String? = null) : Verdict
    }

    /** What a member's quantities are, and what pricing them needs. [amount] is null unless every rate is there. */
    data class Cost(
        val concreteM3: Double = 0.0,
        val steelKg: Double = 0.0,
        val formworkM2: Double = 0.0,
        val concreteRate: Double? = null,
        val steelRate: Double? = null,
        val formworkRate: Double? = null
    ) {
        /** The rates a priced amount still needs. Empty when the amount is priced. */
        val missingRates: List<RateKind>
            get() = buildList {
                if (concreteM3 > 0.0 && concreteRate == null) add(RateKind.CONCRETE)
                if (steelKg > 0.0 && steelRate == null) add(RateKind.STEEL)
                if (formworkM2 > 0.0 && formworkRate == null) add(RateKind.FORMWORK)
            }

        val amount: Double?
            get() = if (missingRates.isNotEmpty()) null
            else concreteM3 * (concreteRate ?: 0.0) + steelKg / 1000.0 * (steelRate ?: 0.0) + formworkM2 * (formworkRate ?: 0.0)

        companion object {
            fun of(prices: MaterialPrices, concreteM3: Double, steelKg: Double, formworkM2: Double) = Cost(
                concreteM3 = concreteM3,
                steelKg = steelKg,
                formworkM2 = formworkM2,
                concreteRate = prices.concretePerM3,
                steelRate = prices.steelPerTon,
                formworkRate = prices.formworkPerM2
            )
        }
    }

    enum class RateKind { CONCRETE, STEEL, FORMWORK }

    /** The checks of one result that did not pass, as the engine returned them. */
    private fun failingChecks(checks: List<CalculatorEngine.DesignSafetyCheck>): List<FailingCheck> =
        checks.filter { !it.isSafe }.map { FailingCheck(it.name, it.value, it.limit, it.unit) }

    /**
     * Everything a card prints about one member. Every field is either a number the engine returned or null; a
     * null field is left off the card rather than printed as a zero.
     */
    data class Facts(
        val widthMm: Double? = null,
        val depthMm: Double? = null,
        val thicknessMm: Double? = null,
        val lengthMm: Double? = null,
        val spanMm: Double? = null,
        val heightMm: Double? = null,
        /** The loads this member was designed on, in the unit its own page takes them in. */
        val deadLoad: Double? = null,
        val liveLoad: Double? = null,
        val loadIsPerMetre: Boolean = false,
        /** Slab: the thickness the design was run at, and the minimum the design requires. */
        val requiredThicknessMm: Double? = null,
        /** Bar lines by group: what the drawing shows, one entry per group with the design's own count and diameter. */
        val bars: List<SectionBar> = emptyList(),
        val verdict: Verdict = Verdict.NotDesigned(Gap.NO_MATERIALS),
        /**
         * The safety ratio the member's own design reported, or null when it reported none. Read from the result and
         * never formed here: the plan prints the same ratio from the same design, and two pages forming their own
         * would print two numbers for one column.
         */
        val utilization: Double? = null,
        /** What the plan flags on this member, from the thresholds it marks there. */
        val risks: List<PlanElementReport.Risk> = emptyList(),
        val cost: Cost = Cost()
    ) {
        /** The ratio as the drawing prints it, in the plan's one number format, or null when there is none. */
        val ratioText: String? get() = utilization?.let { PlanDrawing.ratioFmt(it) }
    }

    data class Member(
        val id: String,
        val kind: Kind,
        val mark: String,
        val storeyId: Int?,
        val rect: SectionRect,
        val facts: Facts
    )

    enum class Kind { COLUMN, BEAM, SLAB, FOOTING }

    /** A floor level the drawing prints on the facade. [yMm] is measured from ground. */
    data class Level(val label: String, val yMm: Double, val isStandardHeight: Boolean = false)

    /** The whole section: what to draw, what to label, and what could not be built. */
    data class Drawing(
        val members: List<Member>,
        val levels: List<Level>,
        val foundationDepthMm: Double,
        val totalHeightMm: Double,
        val minXMm: Double,
        val maxXMm: Double,
        val minYMm: Double,
        val maxYMm: Double,
        /** Set when the storey heights came from the standard setting because the plan has no storey. */
        val storeyHeightFromSettings: Boolean = false,
        /** Page-level reasons, for a section that could not be cut at all. */
        val gaps: List<Gap> = emptyList(),
        /**
         * The columns on the section line the plan places no footing under.
         *
         * The drawing has nothing at the foundation level under those columns, because the plan has no footing there
         * and a footing this page invented would be a member nobody designed. The page names the column instead, so a
         * reader sees the reason rather than an empty space at the bottom of the drawing.
         */
        val missingFootingMarks: List<String> = emptyList(),
        /** The settings this drawing was built with, so the page can show the numbers it used. */
        val settings: SectionSettings = SectionSettings()
    )

    /**
     * Builds the section along the first grid line that carries columns.
     *
     * The line is chosen from the plan, not from a constant: a facade through a line with nothing on it would be a
     * drawing of an empty plot. When several lines carry columns the first is used and the page names it.
     */
    fun build(state: PlanState, settings: SectionSettings = SectionSettings()): Drawing {
        if (state.grid.isEmpty) {
            return Drawing(
                members = emptyList(), levels = emptyList(), foundationDepthMm = settings.foundationDepthMm,
                totalHeightMm = 0.0, minXMm = 0.0, maxXMm = 0.0, minYMm = -settings.foundationDepthMm, maxYMm = 0.0,
                gaps = listOf(Gap.NO_GRID), settings = settings
            )
        }
        val columns = state.elements.filter { it.kind == PlanElementKind.COLUMN }
        val line = columns.minOfOrNull { it.gridJ }
        if (line == null) {
            return Drawing(
                members = emptyList(), levels = emptyList(), foundationDepthMm = settings.foundationDepthMm,
                totalHeightMm = 0.0, minXMm = 0.0, maxXMm = state.grid.xLines.lastOrNull() ?: 0.0,
                minYMm = -settings.foundationDepthMm, maxYMm = 0.0,
                gaps = listOf(Gap.NO_COLUMN_ON_LINE), settings = settings
            )
        }
        val onLine = columns.filter { it.gridJ == line }.sortedBy { it.gridI }
        val storeys = storeysFor(state, settings)
        val storeyHeightFromSettings = state.storeys.isEmpty()
        val materials = materialsOf(state)

        val members = ArrayList<Member>()
        val xLines = state.grid.xLines

        // Column designs are cached per (type, clear height), exactly as the plan's quantity table caches them: two
        // storeys of one clear height are one design call, and a design is never run twice for one question.
        val columnDesigns = HashMap<Pair<String, Double>, Result<CalculatorEngine.ColumnResult>>()
        val footingDesigns = HashMap<String, Result<CalculatorEngine.FootingResult>>()

        // Column extents: each column runs from the footing's top to the top of the last storey, and it is drawn once
        // over its whole height while its design is per storey.
        var base = 0.0
        val storeyBands = ArrayList<Triple<Storey, Double, Double>>()
        for (st in storeys) {
            storeyBands += Triple(st, base, base + st.heightMm)
            base += st.heightMm
        }
        val topOfBuilding = base

        val columnWidths = HashMap<Int, Double>()
        for (c in onLine) {
            val type = state.columnType(c.typeId)
            val mark = state.markOf(c)
            if (type == null) {
                members += Member(
                    "column:${c.id}", Kind.COLUMN, mark, null,
                    SectionRect(xLines[c.gridI], -settings.foundationDepthMm, xLines[c.gridI], topOfBuilding),
                    Facts(verdict = Verdict.NotDesigned(Gap.NO_MATERIALS))
                )
                continue
            }
            var width = type.widthMm
            var depth = type.depthMm
            var safe = true
            var designed = false
            var gap: Gap? = null
            var message: String? = null
            var concrete = 0.0
            var formwork = 0.0
            var steel = 0.0
            var lastResult: CalculatorEngine.ColumnResult? = null
            for ((st, y0, y1) in storeyBands) {
                val clear = st.clearHeightMm
                if (clear == null) {
                    gap = Gap.NO_STOREY_DEPTH
                    // Volumes are geometry from his section and his storey height, so they stand without a design.
                    val rows = BoqEstimator.columnSectionRows(type.widthMm, type.depthMm, st.heightMm / 1000.0, mark)
                    concrete += rows.firstOrNull { it.unit == "m3" }?.quantity ?: 0.0
                    formwork += rows.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0
                    continue
                }
                val res = columnDesigns.getOrPut(type.id to clear) {
                    runCatching {
                        engine.designColumn(
                            width = type.widthMm, depth = type.depthMm, pu = type.puKn,
                            fcu = type.fcuMpa, fy = type.fyMpa, code = type.code, clearHeight = clear
                        )
                    }
                }
                val r = res.getOrNull()
                if (r == null) {
                    gap = Gap.ENGINE_REFUSED
                    message = res.exceptionOrNull()?.message
                    continue
                }
                designed = true
                lastResult = r
                width = r.width
                depth = r.depth
                if (!r.isSafe) safe = false
                val rows = BoqEstimator.columnRows(r, st.heightMm / 1000.0, mark)
                concrete += rows.firstOrNull { it.unit == "m3" }?.quantity ?: 0.0
                formwork += rows.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0
                steel += r.steelWeight
            }
            columnWidths[c.gridI] = width
            val halfW = width / 2.0
            val x = xLines[c.gridI]
            val verdict = when {
                !designed -> Verdict.NotDesigned(gap ?: Gap.NO_MATERIALS, message)
                safe -> Verdict.Safe
                else -> Verdict.NotSafe(failingChecks(lastResult?.safetyChecks.orEmpty()))
            }
            val bars = columnBars(x - halfW, x + halfW, -settings.foundationDepthMm, topOfBuilding, lastResult)
            // The column's ratio is the max of its axial and both biaxial terms, formed by the one function the plan
            // also calls. A member with no design carries no ratio rather than a zero.
            val utilization = if (designed) lastResult?.let { PlanElementReport.columnUtilization(it) } else null
            val risks = risksOf(utilization, steel, concrete, type.puKn, width, depth, type.fcuMpa)
            members += Member(
                id = "column:${c.id}",
                kind = Kind.COLUMN,
                mark = mark,
                storeyId = storeys.lastOrNull()?.id,
                rect = SectionRect(x - halfW, -settings.foundationDepthMm, x + halfW, topOfBuilding),
                facts = Facts(
                    widthMm = width,
                    depthMm = depth,
                    heightMm = topOfBuilding + settings.foundationDepthMm,
                    bars = bars,
                    verdict = verdict,
                    utilization = utilization,
                    risks = risks,
                    cost = Cost.of(state.prices, concrete, steel, formwork)
                )
            )
        }

        // Footings: only those the plan places under a column on this line, each designed from its own type.
        for (c in onLine) {
            val f = state.elements.firstOrNull {
                it.kind == PlanElementKind.FOOTING && it.gridI == c.gridI && it.gridJ == c.gridJ
            } ?: continue
            val type = state.footingType(f.typeId)
            val mark = state.markOf(f)
            val x = xLines[c.gridI]
            if (type == null) {
                members += Member(
                    "footing:${f.id}", Kind.FOOTING, mark, null,
                    SectionRect(x - 500.0, -settings.foundationDepthMm - 500.0, x + 500.0, -settings.foundationDepthMm),
                    Facts(verdict = Verdict.NotDesigned(Gap.NO_MATERIALS))
                )
                continue
            }
            val res = footingDesigns.getOrPut(type.id) {
                runCatching {
                    engine.calculateFooting(
                        type = CalculatorEngine.FootingType.ISOLATED,
                        p = type.pKn, ps = type.serviceKn, fcu = type.fcuMpa, fy = type.fyMpa,
                        soil = type.soilKpa, colB = type.colBMm, colT = type.colTMm, code = type.code
                    )
                }
            }
            val r = res.getOrNull()
            if (r == null) {
                members += Member(
                    "footing:${f.id}", Kind.FOOTING, mark, null,
                    SectionRect(x - 500.0, -settings.foundationDepthMm - 500.0, x + 500.0, -settings.foundationDepthMm),
                    Facts(verdict = Verdict.NotDesigned(Gap.ENGINE_REFUSED, res.exceptionOrNull()?.message))
                )
                continue
            }
            val rows = BoqEstimator.footingRows(r, mark)
            val footingConcrete = rows.firstOrNull { it.unit == "m3" }?.quantity ?: 0.0
            val footingSteel = rows.firstOrNull { it.unit == "kg" }?.quantity ?: 0.0
            val footingFormwork = rows.firstOrNull { it.unit == "m2" }?.quantity ?: 0.0
            val utilization = r.utilizationRatio
            val risks = risksOf(utilization, footingSteel, footingConcrete, type.pKn, r.length, r.width, type.fcuMpa)
            val rect = SectionRect(
                x - r.length / 2.0,
                -settings.foundationDepthMm - r.thickness,
                x + r.length / 2.0,
                -settings.foundationDepthMm
            )
            members += Member(
                id = "footing:${f.id}",
                kind = Kind.FOOTING,
                mark = mark,
                storeyId = null,
                rect = rect,
                facts = Facts(
                    lengthMm = r.length,
                    widthMm = r.width,
                    thicknessMm = r.thickness,
                    bars = footingBars(rect, r.barDiameter, r.barsX),
                    verdict = if (r.isSafe) Verdict.Safe else Verdict.NotSafe(failingChecks(r.safetyChecks)),
                    utilization = utilization,
                    risks = risks,
                    cost = Cost.of(state.prices, footingConcrete, footingSteel, footingFormwork)
                )
            )
        }

        // A column on this line with no footing placed under it. Nothing is drawn under it at the foundation level,
        // and the page names it rather than leaving a gap the reader has to notice.
        val missingFootingMarks = onLine
            .filter { c ->
                state.elements.none {
                    it.kind == PlanElementKind.FOOTING && it.gridI == c.gridI && it.gridJ == c.gridJ
                }
            }
            .map { state.markOf(it) }

        // Beams and slabs: one of each per bay between two drawn columns, on every storey.
        var beamIndex = 0
        var slabIndex = 0
        for (k in 0 until onLine.size - 1) {
            val left = onLine[k]
            val right = onLine[k + 1]
            val spanMm = xLines[right.gridI] - xLines[left.gridI]
            if (spanMm <= 0.0) continue
            // The slab spans the bay in X and the bay behind the section line in Y; with no line behind it, the X bay
            // is the only span the plan carries and it is used for both directions.
            val bayDepthMm = state.grid.ySpansMm.getOrNull(line) ?: spanMm
            val leftWidth = columnWidths[left.gridI] ?: 0.0
            val rightWidth = columnWidths[right.gridI] ?: 0.0
            val bayX0 = xLines[left.gridI] + leftWidth / 2.0
            val bayX1 = xLines[right.gridI] - rightWidth / 2.0
            if (bayX1 <= bayX0) continue
            for ((st, y0, y1) in storeyBands) {
                val depth = st.structuralDepthMm
                beamIndex++
                slabIndex++
                val beamMark = "B$beamIndex"
                val slabMark = "S$slabIndex"
                val storeyTop = y1
                // Slab: designed at the standard trial thickness and re-run at the thickness the design itself
                // requires, so the drawn thickness is the design's number and never a constant of this file.
                val slab = if (materials == null) null else runCatching {
                    designSlabAtRequiredThickness(
                        spanXMm = spanMm, spanYMm = bayDepthMm, materials = materials, settings = settings
                    )
                }.getOrNull()
                val slabThickness = slab?.thickness ?: settings.slabTrialThicknessMm
                val slabRect = SectionRect(bayX0, storeyTop - slabThickness, bayX1, storeyTop)
                members += Member(
                    id = "slab:$slabIndex",
                    kind = Kind.SLAB,
                    mark = slabMark,
                    storeyId = st.id,
                    rect = slabRect,
                    facts = if (slab == null) {
                        Facts(
                            thicknessMm = null,
                            spanMm = spanMm,
                            verdict = Verdict.NotDesigned(if (materials == null) Gap.NO_MATERIALS else Gap.ENGINE_REFUSED)
                        )
                    } else {
                        Facts(
                            thicknessMm = slab.thickness,
                            requiredThicknessMm = slab.minThickness,
                            spanMm = spanMm,
                            deadLoad = settings.slabDeadLoadKnm2,
                            liveLoad = settings.slabLiveLoadKnm2,
                            bars = slabBars(slabRect, slab),
                            utilization = slab.utilizationRatio,
                            // A slab carries no axial load on this page, so its load share is not formed: a share
                            // taken from a load nobody entered would flag a number that does not exist.
                            risks = risksOf(slab.utilizationRatio, slab.steelWeight, slab.concreteVolume, null, null, null, null),
                            verdict = if (slab.isSafe) Verdict.Safe else Verdict.NotSafe(
                                failingChecks(slab.safetyChecks) +
                                    // Punching is its own flag on the slab result and is not always one of the rows.
                                    if (!slab.punchingSafe && slab.safetyChecks.none { it.name.contains("Punch") }) {
                                        listOf(FailingCheck("Punching Shear"))
                                    } else {
                                        emptyList()
                                    }
                            ),
                            cost = Cost.of(
                                state.prices,
                                slab.concreteVolume,
                                slab.steelWeight,
                                (bayX1 - bayX0) / 1000.0 * (bayDepthMm / 1000.0)
                            )
                        )
                    }
                )

                val beam = if (materials == null) null else runCatching {
                    engine.designBeam(
                        width = settings.beamWidthMm,
                        height = depth ?: settings.beamDepthMm,
                        span = spanMm / 1000.0,
                        fcu = materials.fcuMpa,
                        fy = materials.fyMpa,
                        deadLoad = settings.beamDeadLoadKnm ?: 0.0,
                        liveLoad = settings.beamLiveLoadKnm ?: 0.0,
                        preferredDiameter = settings.beamBarDiameterMm,
                        code = materials.code
                    )
                }.getOrNull()
                val beamDepth = beam?.depth ?: (depth ?: settings.beamDepthMm)
                val beamWidth = beam?.width ?: settings.beamWidthMm
                val beamRect = SectionRect(bayX0, storeyTop - slabThickness - beamDepth, bayX1, storeyTop - slabThickness)
                members += Member(
                    id = "beam:$beamIndex",
                    kind = Kind.BEAM,
                    mark = beamMark,
                    storeyId = st.id,
                    rect = beamRect,
                    facts = if (beam == null) {
                        Facts(
                            spanMm = spanMm,
                            verdict = Verdict.NotDesigned(if (materials == null) Gap.NO_MATERIALS else Gap.ENGINE_REFUSED)
                        )
                    } else {
                        Facts(
                            widthMm = beam.width,
                            depthMm = beam.depth,
                            spanMm = spanMm,
                            deadLoad = settings.beamDeadLoadKnm,
                            liveLoad = settings.beamLiveLoadKnm,
                            loadIsPerMetre = true,
                            bars = beamBars(beamRect, beam),
                            utilization = beam.utilizationRatio,
                            risks = risksOf(beam.utilizationRatio, beam.steelWeight, beam.concreteVolume, null, null, null, null),
                            verdict = if (beam.isSafe) Verdict.Safe else Verdict.NotSafe(
                                failingChecks(beam.safetyChecks) +
                                    // The serviceability and acceptance answers are not rows of safetyChecks, and a
                                    // verdict that failed on one of them has to name it.
                                    (beam.crackWidthCheck?.takeIf { !it.isSafe }?.let {
                                        FailingCheck(
                                            "Crack width",
                                            it.calculatedWidth,
                                            it.allowableWidth,
                                            "mm",
                                            noteAr = it.notComputed?.labelAr,
                                            noteEn = it.notComputed?.labelEn
                                        )
                                    }?.let { listOf(it) } ?: emptyList()) +
                                    (beam.deflectionCheck?.takeIf { !it.isSafe }?.let {
                                        listOf(FailingCheck("Deflection", it.ratioActual, it.ratioLimit, ""))
                                    } ?: emptyList()) +
                                    (if (!beam.codeAcceptanceComplete) listOf(FailingCheck("Code acceptance")) else emptyList())
                            ),
                            cost = Cost.of(
                                state.prices,
                                beam.concreteVolume,
                                beam.steelWeight,
                                spanMm / 1000.0 * (2 * beamDepth + beamWidth) / 1000.0
                            )
                        )
                    }
                )
            }
        }

        val levels = ArrayList<Level>()
        for ((st, _, y1) in storeyBands) {
            levels += Level(
                label = String.format(java.util.Locale.US, "+%.2f", y1 / 1000.0),
                yMm = y1,
                isStandardHeight = storeyHeightFromSettings
            )
        }
        // Ground is a level like the others: the line the building stands on was drawn with no label and no row in
        // the levels list, so a reader could not tell what it was.
        levels += Level("\u00b10.00", 0.0)
        levels += Level(String.format(java.util.Locale.US, "-%.2f", settings.foundationDepthMm / 1000.0), -settings.foundationDepthMm)

        val minY = members.minOfOrNull { it.rect.y0Mm } ?: -settings.foundationDepthMm
        val maxY = members.maxOfOrNull { it.rect.y1Mm } ?: 0.0
        val minX = members.minOfOrNull { it.rect.x0Mm } ?: 0.0
        val maxX = members.maxOfOrNull { it.rect.x1Mm } ?: 0.0
        return Drawing(
            members = members,
            levels = levels,
            missingFootingMarks = missingFootingMarks,
            foundationDepthMm = settings.foundationDepthMm,
            totalHeightMm = topOfBuilding,
            minXMm = minX,
            maxXMm = maxX,
            minYMm = minY,
            maxYMm = maxY,
            storeyHeightFromSettings = storeyHeightFromSettings,
            gaps = emptyList(),
            settings = settings
        )
    }

    /**
     * The flags on one member, from the thresholds the plan marks with: the ratio its design reported, the steel it
     * carries per cubic metre of its own concrete, and the factored load as a share of fcu over the gross section.
     *
     * fcu belongs to the member's own type and is not on [Facts], so the share is formed here, where the type is in
     * scope, rather than widening the card's data with a number it does not print.
     */
    private fun risksOf(
        utilization: Double?,
        steelKg: Double,
        concreteM3: Double,
        puKn: Double?,
        widthMm: Double?,
        depthMm: Double?,
        fcuMpa: Double?
    ): List<PlanElementReport.Risk> = PlanElementReport.risks(
        utilization = utilization,
        steelKgPerM3 = PlanElementReport.steelPerM3(steelKg, concreteM3),
        loadShareOfFcu = if (puKn != null && widthMm != null && depthMm != null && fcuMpa != null) {
            PlanElementReport.loadShareOfFcu(puKn, widthMm, depthMm, fcuMpa)
        } else {
            null
        }
    )

    companion object {
        /** The room left between a mark and the ratio beside it, in pixels. */
        private const val LABEL_GAP_PX = 4f

        /**
         * Whether a member's drawn box holds its mark and its ratio at the zoom it is drawn at.
         *
         * Both labels are measured by the caller, so the rule is the same at every density. A label that does not fit
         * is not drawn: two lines overlapping inside one member read as one word, and a line that runs past its member
         * reads as its neighbour's. Nothing is withheld from the reader - the card prints the ratio either way, and
         * the drawing only drops a label the box cannot hold.
         */
        fun labelsFit(
            boxWidthPx: Float,
            boxHeightPx: Float,
            markHeightPx: Float,
            ratioWidthPx: Float,
            ratioHeightPx: Float
        ): Boolean = boxWidthPx >= ratioWidthPx + LABEL_GAP_PX &&
            boxHeightPx >= markHeightPx + ratioHeightPx + LABEL_GAP_PX
    }

    /** The storeys the section is cut through: the plan's own, or one standard storey when the plan has none. */
    private fun storeysFor(state: PlanState, settings: SectionSettings): List<Storey> =
        if (state.storeys.isNotEmpty()) state.storeys else listOf(Storey(id = 0, heightMm = settings.storeyHeightMm, structuralDepthMm = null))

    /** The strength and code the plan itself carries, or null when the plan has no type to take them from. */
    private fun materialsOf(state: PlanState): Materials? {
        val col = state.columnTypes.firstOrNull()
        if (col != null) return Materials(col.fcuMpa, col.fyMpa, col.code)
        val ftg = state.footingTypes.firstOrNull()
        if (ftg != null) return Materials(ftg.fcuMpa, ftg.fyMpa, ftg.code)
        return null
    }

    private data class Materials(val fcuMpa: Double, val fyMpa: Double, val code: DesignCode)

    /**
     * Designs the slab at the standard trial thickness, then at the thickness the design itself demands, so what is
     * drawn is the design's requirement and not a number chosen here. Two passes are enough in practice: the second
     * runs at the minimum the first asked for, and a design that still demands more is reported by its own verdict.
     */
    private fun designSlabAtRequiredThickness(
        spanXMm: Double,
        spanYMm: Double,
        materials: Materials,
        settings: SectionSettings
    ): CalculatorEngine.SlabResult {
        var ts = settings.slabTrialThicknessMm
        var result = designSlab(spanXMm, spanYMm, ts, materials, settings)
        repeat(2) {
            if (result.minThickness > ts) {
                ts = result.minThickness
                result = designSlab(spanXMm, spanYMm, ts, materials, settings)
            }
        }
        return result
    }

    private fun designSlab(
        spanXMm: Double,
        spanYMm: Double,
        thicknessMm: Double,
        materials: Materials,
        settings: SectionSettings
    ): CalculatorEngine.SlabResult = engine.designSlab(
        lxM = minOf(spanXMm, spanYMm) / 1000.0,
        lyM = maxOf(spanXMm, spanYMm) / 1000.0,
        deadLoad = settings.slabDeadLoadKnm2 ?: 0.0,
        liveLoad = settings.slabLiveLoadKnm2 ?: 0.0,
        fcu = materials.fcuMpa,
        fy = materials.fyMpa,
        ts = thicknessMm,
        preferredDiameter = settings.slabBarDiameterMm,
        code = materials.code,
        type = CalculatorEngine.SlabType.SOLID
    )

    /**
     * The column's bar lines: the design's own bar count split over the two faces, and its tie spacing as ticks.
     *
     * A design that refused to place its bars draws none: a mat that does not fit the section has no layout to show,
     * and drawing an even spread would be a layout nobody checked.
     */
    private fun columnBars(
        x0: Double,
        x1: Double,
        y0: Double,
        y1: Double,
        result: CalculatorEngine.ColumnResult?
    ): List<SectionBar> {
        if (result == null) return emptyList()
        val bar = result.reinforcement
        if (!bar.placeable || bar.numBars <= 0) return emptyList()
        val bars = ArrayList<SectionBar>()
        val perFace = max(1, (bar.numBars + 1) / 2)
        val inset = 60.0
        for (face in 0 until 2) {
            val x = if (face == 0) x0 + inset else x1 - inset
            bars += SectionBar(BarGroup.COLUMN_MAIN, bar.diameter, perFace, x, y0 + inset, x, y1 - inset)
        }
        val tie = result.stirrups
        if (tie.diameter > 0) {
            var y = y0 + 200.0
            while (y < y1 - 200.0) {
                bars += SectionBar(BarGroup.COLUMN_TIE, tie.diameter, 1, x0 + inset, y, x1 - inset, y)
                y += 500.0
            }
        }
        return bars
    }

    private fun beamBars(rect: SectionRect, result: CalculatorEngine.BeamResult): List<SectionBar> {
        val bars = ArrayList<SectionBar>()
        val top = result.reinforcementTop
        val bottom = result.reinforcementBottom
        val inset = 50.0
        if (bottom.placeable && bottom.numBars > 0) {
            bars += SectionBar(BarGroup.BEAM_BOTTOM, bottom.diameter, bottom.numBars, rect.x0Mm + inset, rect.y0Mm + inset, rect.x1Mm - inset, rect.y0Mm + inset)
        }
        if (top.placeable && top.numBars > 0) {
            bars += SectionBar(BarGroup.BEAM_TOP, top.diameter, top.numBars, rect.x0Mm + inset, rect.y1Mm - inset, rect.x1Mm - inset, rect.y1Mm - inset)
        }
        val stirrup = result.stirrups
        if (stirrup.diameter > 0) {
            var x = rect.x0Mm + 200.0
            while (x < rect.x1Mm - 200.0) {
                bars += SectionBar(BarGroup.BEAM_STIRRUP, stirrup.diameter, 1, x, rect.y0Mm + inset, x, rect.y1Mm - inset)
                x += 500.0
            }
        }
        return bars
    }

    private fun slabBars(rect: SectionRect, result: CalculatorEngine.SlabResult): List<SectionBar> {
        val bars = ArrayList<SectionBar>()
        val main = result.reinforcementMain
        if (main.diameter > 0 && main.spacing > 0) {
            bars += SectionBar(BarGroup.SLAB_MAIN, main.diameter, countAcross(rect.widthMm, main.spacing), rect.x0Mm + 50.0, rect.y0Mm + 30.0, rect.x1Mm - 50.0, rect.y0Mm + 30.0)
        }
        val sec = result.reinforcementSecondary
        if (sec.diameter > 0 && sec.spacing > 0) {
            bars += SectionBar(BarGroup.SLAB_SECONDARY, sec.diameter, countAcross(rect.widthMm, sec.spacing), rect.x0Mm + 50.0, rect.y0Mm + 55.0, rect.x1Mm - 50.0, rect.y0Mm + 55.0)
        }
        val top = result.topMeshBar
        if (top.diameter > 0 && top.spacing > 0) {
            bars += SectionBar(BarGroup.SLAB_TOP, top.diameter, countAcross(rect.widthMm, top.spacing), rect.x0Mm + 50.0, rect.y1Mm - 30.0, rect.x1Mm - 50.0, rect.y1Mm - 30.0)
        }
        return bars
    }

    private fun footingBars(rect: SectionRect, diameter: Int, barsX: Int): List<SectionBar> {
        if (diameter <= 0 || barsX <= 0) return emptyList()
        return listOf(
            SectionBar(BarGroup.FOOTING_BOTTOM, diameter, barsX, rect.x0Mm + 70.0, rect.y0Mm + 70.0, rect.x1Mm - 70.0, rect.y0Mm + 70.0)
        )
    }

    private fun countAcross(lengthMm: Double, spacingMm: Double): Int =
        if (spacingMm <= 0.0) 0 else (lengthMm / spacingMm).toInt() + 1
}

/**
 * The numbers the section runs on, all editable in advanced settings.
 *
 * The two levels and the two load pairs are the app's own standards, not values invented here: the storey height is
 * the one the section falls back to when the plan has no storey, the foundation depth is a level the plan never had,
 * and the loads are exactly what the slab page and the beam page seed when they open (2.5 and 3.0 kN/m2, 15.0 and
 * 10.0 kN/m). Trial sizes are the two pages' own seeds as well. Nothing here is a design result: a member's size,
 * bars and verdict always come back from the engine.
 */
data class SectionSettings(
    val storeyHeightMm: Double = STANDARD_STOREY_HEIGHT_MM,
    val foundationDepthMm: Double = STANDARD_FOUNDATION_DEPTH_MM,
    val slabDeadLoadKnm2: Double? = STANDARD_SLAB_DEAD_KNM2,
    val slabLiveLoadKnm2: Double? = STANDARD_SLAB_LIVE_KNM2,
    val beamDeadLoadKnm: Double? = STANDARD_BEAM_DEAD_KNM,
    val beamLiveLoadKnm: Double? = STANDARD_BEAM_LIVE_KNM,
    val slabTrialThicknessMm: Double = STANDARD_SLAB_THICKNESS_MM,
    val slabBarDiameterMm: Int = STANDARD_SLAB_BAR_MM,
    val beamWidthMm: Double = STANDARD_BEAM_WIDTH_MM,
    val beamDepthMm: Double = STANDARD_BEAM_DEPTH_MM,
    val beamBarDiameterMm: Int = STANDARD_BEAM_BAR_MM
) {
    companion object {
        /** The storey height the section draws when the plan has no storey of its own. */
        const val STANDARD_STOREY_HEIGHT_MM = 3000.0
        /** How far the top of a footing sits below ground when the engineer has not changed it. */
        const val STANDARD_FOUNDATION_DEPTH_MM = 1500.0
        /** Slab page seeds: 2.5 kN/m2 dead and 3.0 kN/m2 live. */
        const val STANDARD_SLAB_DEAD_KNM2 = 2.5
        const val STANDARD_SLAB_LIVE_KNM2 = 3.0
        /** Beam page seeds: 15.0 kN/m dead and 10.0 kN/m live. */
        const val STANDARD_BEAM_DEAD_KNM = 15.0
        const val STANDARD_BEAM_LIVE_KNM = 10.0
        /** Slab page seeds: 150 mm trial thickness, 12 mm bars. */
        const val STANDARD_SLAB_THICKNESS_MM = 150.0
        const val STANDARD_SLAB_BAR_MM = 12
        /** Beam page seeds: 250 x 600 mm, 16 mm bars. */
        const val STANDARD_BEAM_WIDTH_MM = 250.0
        const val STANDARD_BEAM_DEPTH_MM = 600.0
        const val STANDARD_BEAM_BAR_MM = 16
    }
}
