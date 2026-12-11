package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*

/** ACI 318-14 evaluated from SBC 304-CR-18 text. Full panel design remains unassessed. */
class ACIWaffleSlabDesign : WaffleSlabDesign {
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
        val slab = SlabType.Waffle(input.ribHeight + input.toppingThickness, input.ribWidth, input.ribHeight, input.ribSpacing, input.lx / 1000.0, input.ly / 1000.0, supports)
        val r = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, true)
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
            safetyChecks = r.geometryChecks.map { SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed) },
            warnings = listOf("Checks run: geometry limits and topping temperature steel. Support case " + input.supportCase.name + ": panel analysis, punching, serviceability and fabrication schedule are not produced on this path") +
                // 8.8.1.8: a system outside 8.8.1.1 to 8.8.1.4 is required to be designed as slabs and beams, which this page does not do either.
                (if (r.geometryChecks.any { !it.passed })
                    listOf("8.8.1.8: joist construction that does not satisfy 8.8.1.1 to 8.8.1.4 shall be designed as slabs and beams, and this page does not design that either")
                else emptyList()),
            codeNotes = listOf(r.referenceLabel) + r.notes + listOf(
                "Rib steel is not designed here. The clauses that govern a joist rib once a demand exists: 22.2 flexure with the T-beam flange width of 6.3.2.1, 8.8.1.5 shear as 1.1 times the 22.5 value, 9.6.1.2 minimum steel, 8.8.1.6 continuity bar, 8.8.1.7 steel perpendicular to the ribs. None of them is applied on this page.",
                "Topping temperature minimum only: ${r.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${r.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities."
            ),
            // No rib design is produced on this path. The page and the sheet read this field and say so, instead of
            // dropping the rib rows and leaving a page that reads as if there were nothing to report.
            ribDesignNotComputedReason = "no rib reinforcement is designed on this page: the rib demand needs a two-way panel analysis, 8.10 direct design within the limits of 8.10.2 or 8.11 equivalent frame, and this ACI 318 page performs neither"
        )
    }

    override fun designRib(fcu: Double, fy: Double, ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double, totalLoad: Double, loadCombination: LoadCombination, clearCover: Double, toppingThickness: Double): WaffleSlabDesign.RibDesignResult {
        com.civileg.app.domain.calculations.InputGuard.positive("ribSpacing", ribSpacing)
        // Nothing is calculated on this path, so nothing is printed as a number: the areas stay zero because
        // the page has no flexure result to show, but the ratio is NaN and the marker says why, so the card and
        // the sheet print "not calculated" with the reason instead of a 0.0% that reads as a pass.
        return WaffleSlabDesign.RibDesignResult(
            RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
            ShearReinforcementResult(isSafe = false, concreteShearCapacity = Double.NaN),
            isSafe = false,
            utilizationRatio = Double.NaN,
            warnings = listOf(
                "Rib flexure and shear are not calculated on this path: a rib demand only exists once the panel has " +
                    "been analysed as a two-way ribbed slab, and the panel analysis (ACI 318 8.10.2, direct design for a " +
                    "column-supported panel) is not run on this page."
            ),
            utilizationIsFailureMarker = true,
            utilizationMarkerCheck = "ACI 318 8.10.2 panel analysis"
        )
    }

    override fun designSolidHead(fcu: Double, fy: Double, solidHeadSize: Double, ribWidth: Double, columnSize: Double, axialLoad: Double, moment: Double, totalDepth: Double): WaffleSlabDesign.SolidHeadDesignResult =
        WaffleSlabDesign.SolidHeadDesignResult(RebarResult(0,0,0,0.0,0.0,0.0), checkPunchingShear(fcu,fy,solidHeadSize,columnSize,axialLoad,axialLoad,totalDepth), false)

    override fun checkPunchingShear(fcu: Double, fy: Double, solidHeadSize: Double, columnSize: Double, axialLoad: Double, shear: Double, totalDepth: Double): WaffleSlabDesign.PunchingShearCheck {
        // ACI 318 two-way shear as the app already evaluates it from SBC 304-CR-18, the same helper ECP calls with
        // its own code. A zero ratio with the failure marker off read as a pass for a check that was never computed
        // (the matrix run showed 0.0, marker false, against ECP's 2.0 with the marker on).
        com.civileg.app.domain.calculations.InputGuard.positive("fcu", fcu)
        com.civileg.app.domain.calculations.InputGuard.positive("solidHeadSize", solidHeadSize)
        com.civileg.app.domain.calculations.InputGuard.positive("columnSize", columnSize)
        com.civileg.app.domain.calculations.InputGuard.nonNegative("axialLoad", axialLoad)
        return WaffleHeadCalc.punching(WaffleHeadCalc.Code.SBC_ACI, fcu, solidHeadSize, columnSize, totalDepth, maxOf(axialLoad, shear))
    }

    override fun checkDeflection(span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double, fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination): FlatSlabDesign.DeflectionResult =
        FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
}
