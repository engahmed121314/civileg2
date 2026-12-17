package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.entities.*

/**
 * SBC 304-CR-18 waffle page.
 *
 * The rib is computed from the demand the engineer enters - positive moment per metre, adopted d, adopted As per rib,
 * and factored shear per metre at the same section - through the same [WaffleRibCalc] path the ECP waffle page uses,
 * with an SBC flexure ([SBCRibFlex], 22.2 with 9.6.1.2 minimum steel) and the SBC shear of 8.8.1.5 ([SBCRibShear]).
 *
 * The demand is ENTERED, not derived: this page performs no panel analysis, so it does not turn an area load into a
 * rib moment, and it does not fill a missing moment with a default. Blank inputs leave the rib checks not assessed and
 * the result says which input is missing. 8.10.2 direct design is the row that would remove the need to ask for a
 * moment at all.
 */
class SBCWaffleSlabDesign : WaffleSlabDesign {
    override fun design(input: WaffleSlabDesign.WaffleSlabInput): WaffleSlabDesign.WaffleSlabResult {
        // The same input guards the ECP path applies. The matrix run showed a clear cover deeper than the rib accepted here.
        com.civileg.app.domain.calculations.InputGuard.notNull("input", input)
        com.civileg.app.domain.calculations.InputGuard.positive("fcu", input.fcu)
        com.civileg.app.domain.calculations.InputGuard.positive("fy", input.fy)
        com.civileg.app.domain.calculations.InputGuard.positive("lx", input.lx)
        com.civileg.app.domain.calculations.InputGuard.positive("ly", input.ly)
        com.civileg.app.domain.calculations.InputGuard.positive("ribHeight", input.ribHeight)
        com.civileg.app.domain.calculations.InputGuard.positive("ribWidth", input.ribWidth)
        com.civileg.app.domain.calculations.InputGuard.positive("ribSpacing", input.ribSpacing)
        com.civileg.app.domain.calculations.InputGuard.positive("clearCover", input.clearCover)
        require(input.clearCover < input.ribHeight) { "Clear cover must be less than rib height" }
        require(input.ribSpacing > input.ribWidth) { "Rib spacing must exceed rib width" }
        require(input.supportWidthMm < input.lx) { "Support width must be smaller than the span it supports" }
        val supports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)
        val slab = SlabType.Waffle(input.ribHeight + input.toppingThickness, input.ribWidth, input.ribHeight, input.ribSpacing, input.lx / 1000.0, input.ly / 1000.0, supports,
            analysisMomentKnMPerM = input.analysisMomentKnMPerM,
            adoptedEffectiveDepthMm = input.adoptedEffectiveDepthMm,
            adoptedSteelAreaMm2PerRib = input.adoptedSteelAreaMm2PerRib,
            analysisShearKnPerM = input.analysisShearKnPerM)
        val review = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, false)
        val geometryRows = review.geometryChecks.map {
            SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed)
        }
        val headAndColumns = "solid head " + input.solidHeadSize + " mm, column " + input.columnWidth + " mm"

        // What the engineer has not entered, named one by one: a blank is not a zero and never becomes a default moment.
        val missing = buildList {
            if (input.analysisMomentKnMPerM == null) add("the factored positive moment per metre")
            if (input.adoptedEffectiveDepthMm == null) add("the adopted effective depth d")
            if (input.adoptedSteelAreaMm2PerRib == null) add("the adopted steel area per rib")
            if (input.analysisShearKnPerM == null) add("the factored shear per metre at the same section")
        }
        if (missing.isNotEmpty()) {
            val reason = if (missing.size == 4)
                "The rib checks have not been assessed: no rib demand has been entered. This page does not derive a rib moment from the area load, and it does not assume one. Enter " + missing.joinToString(", ") + "."
            else "The rib checks have not been assessed: not entered - " + missing.joinToString(", ") + "."
            return WaffleSlabDesign.WaffleSlabResult(
                isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
                safetyChecks = geometryRows,
                warnings = listOf("Checks run: geometry limits and topping temperature steel. Support case " + input.supportCase.name + ": panel analysis, punching, serviceability and fabrication schedule are not produced on this path") +
                    (if (review.geometryChecks.any { !it.passed })
                        listOf("8.8.1.8: joist construction that does not satisfy 8.8.1.1 to 8.8.1.4 shall be designed as slabs and beams, and this page does not design that either")
                    else emptyList()),
                codeNotes = listOf(review.referenceLabel) + review.notes + listOf(
                    "Topping temperature minimum only: ${review.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${review.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities."
                ),
                ribDesignNotComputedReason = reason,
                solidHeadSizeMm = input.solidHeadSize, columnWidthMm = input.columnWidth
            )
        }

        // Demand per rib: the entered values are per metre of width.
        val perRib = input.ribSpacing / 1000.0
        val muRib = input.analysisMomentKnMPerM!! * perRib
        val vuRib = input.analysisShearKnPerM!! * perRib
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val clearSpan = input.lx - input.supportWidthMm
        val rib = WaffleRibCalc.design(
            BeamBarLayout.Code.SBC_ACI, BeamBarLayout.DIAMETERS,
            SBCRibFlex.flex(input.fcu, input.fy, input.ribWidth),
            input.ribWidth, input.ribHeight, input.ribSpacing, clearSpan, 0.0,
            input.clearCover, 0.0,
            { d, asCalc -> SBCRibFlex.atLeastMinimum(asCalc, SBCRibFlex.minimumSteelMm2(input.fcu, input.fy, input.ribWidth, d)) },
            SBCRibShear.ribShear(input.fcu, input.ribWidth),
            "Rib shear is not computed: no sourced concrete-shear capacity was formed for this rib, so the rib cannot be accepted",
            warnings, codeNotes,
            demandMuKnM = muRib, demandVuKn = vuRib
        )
        // Provided against required area, not the RebarResult ratio: on this path the ratio is not provided/required.
        val flexureOk = rib.flexureReinforcement.providedArea > 0.0 &&
            rib.flexureReinforcement.providedArea >= rib.flexureReinforcement.requiredArea - 1e-9
        val shearOk = rib.shearReinforcement.isSafe
        val checks = buildList {
            addAll(geometryRows)
            add(SafetyCheckItem("Rib flexure, SBC 304 22.2 with 9.6.1.2", rib.flexureReinforcement.providedArea, rib.flexureReinforcement.requiredArea, "mm2", flexureOk))
            add(SafetyCheckItem("Rib shear, SBC 304 8.8.1.5 with Table 22.5.5.1", rib.shearReinforcement.utilizationRatio, 1.0, "", shearOk))
        }
        // The verdict follows the checks that ran. Nothing here is a fixed value: flexure and shear both ran on the
        // entered demand, so a pass is a pass on those two and a fail names which one.
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = flexureOk && shearOk,
            utilizationRatio = maxOf(rib.utilizationRatio, if (flexureOk) 0.0 else 2.0),
            assessed = true,
            utilizationIsFailureMarker = false,
            safetyChecks = checks,
            // The list handed to the rib design is the one it appends to; adding rib.warnings again printed every
            // rib warning twice on the page.
            warnings = warnings.toList(),
            // rib.codeNotes IS the list handed to the rib design, which appends to it. Concatenating the local list as
            // well printed every rib note twice on the page - the same mistake the warnings list made, found the same
            // way, by reading a printed result rather than the code.
            codeNotes = listOf(review.referenceLabel) + review.notes + rib.codeNotes + listOf(
                "Topping temperature minimum only: ${review.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${review.toppingTemperatureMaxSpacingMm} mm.",
                "The rib demand is the one entered ($headAndColumns): this page performs no panel analysis, so the moment is not derived from the area load. 8.10.2 direct design is not implemented here.",
                // Two clauses a reader of a designed rib would assume are covered, said plainly so the page does not
                // read as a fully detailed joist. Neither is a topping-temperature quantity: 8.8.1.7 is the steel
                // perpendicular to the ribs, which is a different area in a different direction from the topping
                // minimum printed above, and the two are easy to confuse.
                "Not applied on this page, and named rather than left to be assumed: 8.8.1.6 (at least one bottom bar in each joist continuous and anchored to develop fy at the face of supports) and 8.8.1.7 (reinforcement perpendicular to the ribs at least the shrinkage and temperature area of 24.4, considering load concentrations). The topping temperature minimum printed above is not 8.8.1.7: that clause governs steel crossing the ribs, and this page designs none."
            ),
            ribDesign = rib,
            solidHeadSizeMm = input.solidHeadSize, columnWidthMm = input.columnWidth
        )
    }

    override fun designRib(fcu: Double, fy: Double, ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double, totalLoad: Double, loadCombination: LoadCombination, clearCover: Double, toppingThickness: Double): WaffleSlabDesign.RibDesignResult {
        com.civileg.app.domain.calculations.InputGuard.positive("ribSpacing", ribSpacing)
        return WaffleSlabDesign.RibDesignResult(RebarResult(0,0,0,0.0,0.0,0.0), ShearReinforcementResult(isSafe = false), false, 0.0,
            warnings = listOf("Rib flexure check needs the optional advanced waffle moment/d/As group: an area load is not an established two-way rib demand."))
    }

    override fun checkDeflection(span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double, fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination): FlatSlabDesign.DeflectionResult =
        FlatSlabDesign.DeflectionResult(
            immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0,
            // What runs instead, said plainly: the design() path on this class produces geometry limits, the topping
            // temperature steel and, when the demand is entered, the rib flexure and shear checks - no serviceability check.
            note = "the stand-alone waffle-slab deflection check did not run, and this path produces no " +
                "serviceability check either: it produces the geometry limits, the topping temperature steel and, when " +
                "a demand is entered, the rib flexure and shear checks",
            notAssessed = true
        )
}
