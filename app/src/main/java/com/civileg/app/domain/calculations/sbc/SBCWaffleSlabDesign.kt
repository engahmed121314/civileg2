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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.lx", input.lx)
        InputGuard.positive("input.ly", input.ly)
        InputGuard.positive("input.ribWidth", input.ribWidth)
        InputGuard.positive("input.ribHeight", input.ribHeight)
        InputGuard.positive("input.ribSpacing", input.ribSpacing)
        InputGuard.positive("input.columnWidth", input.columnWidth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()

        codeNotes.add(CodeReference.SBC.SLAB_TWO_WAY)
        codeNotes.add("SBC 304 §6-4: Waffle Slab Design")
        codeNotes.add("φ_shear = $PHI_SHEAR (SBC 304-CR-18 Table 21.2.1b p.169); φ_flex = $PHI_FLEXURE assumes a tension-controlled section (21.2.2, not checked)")
        codeNotes.add("Load: Wu = 1.4×DL + 1.7×LL (SBC 304-CR-18 Table 5.3.1b, p.32; 1.2D + 1.6L only with approved special inspection)")

        val fc = input.fcu

        // ── 1. Load combinations per SBC 304 §3-2 ───────────────
        val wu = 1.4 * input.deadLoad + 1.7 * input.liveLoad  // SBC 304-CR-18 Table 5.3.1(b), p.32
        codeNotes.add("Wu = 1.4×DL + 1.7×LL = ${String.format("%.2f", wu)} kN/m²")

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

        // ── 3. Column strip moment for solid head ─────────────────────
        val axialLoad = wu * input.lx * input.ly / 1e6  // kN (total factored load)
        val columnStripMoment = wu * input.lx * input.ly / 1e6 * input.lx / 1000.0 / 32.0  // kN.m approx
        val columnShear = axialLoad  // kN (punching shear demand ≈ Vu)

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

        // ── 8. Quantities ────────────────────────────────────────────
        val numRibsX = max(1, (input.lx / input.ribSpacing).toInt())
        val numRibsY = max(1, (input.ly / input.ribSpacing).toInt())
        val ribVolume = (input.ribWidth * input.ribHeight * (input.lx + input.ly)) / 1e9
        val toppingVolume = (input.lx * input.ly * input.toppingThickness) / 1e9
        val solidHeadVolume = (input.solidHeadSize * input.solidHeadSize * 0.2) / 1e6 *
                (input.lx / input.ribSpacing * input.ly / input.ribSpacing)
        val concreteVolume = ribVolume + toppingVolume + solidHeadVolume
        val providedSteel = ribDesign.flexureReinforcement.providedArea
        val providedSteelY = ribDesignY.flexureReinforcement.providedArea
        val steelWeight = ((numRibsX * providedSteelY * (input.ly / 1000.0) / 1e6) + (numRibsY * providedSteel * (input.lx / 1000.0) / 1e6)) * STEEL_UNIT_WEIGHT

        val isSafe = ribDesign.isSafe && ribDesignY.isSafe && punchingShearCheck.isSafe && com.civileg.app.domain.calculations.base.WaffleHeadCalc.HEAD_FLEXURE_AND_DEFLECTION_COMPUTED
        val punchUtil = punchingShearCheck.utilizationRatio
        val utilizationRatio = maxOf(ribDesign.utilizationRatio, ribDesignY.utilizationRatio, punchUtil)

        if (!isSafe) warnings.add("⚠ Waffle slab is not accepted: a SBC 304-CR-18 check failed or is not computed")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        safetyChecks.add(SafetyCheckItem("Rib flexure and shear", ribDesign.utilizationRatio, 1.0, "see rib notes", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear at the solid head", punchUtil, 1.0, "SBC 304-CR-18 Table 22.6.5.2 p.183", passed = punchingShearCheck.isSafe))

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
            cost = concreteVolume * CONCRETE_COST_PER_M3 + steelWeight * STEEL_COST_PER_KG
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // RIB DESIGN — SBC 304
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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribHeight", ribHeight)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.nonNegative("totalLoad", totalLoad)
        InputGuard.notNull("loadCombination", loadCombination)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val fc = 0.8 * fcu  // app's cube-to-cylinder conversion (same as SBCBeam); not stated in the supplied SBC 304 copy
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, listOf(12, 14, 16, 20, 25, 32), com.civileg.app.domain.calculations.base.WaffleRibCalc.phiFlex(fc, fy, ribWidth, PHI_FLEXURE),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            RIB_COVER_MM, RIB_LINK_MM,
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