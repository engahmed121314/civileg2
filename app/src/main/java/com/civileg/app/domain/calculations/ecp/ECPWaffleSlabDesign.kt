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
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ShearReinforcementResult
import kotlin.math.*

/**
 * ECP 203 Waffle Slab Design Implementation
 *
 * References:
 *  - ECP 203 §6-4: Waffle slabs (ribbed slabs with solid heads)
 *  - ECP 203 §4-2: Flexural design
 *  - ECP 203 §4-3: Shear design
 *  - ECP 203 §6-3: Deflection control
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
        private const val PHI_FLEXURE = 0.9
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
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("ribHeight", input.ribHeight)
        InputGuard.positive("ribWidth", input.ribWidth)
        InputGuard.nonNegative("deadLoad", input.deadLoad)
        InputGuard.nonNegative("liveLoad", input.liveLoad)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()

        codeNotes.add(CodeReference.ECP.SLAB_TWO_WAY)
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S (ECP 203-2025); no phi factor in ECP flexure and shear")

        // ── 1. Input validation ─────────────────────────────────────
        if (input.lx <= 0 || input.ly <= 0) {
            return WaffleSlabResult(
                isSafe = false, utilizationRatio = 2.0,
                warnings = listOf("Invalid spans"),
                concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
            )
        }

        // ── 2. Geometry validation ──────────────────────────────────
        val ribSpacing = input.ribSpacing
        if (input.ribSpacing > 600) {
            warnings.add("Rib spacing ${input.ribSpacing.toInt()} mm exceeds ECP 203 limit of 600 mm")
        }

        // ── 3. Load calculations ────────────────────────────────────
        val wu = getFactoredLoad(input.deadLoad, input.liveLoad) // kN/m²
        codeNotes.add("Wu = 1.4×DL + 1.6×LL = ${String.format("%.2f", wu)} kN/m²")

        // ── 4. Rib Design ───────────────────────────────────────────
        val ribDesign = designRib(
            fcu = input.fcu,
            fy = input.fy,
            ribWidth = input.ribWidth,
            ribHeight = input.ribHeight,
            ribSpacing = input.ribSpacing,
            clearSpan = input.lx,
            totalLoad = wu,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val ribDesignY = designRib(
            fcu = input.fcu,
            fy = input.fy,
            ribWidth = input.ribWidth,
            ribHeight = input.ribHeight,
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
        val punchingShearCheck = com.civileg.app.domain.calculations.base.WaffleHeadCalc.punching(
            com.civileg.app.domain.calculations.base.WaffleHeadCalc.Code.ECP, input.fcu, input.solidHeadSize, input.columnWidth,
            input.ribHeight + input.toppingThickness, columnLoad, wu)
        codeNotes.add("Punching: Vu = Qup = Ru - wu (c+d)^2 (ECP 203-2025 Fig 6-12c p.6-28, Eq 4-44 p.4-26); d from the assumed 16 mm head bar")
        codeNotes.addAll(com.civileg.app.domain.calculations.base.WaffleHeadCalc.ecpHeadFlexure(
            input.fcu, input.fy, input.lx, input.ly, input.columnWidth, input.ribHeight + input.toppingThickness,
            wu, input.deadLoad, input.liveLoad).notes)
        val solidHeadDesign: WaffleSlabDesign.SolidHeadDesignResult? = null
        val deflectionCheck: com.civileg.app.domain.calculations.base.FlatSlabDesign.DeflectionResult? = null
        warnings.add("Solid head flexure is PRELIMINARY (flat-slab method on a waffle slab, conditions not met, see notes); the result is PRELIMINARY")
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
        val steelWeight = ((numRibsX * providedSteelY * (input.ly / 1000.0) / 1e6) + (numRibsY * providedSteel * (input.lx / 1000.0) / 1e6)) * 7850.0

        val isSafe = ribDesign.isSafe && ribDesignY.isSafe && punchingShearCheck.isSafe && com.civileg.app.domain.calculations.base.WaffleHeadCalc.HEAD_FLEXURE_AND_DEFLECTION_COMPUTED
        val punchUtil = punchingShearCheck.utilizationRatio
        val utilizationRatio = maxOf(ribDesign.utilizationRatio, ribDesignY.utilizationRatio, punchUtil)

        if (!isSafe) warnings.add("⚠ Waffle slab is not accepted: a ECP 203-2025 check failed or is not computed")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        safetyChecks.add(SafetyCheckItem("Rib flexure and shear", ribDesign.utilizationRatio, 1.0, "see rib notes", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear at the solid head", punchUtil, 1.0, "ECP 203-2025 p.4-27/4-28", passed = punchingShearCheck.isSafe))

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
    // RIB DESIGN — ECP 203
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
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribHeight", ribHeight)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.notNull("loadCombination", loadCombination)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val fc = fcu / GAMMA_C  // engine's own concrete strength for the rectangular block
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS, com.civileg.app.domain.calculations.base.WaffleRibCalc.ecpFlex(fcu, fy, ribWidth),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            RIB_COVER_MM, RIB_LINK_MM,
            { d, asCalc -> com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.minimumFlexuralSteelMm2(fcu, fy, ribWidth, ribHeight, d, asCalc, true) },
            com.civileg.app.domain.calculations.base.WaffleRibCalc.Shear({ d, _, _, _ -> 0.16 * sqrt(fcu / GAMMA_C) * ribWidth * d / 1000.0 }, 1.0, "ECP 203-2025 Eq 4-29 p.4-19: qcu = 0.16 sqrt(fcu/gc), concrete alone, no phi"),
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
        return 1.4 * deadLoad + 1.6 * liveLoad
    }
}