package com.civileg.app.domain.calculations.ecp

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
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ShearReinforcementResult
import kotlin.math.*

/**
 * ECP 203 Waffle Slab Design Implementation
 *
 * References:
 *  - ECP 203-2025 6-2-2: ribbed slabs, which is what a waffle is (ribs in two directions, solid heads)
 *  - ECP 203-2025 §4-2-1-2: Flexural design
 *  - ECP 203-2025 §4-2-2: Shear limit state
 *  - ECP 203-2025 §4-3 with Table 4-10: deflection control
 *
 * Waffle slabs are two-way ribbed slabs with ribs in two directions and solid heads at columns.
 * Design includes:
 *  - Rib design (flexure, shear)
 *  - Solid head design (column heads)
 *  - Topping/slab design
 *  - Punching shear at column heads
 *  - Deflection check
 */
class ECPWaffleSlabDesign : WaffleSlabDesign {

    companion object {
        private const val RIB_COVER_MM = 20.0   // app's assumed cover for the rib layout
        private const val RIB_LINK_MM = 8.0      // app's assumed link dia for the rib layout
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        // PHI_SHEAR لا تزال مستخدمة في القص الثاقب بالأسفل (طريقة ACI - تحتاج مراجعة منفصلة)
        private const val PHI_SHEAR = 0.75
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0
        private const val CONCRETE_UNIT_WEIGHT = 25.0
        private const val STEEL_UNIT_WEIGHT = 7850.0
        private const val MIN_RIB_WIDTH = 100.0
        private const val MIN_TOPPING = 50.0
        private const val MAX_RIB_SPACING = 600.0
        private const val COVER = 20.0
        private const val PI = 3.141592653589793
    }

    override fun design(input: WaffleSlabInput): WaffleSlabResult {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        // ECP 203 Table 4-1 prints the flexural limits for seven grades only, so a grade between rows has no
        // Rmax and no moment cap to design the ribs against. The page refuses it here, in the result the verdict and
        // the warnings block are both read from, rather than designing the ribs with a bound it does not have.
        com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits.printedRowOrNull(input.fy)
            ?: return WaffleSlabDesign.refused(
                com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits.refusalMessage(input.fy)
            )
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("ribHeight", input.ribHeight)
        InputGuard.positive("ribWidth", input.ribWidth)
        InputGuard.positive("ribSpacing", input.ribSpacing)
        InputGuard.positive("toppingThickness", input.toppingThickness)
        InputGuard.positive("clearCover", input.clearCover)
        require(input.clearCover < input.ribHeight) { "Clear cover must be less than rib height" }
        require(input.ribSpacing > input.ribWidth) { "Rib spacing must exceed rib width" }
        InputGuard.nonNegative("deadLoad", input.deadLoad)
        InputGuard.nonNegative("liveLoad", input.liveLoad)
        InputGuard.nonNegative("supportWidthMm", input.supportWidthMm)
        require(input.supportWidthMm < input.lx) { "Support width must be smaller than the span it supports" }
        if (input.supportCase == WaffleSlabDesign.SupportCase.UNSPECIFIED) return WaffleSlabDesign.refused("Select the support case explicitly: beams or columns")
        if (input.supportCase != WaffleSlabDesign.SupportCase.ON_BEAMS) {
            return WaffleSlabDesign.refused("slab carried directly on columns: the design reference needs a drop panel and a flat-slab analysis, which this page does not implement, so a waffle result for this case would not describe a system the reference covers")
        }
        return com.civileg.app.domain.calculations.base.WaffleBeamDesign.run(
            this, input
        )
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
        clearCover: Double,
        toppingThickness: Double
    ): WaffleSlabDesign.RibDesignResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        val grade = com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits.printedRowOrThrow(fy)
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
        // Concrete-only shear is permitted only inside the depth limit of 4-2-2-1-6(د)(2).
        // The printed clause says half the stem width (عرض الجذع), whichever is larger: the stem is the rib web.
        val toppingMm = maxOf(toppingThickness, 0.0)
        val stemWidthMm = ribWidth
        val shearLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyDepthLimitMm(toppingMm, stemWidthMm)
        val shearEligible = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyGeometryEligible(ribHeight, toppingMm, stemWidthMm)
        val shearInadmissible: String? = if (shearEligible) null else
            "Rib shear fails the concrete-only depth limit: ECP 203-2025 4-2-2-1-6(د)(2) permits concrete-only shear design of a hollow-block rib only when the depth does not exceed max(250 mm, 2.5 x flange thickness, stem width/2) = ${"%.0f".format(shearLimitMm)} mm, and this rib is ${"%.0f".format(ribHeight)} mm. Next step: design shear links for the rib, or bring the rib depth to ${"%.0f".format(shearLimitMm)} mm or less, or widen the rib web so that half of it reaches ${"%.0f".format(ribHeight)} mm. None of these is designed on this page"
        val fc = fcu / GAMMA_C  // engine's own concrete strength for the rectangular block
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS, com.civileg.app.domain.calculations.base.WaffleRibCalc.ecpFlex(fcu, grade, ribWidth),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            clearCover, 0.0,
            { d, asCalc -> com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.minimumFlexuralSteelMm2(fcu, fy, ribWidth, ribHeight, d, asCalc, true) },
            com.civileg.app.domain.calculations.base.WaffleRibCalc.Shear(
                { d, _, _, _ -> 0.16 * sqrt(fcu / GAMMA_C) * ribWidth * d / 1000.0 },
                1.0,
                "ECP 203-2025 Eq 4-29: qcu = 0.16 sqrt(fcu/gc), concrete alone, no phi; QR = qcu bw d as the design reference",
                inadmissible = shearInadmissible
            ),
            "Rib shear is not computed: no sourced concrete-shear procedure is implemented for this code's ribs, so the rib cannot be accepted",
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
            com.civileg.app.domain.calculations.base.WaffleHeadCalc.Code.ECP, fcu, solidHeadSize, columnSize, totalDepth, max(axialLoad, shear))
    }

    /** Not computed: no sourced waffle deflection procedure. Reports zero and not safe, never a pass. */
    override fun checkDeflection(
        span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double,
        fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult {
        InputGuard.positive("span", span)
        return FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
    }

    private fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double {
        // ECP 203 3-2-1-1 Eq [3-1], read from CodeProvisions, the one object that holds the pair.
        val gravity = CodeProvisions.forCode(DesignCode.ECP)
        return gravity.loadFactorDead * deadLoad + gravity.loadFactorLive * liveLoad
    }
}