package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.BoqRow
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt
import com.civileg.app.domain.calculations.InputGuard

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
        // A refused design has no concrete and no steel to take off - the engine zeroed them because nothing was
        // designed - so the only quantity left is geometry, and geometry alone is not this member's takeoff. It is
        // printed as one row that says what it is and why, rather than a formwork figure sitting beside two zeros that
        // read as a measured takeoff. The alternative, an empty list, hides the fact that a section was entered.
        result.refusalReason?.let { reason ->
            val memberLengthM = if (result.axisLengthMm > 0.0) result.axisLengthMm / 1000.0 else heightM
            val circular = result.columnType.contains("CIRCULAR", ignoreCase = true)
            return listOf(
                item(1, "Formwork - $mark (geometry only: the design was refused, so no concrete and no steel are " +
                    "taken off; $reason)", "m2",
                    if (result.sectionPerimeterMm > 0.0) result.sectionPerimeterMm * memberLengthM / 1000.0
                    else columnFormworkM2(result.width, result.depth, memberLengthM, circular))
            )
        }
        // The member's own length. An inclined column is longer than the storey it spans by 1/cos(theta), and the
        // concrete and the steel above are already taken over that length by the engine: formwork on the storey height
        // priced a shorter member than the one the design is for.
        val memberLengthM = if (result.axisLengthMm > 0.0) result.axisLengthMm / 1000.0 else heightM
        // A circular column has one curved face, not four. Its formwork is the circumference times the length.
        val circular = result.columnType.contains("CIRCULAR", ignoreCase = true)
        // A T or an L is poured against its own boundary, which is neither four faces nor a circumference. The result
        // carries that perimeter because it is the only place the section survives to; a bounding rectangle's four faces
        // is a bigger surface than the member has, and it is a quantity a user prices.
        val sectionPerimeter = result.sectionPerimeterMm
        val facesLabel = when {
            sectionPerimeter > 0.0 -> "the section's perimeter"
            circular -> "the curved face"
            else -> "four faces"
        }
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.ColumnSteelBasis.NOTE})", "kg", result.steelWeight),
            item(3, "Formwork - $mark ($facesLabel)", "m2",
                if (sectionPerimeter > 0.0) sectionPerimeter * memberLengthM / 1000.0
                else columnFormworkM2(result.width, result.depth, memberLengthM, circular))
        )
    }

    /**
     * Concrete and formwork for a column section over [heightM], from the section alone.
     *
     * Volume is geometry: the section the engineer typed times the storey height he typed. It does not depend
     * on a design result, so it must not disappear when slenderness cannot be computed for want of a structural
     * depth. No steel row: the bars come from the design and only from the design.
     *
     * [columnRows] uses [columnFormworkM2] too, so the formwork formula lives in one place.
     */
    fun columnSectionRows(
        sectionWidthMm: Double,
        sectionDepthMm: Double,
        heightM: Double,
        mark: String = "Column"
    ): List<BoqRow> = listOf(
        item(1, "Concrete - $mark", "m3", sectionWidthMm / 1000.0 * sectionDepthMm / 1000.0 * heightM),
        item(3, "Formwork - $mark (four faces)", "m2", columnFormworkM2(sectionWidthMm, sectionDepthMm, heightM))
    )

    /**
     * Formwork on a column over [heightM], the member's length and not the storey height.
     *
     * Four faces of a rectangle: 2 (b + h) L. One curved face of a circle: pi D L. The circle's perimeter is pi D, and
     * the rectangle's formula on a circle overstated its formwork by 27.3 per cent.
     */
    private fun columnFormworkM2(
        sectionWidthMm: Double,
        sectionDepthMm: Double,
        heightM: Double,
        circular: Boolean = false
    ): Double =
        if (circular) PI * sectionWidthMm * heightM / 1000.0
        else 2 * (sectionWidthMm + sectionDepthMm) * heightM / 1000.0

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
        /** The bar review schedule's total for the same stair, when the caller has the rows it prints.
         *  The quantity IS that total: a quantity that leaves a mark of the schedule out is short of the
         *  drawing, which is what this row used to do. Without it the result's own scheduled figure is
         *  billed, and only a withheld schedule falls back to the net flight segments. */
        scheduleSteelKg: Double? = null
    ): List<BoqRow> {
        // A case that is not an assessed design has no quantities to bill: no rows, not a thrown export.
        if (!com.civileg.app.utils.StairResultGate.isDesignUsable(result)) return emptyList()
        val netFlightKg = result.quantityReview?.netFlightSteelKg ?: result.steelWeight
        // The schedule is issued unless the review withheld it; only then is the net figure the quantity.
        val scheduleIssued = result.quantityReview?.fabricationScheduleAvailable == true
        val billedKg = if (scheduleIssued) {
            (scheduleSteelKg ?: result.steelWeight).takeIf { it > 0.0 } ?: netFlightKg
        } else netFlightKg
        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val runM = geometry.runMm / 1000.0
        val riseM = geometry.riseMm / 1000.0
        val inclinedLengthM = sqrt(runM * runM + riseM * riseM)
        return listOf(
            item(1, "Concrete - $mark", "m3", result.concreteVolume),
            // The quantity is the schedule's total: the same rows the report prints, so the two cannot
            // disagree about what the stair weighs.
            item(2, stairSteelDescription(mark, billedKg, scheduleIssued), "kg", billedKg),
            item(3, "Formwork - $mark (inclined soffit)", "m2", inclinedLengthM * widthM)
        )
    }

    /**
     * The steel row's description: what the quantity is, and what it leaves out. It names the excluded items and
     * stops there. It does not explain the size of the difference, because a sentence that attributes a gap to the
     * smallest part of it reads as an explanation and survives review as one.
     */
    private fun stairSteelDescription(mark: String, billedKg: Double, scheduleIssued: Boolean): String =
        if (scheduleIssued) {
            "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.StairSteelBasis.NOTE})"
        } else {
            "Reinforcement steel - $mark (net flight bar segments only, not cutting lengths: the schedule was " +
                "withheld for this result, so no scheduled total is billed)"
        }

    fun tankRows(result: TankResult, mark: String = "Tank"): List<BoqRow> =
        tankRows(result.concreteVolume, result.steelWeight, result.length, result.width, result.height, mark,
            isCircular = result.type.name.contains("CIRCULAR"),
            baseThicknessM = result.baseThickness / 1000.0,
            wallThicknessM = result.wallThickness / 1000.0,
            steelBasis = com.civileg.app.domain.calculations.base.TankSteelBasis.note(
                result.steelFromSchedule, result.type.name.contains("CIRCULAR")))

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
        mark: String = "Strap footing"
    ): List<BoqRow> {
        // From the result, for the same reason the bar schedule takes it from there: a caller's own number is not the
        // distance the design ran on.
        val distanceM = InputGuard.positive(
            "distanceBetweenColumnsMm",
            InputGuard.notNull("distanceBetweenColumnsMm", result.distanceBetweenColumnsMm)
        ) / 1000.0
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
        isCircular: Boolean = false,
        baseThicknessM: Double = 0.0,
        wallThicknessM: Double = 0.0,
        // The sentence beside the steel figure, from the result that produced it: the schedule's total, or the statement
        // that no schedule was issued and no weight is computed.
        steelBasis: String = com.civileg.app.domain.calculations.base.TankSteelBasis.NO_SCHEDULE_NOTE
    ): List<BoqRow> {
        // Circular tank: lengthM is the diameter.
        //
        // A tank wall is cast between two forms, so the formwork is the area in contact on both sides: the outer face and
        // the inner face, each at the height. The row used to bill one face at the outer perimeter, which is neither of
        // the two answers - on a 4 x 3 m tank with 250 mm walls that is 35.00 m2 against 65.00 m2 of form actually
        // erected, and on the 6 m circular tank 62.20 against 118.71. The page's own pit carries a 250 mm working space
        // all round (L + 0.5), which is there to erect and strip that outer form.
        val outerWallForm = if (isCircular) Math.PI * lengthM * heightM else 2 * (lengthM + widthM) * heightM
        val innerWallForm = if (wallThicknessM > 0.0) {
            if (isCircular) {
                Math.PI * (lengthM - 2 * wallThicknessM) * heightM
            } else {
                2 * ((lengthM - 2 * wallThicknessM) + (widthM - 2 * wallThicknessM)) * heightM
            }
        } else 0.0
        val wallFormArea = if (wallThicknessM > 0.0) outerWallForm + innerWallForm else 0.0
        // The base is cast on blinding - the page bills the blinding as its own row - so its underside is not formed and
        // there is no soffit to take off. What is formed is the edge, the perimeter at the base thickness. The row used
        // to bill the whole footprint as "Formwork - base", which on a 4 x 3 m tank with a 250 mm base was 12.0 m2
        // against the 3.5 m2 of edge that is actually built.
        //
        // An elevated tank's floor is a suspended slab with a soffit; this page offers no elevated type today, so that
        // case is not branched here rather than being branched untested.
        val baseEdgeForm = if (baseThicknessM > 0.0) {
            if (isCircular) Math.PI * lengthM * baseThicknessM else 2 * (lengthM + widthM) * baseThicknessM
        } else 0.0
        val pitArea = if (isCircular) Math.PI * (lengthM + 0.5) * (lengthM + 0.5) / 4.0 else (lengthM + 0.5) * (widthM + 0.5)
        val rows = mutableListOf(
            item(1, "Concrete - $mark", "m3", concreteVolumeM3),
            item(2, "Reinforcement steel - $mark ($steelBasis)", "kg", steelWeightKg),
            if (wallThicknessM > 0.0) {
                item(3, "Formwork - $mark (walls, both faces)", "m2", wallFormArea)
            } else {
                item(3, "Formwork - $mark (walls, both faces): NOT AVAILABLE (the wall thickness is not recorded, so " +
                    "the inner face cannot be taken off)", "n/a", 0.0)
            },
            if (baseThicknessM > 0.0) {
                item(4, "Formwork - $mark (base edges)", "m2", baseEdgeForm)
            } else {
                item(4, "Formwork - $mark (base edges): NOT AVAILABLE (the base thickness is not recorded, so no edge " +
                    "area can be taken off)", "n/a", 0.0)
            }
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
    /**
     * [ribCount] is the member's own rib count, when the page holds one. A one-rib figure times that count is a
     * member total and is printed as that arithmetic; without the count no total can be formed, and the row says so
     * rather than putting a one-rib number in a kg column that the project total would then add up.
     */
    fun hordiReviewRows(
        spanMm: Double, totalMm: Double, toppingMm: Double, ribWidthMm: Double,
        spacingMm: Double, mainBarBodiesWeightKg: Double?, partialPanelBottomWeightKg: Double? = null,
        ribCount: Int? = null
    ): List<BoqRow> = buildList {
        add(item(1, "Net ribs+topping concrete per 1 m periodic strip; excludes support/cross-rib zones", "m3",
            HordiReviewTakeoff.concreteM3(spanMm, totalMm, toppingMm, ribWidthMm, spacingMm)))
        // One sentence per figure, from HordiSlabSteelBasis, so the basis cannot drift from the number. With no
        // schedule at all the row says so instead of disappearing, which would read as steel being zero.
        val ribs = ribCount?.takeIf { it > 0 }
        if (partialPanelBottomWeightKg != null) {
            require(partialPanelBottomWeightKg.isFinite() && partialPanelBottomWeightKg >= 0)
            add(item(2, "Reinforcement steel (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.PARTIAL_PANEL_NOTE})", "kg", partialPanelBottomWeightKg))
        } else if (mainBarBodiesWeightKg != null && ribs != null) {
            require(mainBarBodiesWeightKg.isFinite() && mainBarBodiesWeightKg >= 0)
            add(item(2,
                "Reinforcement steel - " +
                    com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.totalLabel(mainBarBodiesWeightKg, ribs) +
                    " (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.TOTAL_NOTE})",
                "kg", com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.totalKg(mainBarBodiesWeightKg, ribs)))
        } else if (mainBarBodiesWeightKg != null) {
            add(item(2, "Reinforcement steel (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.ONE_RIB_NOTE})", "kg", mainBarBodiesWeightKg))
        } else {
            add(item(2, "Reinforcement steel: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.HordiSlabSteelBasis.NONE_NOTE})", "n/a", 0.0))
        }
        add(item(size + 1, "Soffit plan area per 1 m strip; not a shuttering system takeoff", "m2", spanMm / 1000))
    }


    fun hordiSlabRows(
        spanM: Double,
        totalThicknessM: Double,
        steelWeightKgPerMetre: Double,
        mark: String = "Hordi slab",
        /** The basis sentence for the figure, from HordiSlabSteelBasis: no default, so it cannot go unstated. */
        steelBasis: String
    ): List<BoqRow> = listOf(
        item(1, "Concrete - $mark (per 1 m width)", "m3", spanM * totalThicknessM),
        item(2, "Reinforcement steel - $mark (per 1 m width; $steelBasis)", "kg", steelWeightKgPerMetre),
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
            item(2, "Reinforcement steel - $mark (${com.civileg.app.domain.calculations.base.FlatSlabSteelBasis.SCHEDULE_NOTE})", "kg", scheduleSteelKg)
        else
            item(2, "Reinforcement steel - $mark: NOT AVAILABLE (${com.civileg.app.domain.calculations.base.FlatSlabSteelBasis.NONE_NOTE})", "n/a", 0.0),
        item(3, "Formwork - $mark (soffit)", "m2", lxM * lyM)
    )
}
