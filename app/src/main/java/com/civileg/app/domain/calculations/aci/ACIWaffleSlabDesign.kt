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
        // The same two preconditions, evaluated from the page's own inputs. No clause numbers here: no ACI 318-14
        // page has been read for this file, and the numbers must not be copied across from SBC.
        val longToShort = input.ly / input.lx
        if (longToShort > 2.0) return WaffleSlabDesign.refused(
            String.format(
                "The direct design method covers panels whose longer-to-shorter ratio is not more than 2, and this panel is %.2f. Design the panel by another two-way procedure, or bring the ratio within 2.",
                longToShort
            )
        )
        if (input.liveLoad > 2.0 * input.deadLoad) return WaffleSlabDesign.refused(
            String.format(
                "The direct design method covers panels whose unfactored live load is not more than twice the unfactored dead load, and this panel has live %.2f against dead %.2f kN/m2. Reduce the live load, or design the panel by another two-way procedure.",
                input.liveLoad, input.deadLoad
            )
        )
        val r = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, true)
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
            safetyChecks = r.geometryChecks.map { SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed) },
            warnings = listOf("Checks run: geometry limits and topping temperature steel. Support case " + input.supportCase.name + ": panel analysis, punching, serviceability and fabrication schedule are not produced on this path"),
            codeNotes = listOf(r.referenceLabel) + r.notes + listOf("Topping temperature minimum only: ${r.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${r.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities.")
        )
    }

    override fun designRib(fcu: Double, fy: Double, ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double, totalLoad: Double, loadCombination: LoadCombination, clearCover: Double, toppingThickness: Double): WaffleSlabDesign.RibDesignResult {
        com.civileg.app.domain.calculations.InputGuard.positive("ribSpacing", ribSpacing)
        return WaffleSlabDesign.RibDesignResult(RebarResult(0,0,0,0.0,0.0,0.0), ShearReinforcementResult(isSafe = false), false, 0.0,
            warnings = listOf("Rib flexure check needs the optional advanced waffle moment/d/As group: an area load is not an established two-way rib demand."),
            refusalReason = "Rib flexure and shear need the two-way panel analysis of this ribbed panel: the per-rib moment and shear that the panel load produces. This page does not run that analysis, and an area load divided by the rib spacing is not a rib demand.")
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
