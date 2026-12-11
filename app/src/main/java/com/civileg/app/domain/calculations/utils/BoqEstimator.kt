package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Builds Bill of Quantities rows from design results.
 *
 * Concrete and reinforcement come straight from the design result. Formwork
 * areas are derived from the element geometry and are intentionally kept as a
 * separate row so the estimator stays usable even when a result does not carry
 * a dedicated quantity.
 */
object BoqEstimator {

    private fun item(no: Int, description: String, unit: String, quantity: Double): BoqRow =
        BoqRow(no.toString(), description, unit, quantity.coerceAtLeast(0.0))

    fun beamRows(result: BeamResult, mark: String = "Beam"): List<BoqRow> {
        val formwork = result.span * (2 * result.depth + result.width) / 1000.0
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.BeamSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark (sides + soffit)", "m2", formwork)
        )
    }

    fun columnRows(result: ColumnResult, heightM: Double, mark: String = "Column"): List<BoqRow> {
        val formwork = 2 * (result.width + result.depth) * heightM / 1000.0
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.ColumnSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark (four faces)", "m2", formwork)
        )
    }

    fun footingRows(
        result: FootingResult,
        mark: String = "Footing",
        excavationDepthM: Double = 0.0,
        workingSpaceM: Double = 0.5,
        blindingThicknessM: Double = 0.0
    ): List<BoqRow> {
        val formwork = 2 * (result.width + result.length) * result.thickness / 1_000_000.0
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.FootingSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark (perimeter)", "m2", formwork)
        )
        if (blindingThicknessM > 0.0) {
            val blL = (result.length / 1000.0) + 2 * workingSpaceM
            val blW = (result.width / 1000.0) + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Blinding concrete - $mark", "m3", blL * blW * blindingThicknessM))
        }
        if (excavationDepthM > 0.0) {
            val excL = (result.length / 1000.0) + 2 * workingSpaceM
            val excW = (result.width / 1000.0) + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Excavation - $mark", "m3", excL * excW * excavationDepthM))
        }
        return rows
    }

    fun slabRows(
        result: SlabResult,
        lxM: Double,
        lyM: Double,
        mark: String = "Slab"
    ): List<BoqRow> {
        // A waffle result carries no steel weight at all - the engine leaves it at 0 - and 0 kg on a priced row reads as a
        // take-off. The row says no quantity is issued instead of printing a number nothing backs.
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            if (result.type == SlabType.WAFFLE)
                item(2, "Reinforcement steel - $mark: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.SlabSteelBasis.NOTE_NONE})", "n/a", 0.0)
            else
                item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.SlabSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
        )
    }

    fun stairRows(
        result: StairResult,
        widthM: Double,
        mark: String = "Stair",
        /** The bar review schedule's total for the same stair, when the caller has it. The BOQ bills
         *  the net flight bars, a smaller quantity: naming both and their difference is what stops the
         *  two numbers reading as a contradiction. */
        scheduleSteelKg: Double? = null
    ): List<BoqRow> {
        // A case that is not an assessed design has no quantities to bill: no rows, not a thrown export.
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(result)) return emptyList()
        val netFlightKg = result.quantityReview?.netFlightSteelKg ?: result.steelWeight
        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val runM = geometry.runMm / 1000.0
        val riseM = geometry.riseMm / 1000.0
        val inclinedLengthM = sqrt(runM * runM + riseM * riseM)
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            // The quantity is the net flight bars. The report's bar review schedule is a different,
            // larger number because it counts cut lengths with hooks and bends; the line says so, so a
            // reader comparing the two is told why they differ instead of finding a 15 per cent gap.
            item(2, stairSteelDescription(mark, netFlightKg, scheduleSteelKg), "kg", netFlightKg),
            item(3, "Formwork - $mark (inclined soffit)", "m2", inclinedLengthM * widthM)
        )
    }

    /** The steel row's description: what the quantity is, and how it relates to the schedule in the same report. */
    private fun stairSteelDescription(mark: String, netFlightKg: Double, scheduleSteelKg: Double?): String {
        val basis = "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.StairSteelBasis.NOTE})"
        if (scheduleSteelKg == null || scheduleSteelKg <= 0.0) return basis
        val difference = scheduleSteelKg - netFlightKg
        return basis + String.format(
            java.util.Locale.US,
            "; the bar review schedule totals %.2f kg against %.2f kg on this line, and the difference of %.2f kg is hooks, bends and anchorage",
            scheduleSteelKg, netFlightKg, difference
        )
    }

    fun tankRows(result: TankResult, mark: String = "Tank"): List<BoqRow> =
        tankRows(result.concreteVolume, result.steelWeight, result.length, result.width, result.height, mark,
            isCircular = result.type.name.contains("CIRCULAR"))

    /**
     * The wall's steel figure: the bar schedule total for the whole wall when one was built, otherwise the per-metre
     * stem estimate times the wall length. The BOQ row and the drawing both read this function, so one wall cannot
     * show two totals or carry a sentence that describes the other one.
     */
    fun retainingWallSteelKg(result: RetainingWallResult, wallLengthM: Double, scheduleSteelKg: Double?): Double =
        scheduleSteelKg ?: (result.steelWeight * wallLengthM)

    fun retainingWallRows(
        result: RetainingWallResult,
        wallLengthM: Double,
        mark: String = "Retaining wall",
        excavationDepthM: Double = 0.0,
        backfillWidthM: Double = 1.0,
        waterproofingAreaM2: Double = 0.0,
        // Whole-wall steel from the bar schedule. When given, the BOQ row is that total, so the BOQ and the schedule print one number.
        // Without it the row falls back to the per-metre stem-steel estimate x length (an estimate, not the schedule).
        scheduleSteelKg: Double? = null
    ): List<BoqRow> {
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume * wallLengthM),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.RetainingWallSteelBasis.note(scheduleSteelKg)})", "kg", retainingWallSteelKg(result, wallLengthM, scheduleSteelKg)),
            item(3, "Formwork - $mark (both faces)", "m2", 2 * result.height * wallLengthM),
            item(4, "Formwork - $mark (base soffit)", "m2", result.baseWidth / 1000.0 * wallLengthM)
        )
        if (excavationDepthM > 0.0 && wallLengthM > 0.0) {
            rows.add(item(rows.size + 1, "Excavation - $mark", "m3", wallLengthM * backfillWidthM * excavationDepthM))
        }
        if (waterproofingAreaM2 > 0.0) {
            rows.add(item(rows.size + 1, "Waterproofing - $mark (earth face)", "m2", waterproofingAreaM2))
        }
        return rows
    }

    fun combinedFootingRows(
        result: CombinedFootingResult,
        mark: String = "Combined footing",
        excavationDepthM: Double = 0.0,
        workingSpaceM: Double = 0.5,
        blindingThicknessM: Double = 0.0
    ): List<BoqRow> {
        val lengthM = result.footingLength
        val widthM = result.footingWidth
        val formwork = 2 * (lengthM + widthM) * result.footingThickness / 1000.0
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.CombinedFootingSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark (perimeter)", "m2", formwork)
        )
        if (blindingThicknessM > 0.0) {
            val blL = lengthM + 2 * workingSpaceM
            val blW = widthM + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Blinding concrete - $mark", "m3", blL * blW * blindingThicknessM))
        }
        if (excavationDepthM > 0.0) {
            val excL = lengthM + 2 * workingSpaceM
            val excW = widthM + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Excavation - $mark", "m3", excL * excW * excavationDepthM))
        }
        return rows
    }

    fun pileRows(
        result: PileDesignResult,
        mark: String = "Pile group",
        excavationDepthM: Double = 0.0,
        workingSpaceM: Double = 0.5,
        blindingThicknessM: Double = 0.0
    ): List<BoqRow> {
        val n = result.numberOfPiles
        val pileLengthMm = result.pileLengthM * 1000.0
        val d = result.pileDiameterMm
        val pileConcrete = n * Math.PI * (d / 2.0).pow(2) * pileLengthMm / 1_000_000_000.0
        val pileSteel = result.pileReinforcement.longitudinalArea * n * pileLengthMm * 7850.0 / 1_000_000_000.0
        val cap = result.capResult
        val rows = mutableListOf(
            item(1, "Concrete - $mark (piles + cap)", "m3", pileConcrete + cap.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.PileSteelBasis.NOTE})", "kg", pileSteel + cap.steelWeight),
            item(3, "Formwork - $mark (pile shafts)", "m2", n * Math.PI * d * pileLengthMm / 1_000_000.0),
            item(4, "Formwork - cap sides", "m2", 2 * (cap.capWidth + cap.capLength) * cap.capThickness / 1_000_000.0)
        )
        if (blindingThicknessM > 0.0) {
            val blL = (cap.capLength / 1000.0) + 2 * workingSpaceM
            val blW = (cap.capWidth / 1000.0) + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Blinding concrete - cap", "m3", blL * blW * blindingThicknessM))
        }
        if (excavationDepthM > 0.0) {
            val excL = (cap.capLength / 1000.0) + 2 * workingSpaceM
            val excW = (cap.capWidth / 1000.0) + 2 * workingSpaceM
            rows.add(item(rows.size + 1, "Excavation - cap", "m3", excL * excW * excavationDepthM))
        }
        return rows
    }

    fun strapFootingRows(
        result: StrapFootingResult,
        distanceM: Double,
        mark: String = "Strap footing"
    ): List<BoqRow> {
        val f1 = result.footing1
        val f2 = result.footing2
        val padFormwork = 2 * (f1.width + f1.length) * f1.thickness / 1_000_000.0 +
            2 * (f2.width + f2.length) * f2.thickness / 1_000_000.0
        val strapFormwork = 2 * result.strapBeamDepth * distanceM / 1000.0
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.StrapFootingSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - pads + strap sides", "m2", padFormwork + strapFormwork)
        )
    }

    fun waffleSlabRows(
        result: WaffleSlabResult,
        lxM: Double,
        lyM: Double,
        mark: String = "Waffle slab"
    ): List<BoqRow> {
        if (!result.assessed) return emptyList()
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.SlabSteelBasis.NOTE_NONE})", "n/a", 0.0),
            item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
        )
    }

    /** Waterproofing area for an underground tank: base plus wetted wall faces. */
    fun tankWaterproofingArea(isCircular: Boolean, lengthM: Double, widthM: Double, heightM: Double): Double =
        if (isCircular) {
            Math.PI * lengthM * lengthM / 4.0 + Math.PI * lengthM * heightM
        } else {
            lengthM * widthM + 2 * (lengthM + widthM) * heightM
        }

    fun tankRows(
        concreteVolumeM3: Double,
        steelWeightKg: Double,
        lengthM: Double,
        widthM: Double,
        heightM: Double,
        mark: String = "Water tank",
        excavationDepthM: Double = 0.0,
        blindingThicknessM: Double = 0.0,
        waterproofingAreaM2: Double = 0.0,
        isCircular: Boolean = false
    ): List<BoqRow> {
        // Circular tank: lengthM is the diameter.
        val wallFormArea = if (isCircular) Math.PI * lengthM * heightM else 2 * (lengthM + widthM) * heightM
        val baseArea = if (isCircular) Math.PI * lengthM * lengthM / 4.0 else lengthM * widthM
        val pitArea = if (isCircular) Math.PI * (lengthM + 0.5) * (lengthM + 0.5) / 4.0 else (lengthM + 0.5) * (widthM + 0.5)
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", concreteVolumeM3),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.TankSteelBasis.NOTE})", "kg", steelWeightKg),
            item(3, "Formwork - $mark (walls)", "m2", wallFormArea),
            item(4, "Formwork - $mark (base)", "m2", baseArea)
        )
        if (blindingThicknessM > 0.0) {
            rows.add(item(rows.size + 1, "Blinding concrete - $mark", "m3", pitArea * blindingThicknessM))
        }
        if (excavationDepthM > 0.0) {
            rows.add(item(rows.size + 1, "Excavation - $mark (pit)", "m3", pitArea * excavationDepthM))
        }
        if (waterproofingAreaM2 > 0.0) {
            rows.add(item(rows.size + 1, "Waterproofing - $mark (base + walls)", "m2", waterproofingAreaM2))
        }
        return rows
    }

    /** Per-metre-width quantities for a hordi (hollow-block) slab strip. */
    /** Explicit review quantities, never a full panel or total steel claim. */
    fun hordiReviewRows(
        spanMm: Double, totalMm: Double, toppingMm: Double, ribWidthMm: Double,
        spacingMm: Double, mainBarBodiesWeightKg: Double?, partialPanelBottomWeightKg: Double? = null
    ): List<BoqRow> = buildList {
        add(item(1, "Net ribs+topping concrete per 1 m periodic strip; excludes support/cross-rib zones", "m3",
            HordiReviewTakeoff.concreteM3(spanMm, totalMm, toppingMm, ribWidthMm, spacingMm)))
        // One sentence per figure, from HordiSlabSteelBasis, so the strip basis cannot drift from the number. With no
        // schedule at all the row says so instead of disappearing, which would read as steel being zero.
        if (partialPanelBottomWeightKg != null) {
            require(partialPanelBottomWeightKg.isFinite() && partialPanelBottomWeightKg >= 0)
            add(item(2, "Reinforcement steel (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.PARTIAL_PANEL_NOTE})", "kg", partialPanelBottomWeightKg))
        } else if (mainBarBodiesWeightKg != null) {
            add(item(2, "Reinforcement steel (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.ONE_RIB_NOTE})", "kg", mainBarBodiesWeightKg))
        } else {
            add(item(2, "Reinforcement steel: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.NONE_NOTE})", "n/a", 0.0))
        }
        add(item(size + 1, "Soffit plan area per 1 m strip; not a shuttering system takeoff", "m2", spanMm / 1000))
    }

    /**
     * Take-off for a hordi (hollow-block) slab panel, in quantities that total.
     *
     * What this replaces was a rate: per 1 m of width for one span, with the concrete taken as
     * spanM x totalThicknessM, i.e. a SOLID section over a ribbed slab. On a 350 mm section with a
     * 50 mm topping, 150 mm ribs at 500 mm pitch that is 0.35 m3 per m2 where the member has 0.14,
     * so the old row overstated concrete by 2.5 times and could not total anything anyway.
     *
     * The concrete now comes from HordiReviewTakeoff.concreteM3, the net rib+topping section of the
     * same periodic 1 m strip the review take-off uses, so there is one concrete basis on the page
     * and not two. Steel is the one-rib schedule the review take-off issues, repeated at the rib
     * pitch: steelWeightKgPerRib / ribSpacingM per metre of width (one rib per pitch).
     *
     * A panel is that strip repeated across its width and along its length, so every quantity is
     * scaled by [widthM] and by [lengthM] / spanM.
     *
     * Both plan dimensions come from the page and neither carries a default. A dimension that is
     * absent, not finite or not positive returns NO rows: a take-off computed from a width the user
     * never entered is a number nothing backs, and it would total into the bill as though it had
     * been measured. The same is true of a section the net-section formula cannot describe.
     *
     * A length that is not a whole number of spans is a multi-span member, and this engine designs
     * ONE span: its steel is a single-span schedule with anchorage at each end. That case returns no
     * rows rather than a quantity scaled by a ratio the engine never computed, so a 3.7-span panel
     * cannot be presented as measured.
     */
    fun hordiSlabRows(
        spanM: Double,
        totalThicknessM: Double,
        toppingThicknessM: Double,
        ribWidthM: Double,
        ribSpacingM: Double,
        /** Main-bar bodies of ONE rib, from the review schedule: the only steel figure the engine issues. */
        steelWeightKgPerRib: Double,
        /** Panel width across the ribs, in metres, from the page. Null = not entered. */
        widthM: Double?,
        /** Panel length along the ribs, in metres, from the page. Null = not entered. */
        lengthM: Double?,
        mark: String = "Hordi slab",
        /** The basis sentence for the figure, from HordiSlabSteelBasis: no default, so it cannot go unstated. */
        steelBasis: String
    ): List<BoqRow> {
        if (widthM == null || lengthM == null) return emptyList()
        if (!widthM.isFinite() || !lengthM.isFinite()) return emptyList()
        if (widthM <= 0.0 || lengthM <= 0.0) return emptyList()
        if (!spanM.isFinite() || !totalThicknessM.isFinite() || !toppingThicknessM.isFinite()) return emptyList()
        if (!ribWidthM.isFinite() || !ribSpacingM.isFinite()) return emptyList()
        if (spanM <= 0.0 || totalThicknessM <= 0.0 || toppingThicknessM <= 0.0) return emptyList()
        if (ribWidthM <= 0.0 || ribSpacingM <= 0.0 || ribWidthM > ribSpacingM) return emptyList()
        if (toppingThicknessM >= totalThicknessM) return emptyList()
        if (!steelWeightKgPerRib.isFinite() || steelWeightKgPerRib < 0.0) return emptyList()
        val spansExact = lengthM / spanM
        val spans = Math.round(spansExact).toDouble()
        if (spans < 1.0 || Math.abs(spansExact - spans) > 0.02) return emptyList()
        // 1 m wide strips of one span: across the width, and one per span along the length.
        val strips = widthM * spans
        val concretePerMetre = HordiReviewTakeoff.concreteM3(
            spanM * 1000.0, totalThicknessM * 1000.0, toppingThicknessM * 1000.0, ribWidthM * 1000.0, ribSpacingM * 1000.0
        )
        val steelPerMetre = steelWeightKgPerRib / ribSpacingM   // one rib per ribSpacingM of width
        return listOf(
            item(1, "Concrete - $mark", "m3", concretePerMetre * strips),
            item(2, "Reinforcement steel - $mark ($steelBasis)", "kg", steelPerMetre * strips),
            item(3, "Formwork - $mark (soffit)", "m2", spanM * strips)
        )
    }

    /** Cost from the user's own unit prices only: concrete m3 x price + steel kg x price. Null unless both prices and the schedule steel exist. */
    fun flatSlabCost(concreteM3: Double, scheduleSteelKg: Double?, concretePricePerM3: Double?, steelPricePerKg: Double?): Double? {
        if (scheduleSteelKg == null || concretePricePerM3 == null || steelPricePerKg == null) return null
        if (!(concretePricePerM3 > 0.0) || !(steelPricePerKg > 0.0)) return null
        return concreteM3 * concretePricePerM3 + scheduleSteelKg * steelPricePerKg
    }

    fun flatSlabRows(
        result: FlatSlabResult,
        lxM: Double,
        lyM: Double,
        mark: String = "Flat slab panel",
        /** Total of the straight-bar schedule (FlatSlabDetailing.scheduleSteelKg); null = no schedule, steel not issued. */
        scheduleSteelKg: Double? = null
    ): List<BoqRow> = listOf(
        item(1, "Concrete - $mark", "m3", result.concreteVolumePerPanel),
        // The engine value steelWeightPerPanel is an upper bound and is never used. Steel is the bar-schedule total only.
        if (scheduleSteelKg != null)
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.FlatSlabSteelBasis.SCHEDULE_NOTE})", "kg", scheduleSteelKg)
        else
            item(2, "Reinforcement steel - $mark: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.FlatSlabSteelBasis.NONE_NOTE})", "n/a", 0.0),
        item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
    )
}
