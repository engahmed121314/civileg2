package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.FlatSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SolidHeadDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.PunchingShearCheck
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ShearReinforcementResult
import kotlin.math.*

/**
 * SBC 304 Waffle Slab Design Implementation
 *
 * References:
 *  - SBC 304 §6-4: Waffle slabs (ribbed slabs with solid heads)
 *  - SBC 304 §4-2: Flexural design
 *  - SBC 304 §4-3: Shear design
 *  - SBC 304 §6-3: Deflection control
 *
 * Key SBC 304 differences from ACI:
 *  - Uses fcu directly (cube strength), not f'c = 0.8×fcu
 *  - Material safety factors: γc = 1.5, γs = 1.15
 *  - Strength reduction: φ_flexure = 0.9, φ_shear = 0.75
 *  - Load factors: 1.4DL + 1.7LL (SBC 304-CR-18 Table 5.3.1b, p.32)
 */
class SBCWaffleSlabDesign : WaffleSlabDesign {

    companion object {
        private const val RIB_COVER_MM = 20.0   // app's assumed cover for the rib layout
        private const val RIB_LINK_MM = 8.0      // app's assumed link dia for the rib layout
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0
        private const val CONCRETE_UNIT_WEIGHT = 25.0
        private const val STEEL_UNIT_WEIGHT = 7850.0
        private const val COVER = 20.0
        private const val PI = 3.141592653589793
        private const val CONCRETE_COST_PER_M3 = 500.0
        private const val STEEL_COST_PER_KG = 1.5
    }

    override fun design(input: WaffleSlabInput): WaffleSlabResult {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("ribHeight", input.ribHeight)
        InputGuard.positive("ribWidth", input.ribWidth)
        InputGuard.positive("ribSpacing", input.ribSpacing)
        InputGuard.positive("toppingThickness", input.toppingThickness)
        InputGuard.nonNegative("deadLoad", input.deadLoad)
        InputGuard.nonNegative("liveLoad", input.liveLoad)
        if (input.supportCase == WaffleSlabDesign.SupportCase.UNSPECIFIED) return WaffleSlabDesign.notAssessed("Select the support case explicitly: beams or columns")
        if (input.supportCase != WaffleSlabDesign.SupportCase.ON_BEAMS) {
            return WaffleSlabDesign.notAssessed("slab carried directly on columns: El-Leithy p.307 needs a drop panel and a flat-slab analysis, which is not implemented; punching, head steel and rib design are not assessed")
        }
        return WaffleSlabDesign.notAssessed("The complete two-way joist analysis, detailing and deflection method has not been verified for this code. No fabrication schedule or quantities are issued.")
    }

    // ════════════════════════════════════════════════════════════════════════════════════

    override fun designRib(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribHeight: Double,
        ribSpacing: Double,
        clearSpan: Double,
        totalLoad: Double,
        loadCombination: LoadCombination,
        clearCover: Double
    ): WaffleSlabDesign.RibDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribHeight", ribHeight)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.positive("clearCover", clearCover)
        require(clearCover < ribHeight) { "Clear cover must be less than rib height" }
        InputGuard.nonNegative("totalLoad", totalLoad)
        InputGuard.notNull("loadCombination", loadCombination)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val fc = 0.8 * fcu  // app's cube-to-cylinder conversion (same as SBCBeam); not stated in the supplied SBC 304 copy
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, listOf(12, 14, 16, 20, 25, 32), com.civileg.app.domain.calculations.base.WaffleRibCalc.phiFlex(fc, fy, ribWidth, PHI_FLEXURE),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            clearCover, 0.0,
            { d, _ -> max(0.25 * sqrt(fc) / fy, 1.4 / fy) * ribWidth * d }, // minimum steel: SBC 304-CR-18 9.6.1.2 p.68,
            com.civileg.app.domain.calculations.base.WaffleRibCalc.sbcShear(fc, ribWidth),
            "Rib shear is not computed",
            warnings, codeNotes
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // SOLID HEAD DESIGN
    // ═══════════════════════════════════════════════════════════════════════════════════

    override fun designSolidHead(
        fcu: Double, fy: Double, solidHeadSize: Double, ribWidth: Double, columnSize: Double,
        axialLoad: Double, moment: Double, totalDepth: Double
    ): WaffleSlabDesign.SolidHeadDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)
        // Head flexure is not computed: no sourced procedure. Zero reinforcement, never safe.
        val punching = checkPunchingShear(fcu, fy, solidHeadSize, columnSize, axialLoad, axialLoad, totalDepth)
        return WaffleSlabDesign.SolidHeadDesignResult(RebarResult(0, 0, 0, 0.0, 0.0, 0.0), punching, false)
    }

    override fun checkPunchingShear(
        fcu: Double, fy: Double, solidHeadSize: Double, columnSize: Double,
        axialLoad: Double, shear: Double, totalDepth: Double
    ): WaffleSlabDesign.PunchingShearCheck {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)
        return com.civileg.app.domain.calculations.base.WaffleHeadCalc.punching(
            com.civileg.app.domain.calculations.base.WaffleHeadCalc.Code.SBC_ACI, fcu, solidHeadSize, columnSize, totalDepth, max(axialLoad, shear))
    }

    /** Not computed: no sourced waffle deflection procedure. Reports zero and not safe, never a pass. */
    override fun checkDeflection(
        span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double,
        fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult {
        InputGuard.positive("span", span)
        return FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
    }

}