package com.civileg.app.domain.calculations.aci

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
 * ACI 318 Waffle Slab Design Implementation
 *
 * References:
 *  - ACI 318 Ch.8: Two-way slabs (waffle slabs treated as two-way joist systems)
 *  - ACI 318 §9: Flexural design
 *  - ACI 318 §22: Shear design
 *  - ACI 318 §22.6: Punching shear
 *  - ACI 318 §24.2: Deflection control
 *
 * Key ACI differences from ECP:
 *  - Uses f'c (cylinder strength) = 0.8 * fcu
 *  - φ_flexure = 0.9, φ_shear = 0.75
 *  - Load combination: 1.2D + 1.6L
 *  - β1 = 0.85 for f'c ≤ 4000 psi (28 MPa)
 *  - A_s,min = max(0.25√f'c/fy, 1.4/fy) × b × d
 */
class ACIWaffleSlabDesign : WaffleSlabDesign {

    companion object {
        private const val RIB_COVER_MM = 20.0   // app's assumed cover for the rib layout
        private const val RIB_LINK_MM = 8.0      // app's assumed link dia for the rib layout
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val BETA_1 = 0.85
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0
        private const val CONCRETE_UNIT_WEIGHT = 24.0  // kN/m³ (ACI normal weight)
        private const val STEEL_UNIT_WEIGHT = 7850.0
        private const val PI = 3.141592653589793
    }

    override fun design(input: WaffleSlabInput): WaffleSlabResult {
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("ribWidth", input.ribWidth)
        InputGuard.positive("ribHeight", input.ribHeight)
        InputGuard.positive("ribSpacing", input.ribSpacing)
        InputGuard.positive("columnWidth", input.columnWidth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()

        codeNotes.add(CodeReference.ACI.SLAB_TWO_WAY)
        codeNotes.add("ACI 318 Ch.8: Waffle Slab Design (Two-Way Joist System)")
        codeNotes.add("φ_flexure = $PHI_FLEXURE, φ_shear = $PHI_SHEAR")
        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", input.fcu * 0.8)} MPa")

        val fc = input.fcu * 0.8  // cylinder strength

        // ── 1. Load combinations per ACI 318 §5.3.1 ───────────────
        val wu = 1.2 * input.deadLoad + 1.6 * input.liveLoad
        codeNotes.add("Wu = 1.2×DL + 1.6×LL = ${String.format("%.2f", wu)} kN/m²")

        // ── 2. Rib Design ───────────────────────────────────────────
        val ribDesign = designRib(
            fcu = input.fcu, fy = input.fy,
            ribWidth = input.ribWidth, ribHeight = input.ribHeight,
            ribSpacing = input.ribSpacing,
            clearSpan = input.lx,
            totalLoad = wu,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val ribDesignY = designRib(
            fcu = input.fcu, fy = input.fy,
            ribWidth = input.ribWidth, ribHeight = input.ribHeight,
            ribSpacing = input.ribSpacing,
            clearSpan = input.ly,
            totalLoad = wu,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        warnings.addAll(ribDesignY.warnings.map { "Ribs along Y: $it" })
        warnings.addAll(ribDesign.warnings)
        codeNotes.addAll(ribDesign.codeNotes)

        // ── Column load, punching at the solid head (sourced); head flexure and deflection are not computed ──
        val columnLoad = wu * input.lx * input.ly / 1e6  // kN: tributary area x factored wu (wu already includes the dead load entered)
        codeNotes.add("Column load = wu x lx x ly = ${String.format("%.1f", columnLoad)} kN (tributary area, factored once)")
        val punchingShearCheck = checkPunchingShear(
            fcu = input.fcu, fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            columnSize = input.columnWidth,
            axialLoad = columnLoad,
            shear = columnLoad,
            totalDepth = input.ribHeight + input.toppingThickness
        )
        val solidHeadDesign: WaffleSlabDesign.SolidHeadDesignResult? = null
        val deflectionCheck: com.civileg.app.domain.calculations.base.FlatSlabDesign.DeflectionResult? = null
        warnings.add("Solid head flexural reinforcement is not computed (no sourced procedure in this engine); the result is PRELIMINARY")
        warnings.add("Waffle slab deflection is not computed (no sourced procedure in this engine); the result is PRELIMINARY")

        // ── 6. Quantities ────────────────────────────────────────────
        val numRibsX = max(1, (input.lx / input.ribSpacing).toInt())
        val numRibsY = max(1, (input.ly / input.ribSpacing).toInt())
        val ribVolume = (input.ribWidth * input.ribHeight * (input.lx + input.ly)) / 1e9
        val toppingVolume = (input.lx * input.ly * input.toppingThickness) / 1e9
        val solidHeadVolume = (input.solidHeadSize * input.solidHeadSize * 0.2) / 1e6 *
                (input.lx / input.ribSpacing * input.ly / input.ribSpacing)
        val concreteVolume = ribVolume + toppingVolume + solidHeadVolume
        val providedSteel = ribDesign.flexureReinforcement.providedArea
        val providedSteelY = ribDesignY.flexureReinforcement.providedArea
        val steelWeight = ((numRibsX * providedSteelY * (input.ly / 1000.0) / 1e6) + (numRibsY * providedSteel * (input.lx / 1000.0) / 1e6)) * 7850.0

        val isSafe = ribDesign.isSafe && ribDesignY.isSafe && punchingShearCheck.isSafe && com.civileg.app.domain.calculations.base.WaffleHeadCalc.HEAD_FLEXURE_AND_DEFLECTION_COMPUTED
        val punchUtil = punchingShearCheck.utilizationRatio
        val utilizationRatio = maxOf(ribDesign.utilizationRatio, ribDesignY.utilizationRatio, punchUtil)

        if (!isSafe) warnings.add("⚠ Waffle slab is not accepted: a ACI 318 check failed or is not computed")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        safetyChecks.add(SafetyCheckItem("Rib flexure and shear", ribDesign.utilizationRatio, 1.0, "see rib notes", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear at the solid head", punchUtil, 1.0, "SBC 304-CR-18 Table 22.6.5.2 p.183 (ACI 318-14 text)", passed = punchingShearCheck.isSafe))

        return WaffleSlabResult(
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            ribDesign = ribDesign,
            ribDesignY = ribDesignY,
            solidHeadDesign = solidHeadDesign,
            punchingShearCheck = punchingShearCheck,
            deflectionCheck = deflectionCheck,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            cost = concreteVolume * 500.0 + steelWeight * 1.5
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // RIB DESIGN — ACI 318
    // ════════════════════════════════════════════════════════════════════════════════════

    override fun designRib(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribHeight: Double,
        ribSpacing: Double,
        clearSpan: Double,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): WaffleSlabDesign.RibDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val fc = fcu * 0.8  // engine's own concrete strength for the rectangular block
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, listOf(12, 14, 16, 20, 25, 32), com.civileg.app.domain.calculations.base.WaffleRibCalc.phiFlex(fc, fy, ribWidth, PHI_FLEXURE),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            RIB_COVER_MM, RIB_LINK_MM,
            { d, _ -> max(0.25 * sqrt(fc) / fy, 1.4 / fy) * ribWidth * d }, // minimum steel: ACI 318 9.6.1.2,
            com.civileg.app.domain.calculations.base.WaffleRibCalc.sbcShear(fc, ribWidth),
            "Rib shear is not computed",
            warnings, codeNotes
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // SOLID HEAD DESIGN
    // ════════════════════════════════════════════════════════════════════════════════════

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