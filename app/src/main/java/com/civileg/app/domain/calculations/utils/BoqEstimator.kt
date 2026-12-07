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
            item(2, "Reinforcement steel (rough estimate, not for procurement: no hooks, anchorage, laps or bends; uniform stirrups; full-span top steel) - $mark", "kg", result.steelWeight),
            item(3, "Formwork - $mark (sides + soffit)", "m2", formwork)
        )
    }

    fun columnRows(result: ColumnResult, heightM: Double, mark: String = "Column",
        designedBasis: String = "designed bars"): List<BoqRow> {
        val formwork = 2 * (result.width + result.depth) * heightM / 1000.0
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
            item(3, "Formwork - $mark (four faces)", "m2", formwork)
        )
    }

    fun footingRows(
        result: FootingResult,
        mark: String = "Footing",
        excavationDepthM: Double = 0.0,
        workingSpaceM: Double = 0.5,
        blindingThicknessM: Double = 0.0,
        designedBasis: String = "designed bars"
    ): List<BoqRow> {
        val formwork = 2 * (result.width + result.length) * result.thickness / 1_000_000.0
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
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
        mark: String = "Slab",
        designedBasis: String = "designed bars"
    ): List<BoqRow> {
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
            item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
        )
    }

    fun stairRows(
        result: StairResult,
        widthM: Double,
        mark: String = "Stair"
    ): List<BoqRow> {
        // A case that is not an assessed design has no quantities to bill: no rows, not a thrown export.
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(result)) return emptyList()
        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val runM = geometry.runMm / 1000.0
        val riseM = geometry.riseMm / 1000.0
        val inclinedLengthM = sqrt(runM * runM + riseM * riseM)
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Net flight steel only - $mark (excludes anchorage, bends, laps, top and landing steel)", "kg", result.quantityReview?.netFlightSteelKg ?: result.steelWeight),
            item(3, "Formwork - $mark (inclined soffit)", "m2", inclinedLengthM * widthM)
        )
    }

    fun tankRows(result: TankResult, mark: String = "Tank"): List<BoqRow> =
        tankRows(result.concreteVolume, result.steelWeight, result.length, result.width, result.height, mark,
            isCircular = result.type.name.contains("CIRCULAR"))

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
            item(2, "Reinforcement steel - $mark (${if (scheduleSteelKg != null) "designed bars from the bar schedule" else "stem main bars x length, not the bar schedule"})", "kg", scheduleSteelKg ?: (result.steelWeight * wallLengthM)),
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
        blindingThicknessM: Double = 0.0,
        designedBasis: String = "designed bars"
    ): List<BoqRow> {
        val lengthM = result.footingLength
        val widthM = result.footingWidth
        val formwork = 2 * (lengthM + widthM) * result.footingThickness / 1000.0
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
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
            item(2, "Reinforcement steel - $mark (net pile longitudinal + cap only; excludes ties, laps, hooks and development; not a bar schedule total)", "kg", pileSteel + cap.steelWeight),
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
        mark: String = "Strap footing",
        designedBasis: String = "designed bars"
    ): List<BoqRow> {
        val f1 = result.footing1
        val f2 = result.footing2
        val padFormwork = 2 * (f1.width + f1.length) * f1.thickness / 1_000_000.0 +
            2 * (f2.width + f2.length) * f2.thickness / 1_000_000.0
        val strapFormwork = 2 * result.strapBeamDepth * distanceM / 1000.0
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
            item(3, "Formwork - pads + strap sides", "m2", padFormwork + strapFormwork)
        )
    }

    fun waffleSlabRows(
        result: WaffleSlabResult,
        lxM: Double,
        lyM: Double,
        mark: String = "Waffle slab",
        designedBasis: String = "designed bars"
    ): List<BoqRow> {
        if (!result.assessed) return emptyList()
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark ($designedBasis)", "kg", result.steelWeight),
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
        isCircular: Boolean = false,
        // Whole-tank steel from the bar schedule. When given, the row IS that total, so the BOQ and the schedule print one
        // number. There is no fallback to the volume ratio: an estimate printed as steel is what this row exists to stop.
        scheduleSteelKg: Double? = null,
        // Circular wall take-off (hoop + vertical only) for a tank whose schedule is not issued. Never added to the row above.
        circularWallSteelKg: Double? = null
    ): List<BoqRow> {
        // Circular tank: lengthM is the diameter.
        val wallFormArea = if (isCircular) Math.PI * lengthM * heightM else 2 * (lengthM + widthM) * heightM
        val baseArea = if (isCircular) Math.PI * lengthM * lengthM / 4.0 else lengthM * widthM
        val pitArea = if (isCircular) Math.PI * (lengthM + 0.5) * (lengthM + 0.5) / 4.0 else (lengthM + 0.5) * (widthM + 0.5)
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", concreteVolumeM3),
            item(2, "Reinforcement steel - $mark", "kg", 0.0),   // replaced below: the row is the take-off, never the volume ratio
            item(3, "Formwork - $mark (walls)", "m2", wallFormArea),
            item(4, "Formwork - $mark (base)", "m2", baseArea)
        )
        // The steel row is the take-off, never the volume ratio. Three cases, and each one says which it is.
        rows[1] = when {
            scheduleSteelKg != null -> item(
                2,
                "Reinforcement steel - $mark (designed bars from the bar schedule: wall vertical and horizontal, both faces; " +
                    "base mat each way; anchorage 40d on the wall bars, 9d on the base bars; laps not counted)",
                "kg", scheduleSteelKg
            )
            circularWallSteelKg != null -> item(
                2,
                "Reinforcement steel - $mark (designed wall bars only: hoop and vertical, both faces; no bar schedule is " +
                    "issued for a circular tank and its base mat is not modelled, so it is not in this row; when that layout " +
                    "is modelled this row switches to the schedule and does not add to it)",
                "kg", circularWallSteelKg
            )
            else -> item(
                2,
                "Reinforcement steel - $mark: NOT AVAILABLE (no bar schedule and no modelled layout for this shape; " +
                    "the app's volume ratio is not printed as steel)",
                "n/a", 0.0
            )
        }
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
        if (partialPanelBottomWeightKg != null) {
            require(partialPanelBottomWeightKg.isFinite() && partialPanelBottomWeightKg >= 0)
            add(item(2, "Partial PANEL bottom straight bars incl development; same as partial schedule; NOT same basis as concrete; other steel excluded", "kg", partialPanelBottomWeightKg))
        } else mainBarBodiesWeightKg?.let {
            add(item(2, "Main straight bar bodies for ONE RIB ONLY; NOT same basis as concrete; incomplete steel takeoff", "kg", it))
        }
        add(item(size + 1, "Soffit plan area per 1 m strip; not a shuttering system takeoff", "m2", spanMm / 1000))
    }

    fun hordiSlabRows(
        spanM: Double,
        totalThicknessM: Double,
        steelWeightKgPerMetre: Double,
        mark: String = "Hordi slab"
    ): List<BoqRow> = listOf(
        item(1, "Concrete - $mark (per 1 m width)", "m3", spanM * totalThicknessM),
        item(2, "Reinforcement steel - $mark (per 1 m width)", "kg", steelWeightKgPerMetre),
        item(3, "Formwork - $mark soffit (per 1 m width)", "m2", spanM)
    )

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
            item(2, "Reinforcement steel - $mark (bar schedule, ECP 203-2025 Figure 7-4-b lengths; bars over 12 m stock spliced with lap = 1.3 lb; no hooks or edge anchorage)", "kg", scheduleSteelKg)
        else
            item(2, "Reinforcement steel - $mark: NOT AVAILABLE (no bar schedule for this code or input; engine upper bound not used)", "n/a", 0.0),
        item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
    )
}
