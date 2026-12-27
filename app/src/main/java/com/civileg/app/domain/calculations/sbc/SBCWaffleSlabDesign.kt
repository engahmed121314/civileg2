// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*

/** SBC 304-CR-18. Full panel design remains unassessed. */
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
        val slab = SlabType.Waffle(input.ribHeight + input.toppingThickness, input.ribWidth, input.ribHeight, input.ribSpacing, input.lx / 1000.0, input.ly / 1000.0, supports)
        val r = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, false)
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
            safetyChecks = r.geometryChecks.map { SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed) },
            warnings = listOf("Checks run: geometry limits and topping temperature steel. Support case " + input.supportCase.name + ": panel analysis, punching, serviceability and fabrication schedule are not produced on this path") +
                // 8.8.1.8: a system outside 8.8.1.1 to 8.8.1.4 is required to be designed as slabs and beams, which this page does not do either.
                (if (r.geometryChecks.any { !it.passed })
                    listOf("8.8.1.8: joist construction that does not satisfy 8.8.1.1 to 8.8.1.4 shall be designed as slabs and beams, and this page does not design that either")
                else emptyList()),
            codeNotes = listOf(r.referenceLabel) + r.notes + listOf(
                "Rib steel is not designed here. Applied on this path: 8.8.1.7's temperature half, as the topping minimum below. Not applied on this path: 8.8.1.5 rib shear (it needs Vu at one section, which this input set does not carry), 9.6.1.2 minimum steel, 8.8.1.6 continuity bar, and 8.8.1.7's topping flexure under load concentrations. 22.2 flexure runs on the advanced path only, when the optional moment/d/As group is supplied, and it is a web-only rectangular section on the rib width: the 6.3.2.1 flange width of a T-beam is not in that arithmetic, so nothing on either path is a T-beam check.",
                "Topping temperature minimum only: ${r.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${r.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities."
            ),
            // No rib design is produced on this path. The page and the sheet read this field and say so, instead of
            // dropping the rib rows and leaving a page that reads as if there were nothing to report.
            ribDesignNotComputedReason = "no rib reinforcement is designed on this page: the rib demand needs a two-way panel analysis, 8.10 direct design within the limits of 8.10.2 or 8.11 equivalent frame, and this SBC 304 page performs neither",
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
            // What runs instead, said plainly: the design() path on this class produces geometry limits and
            // the topping temperature steel and no serviceability check at all (SBCWaffleSlabDesign.kt:30).
            note = "the stand-alone waffle-slab deflection check did not run, and this path produces no " +
                "serviceability check either: it produces the geometry limits and the topping temperature steel only",
            notAssessed = true
        )
}
