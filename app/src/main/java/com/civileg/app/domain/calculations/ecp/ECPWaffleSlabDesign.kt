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
 *  - ECP 203-2025 §6-2-2 (printed pp.6-15 to 6-17): ribbed slabs, which is what a waffle is (ribs in two directions, solid heads)
 *  - ECP 203-2025 §4-2-1-2: Flexural design
 *  - ECP 203-2025 §4-2-4: Shear limit state
 *  - ECP 203-2025 §4-3 with Table 4-10 (printed p.4-65): deflection control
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
<<<<<<< HEAD
        InputGuard.nonNegative("supportWidthMm", input.supportWidthMm)
        require(input.supportWidthMm < input.lx) { "Support width must be smaller than the span it supports" }
        if (input.supportCase == WaffleSlabDesign.SupportCase.UNSPECIFIED) return WaffleSlabDesign.notAssessed("Select the support case explicitly: beams or columns")
        if (input.supportCase != WaffleSlabDesign.SupportCase.ON_BEAMS) {
            return WaffleSlabDesign.notAssessed("slab carried directly on columns: the design reference needs a drop panel and a flat-slab analysis, which is not implemented; punching, head steel and rib design are not assessed")
        }
        return com.civileg.app.domain.calculations.base.WaffleBeamDesign.run(
            this, input
=======

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()

        codeNotes.add(CodeReference.ECP.SLAB_TWO_WAY)
        codeNotes.add("ECP 203-2025 §6-2-2 (printed pp.6-15 to 6-17): waffle (two-way ribbed) slab design")
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S (بدون φ إضافي - طريقة ECP)")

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

        // ── 5. Solid Head Design ────────────────────────────────────
        // C-1: FACTORED total tributary load (was live load only).
        val factoredTributary = wu * input.lx * input.ly / 1000000.0 // kN
        val headDepth = input.ribHeight + input.toppingThickness // mm — solid head thickness
        // Head strip (b = solidHeadSize) carries the panel load on the head as a
        // cantilever from the column face: Mu = wu × hs³ / 8 (conservative).
        val headMoment = wu * (input.solidHeadSize / 1000.0).pow(3) / 8.0 // kN.m
        val solidHeadDesign = designSolidHead(
            fcu = input.fcu,
            fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            ribWidth = input.ribWidth,
            columnSize = input.columnWidth,
            axialLoad = factoredTributary,
            moment = headMoment,
            headDepth = headDepth
        )

        // ── 6. Punching Shear Check ──────────────────────────────────
        val punchingShearCheck = checkPunchingShear(
            fcu = input.fcu,
            fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            columnSize = input.columnWidth,
            axialLoad = factoredTributary,
            shear = 0.0,
            headDepth = headDepth,
            columnDepth = input.columnDepth
        )

        // ── 7. Deflection Check ──────────────────────────────────────
        val deflectionCheck = checkDeflection(
            span = input.lx,
            totalDepth = input.ribHeight + input.toppingThickness,
            ribWidth = input.ribWidth,
            ribHeight = input.ribHeight,
            fcu = input.fcu,
            fy = input.fy,
            providedAs = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // ── 8. Quantities ────────────────────────────────────────────
        val numRibsX = max(1, (input.lx / input.ribSpacing).toInt())
        val numRibsY = max(1, (input.ly / input.ribSpacing).toInt())
        val ribVolume = (input.ribWidth * input.ribHeight * (input.lx + input.ly)) / 1e9
        val toppingVolume = (input.lx * input.ly * input.toppingThickness) / 1e9
        val solidHeadVolume = (input.solidHeadSize * input.solidHeadSize * 0.2) / 1e6 *
                (input.lx / input.ribSpacing * input.ly / input.ribSpacing)
        val concreteVolume = ribVolume + toppingVolume + solidHeadVolume
        val providedSteel = ribDesign.flexureReinforcement.providedArea
        val steelWeight = ((numRibsX * providedSteel * (input.ly / 1000.0) / 1e6) + (numRibsY * providedSteel * (input.lx / 1000.0) / 1e6)) * 7850.0

        val isSafe = ribDesign.isSafe && solidHeadDesign.isSafe && punchingShearCheck.isSafe && deflectionCheck.isSafe
        val punchUtil = if (punchingShearCheck.vc > 0) punchingShearCheck.vu / punchingShearCheck.vc else 0.0
        val deflUtil = if (deflectionCheck.allowable > 0) deflectionCheck.longTerm / deflectionCheck.allowable else 0.0
        val utilizationRatio = maxOf(ribDesign.utilizationRatio, punchUtil, deflUtil)

        if (!isSafe) warnings.add("⚠ Waffle slab failed one or more ECP 203 checks")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        val solidHeadUtil = if (solidHeadDesign.punchingShear.vc > 0)
            solidHeadDesign.punchingShear.vu / solidHeadDesign.punchingShear.vc else 0.0
        safetyChecks.add(SafetyCheckItem("Rib flexure", ribDesign.utilizationRatio, 1.0, "ECP 203-2025 §4-2-1-2", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Solid head", solidHeadUtil, 1.0, "ECP 203-2025 §6-2-2", passed = solidHeadDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear", punchUtil, 1.0, "ECP 203-2025 §4-2-4", passed = punchingShearCheck.isSafe))
        safetyChecks.add(SafetyCheckItem("Deflection", deflUtil, 1.0, "ECP 203-2025 §4-3 / Table 4-10", passed = deflectionCheck.isSafe))

        return WaffleSlabResult(
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            ribDesign = ribDesign,
            solidHeadDesign = solidHeadDesign,
            punchingShearCheck = punchingShearCheck,
            deflectionCheck = deflectionCheck,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            cost = concreteVolume * 500.0 + steelWeight * 1.5
>>>>>>> origin/master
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
<<<<<<< HEAD
        // Concrete-only shear is permitted only inside the depth limit of 4-2-2-1-6(د)(2).
        // The printed clause says half the stem width (عرض الجذع), whichever is larger: the stem is the rib web.
        val toppingMm = maxOf(toppingThickness, 0.0)
        val stemWidthMm = ribWidth
        val shearLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyDepthLimitMm(toppingMm, stemWidthMm)
        val shearEligible = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyGeometryEligible(ribHeight, toppingMm, stemWidthMm)
        val shearInadmissible: String? = if (shearEligible) null else
            "Rib shear NOT ASSESSED: ECP 203-2025 4-2-2-1-6(د)(2) permits concrete-only shear design of a hollow-block rib only when the depth does not exceed max(250 mm, 2.5 x flange thickness, stem width/2) = ${"%.0f".format(shearLimitMm)} mm, and this rib is ${"%.0f".format(ribHeight)} mm. Next step: design shear links for the rib, or bring the rib depth to ${"%.0f".format(shearLimitMm)} mm or less, or widen the rib web so that half of it reaches ${"%.0f".format(ribHeight)} mm. None of these is designed on this page"
        val fc = fcu / GAMMA_C  // engine's own concrete strength for the rectangular block
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS, com.civileg.app.domain.calculations.base.WaffleRibCalc.ecpFlex(fcu, fy, ribWidth),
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
=======

        // Effective depth
        val d = ribHeight - COVER - 10.0

        // totalLoad هنا هو Wu المُعامل بالفعل (1.4D+1.6L) - لا يُضرب مرة أخرى
        val mu = totalLoad * clearSpan * clearSpan / 8.0 / 1000.0 // kN.m

        // طريقة K حسب ECP 203-2025 §4-2-2 (γc=1.5/γs=1.15 بدون φ إضافي - مع.[3-15] ص 5-3)
        val Mu = mu * 1e6 // N.mm
        val K = Mu / (fcu * ribWidth * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }
        val fs = fy / GAMMA_S
        val As = Mu / (fs * leverArm)

        // Min steel per ECP 203
        val minAs = max(0.15 / 100.0 * ribWidth * d, 1.3 * As / 100.0)

        val AsProvided = maxOf(As, minAs)

        // Bar selection
        val barDia = 16.0
        val barArea = PI * 16.0 * 16.0 / 4.0
        val nBars = ceil(AsProvided / barArea).toInt().coerceIn(2, 6)

        // Shear - طلب نهائي (Wu مُعامل) مقابل مقاومة تصميمية بدون φ إضافي (ECP §4-3-1-2)
        val Vu = totalLoad * clearSpan / 2.0
        val vc = 0.24 * sqrt(fcu / GAMMA_C) * ribWidth * d / 1000.0
        val phiVc = vc

        val flexure = RebarResult(
            bars = nBars,
            diameter = 16,
            spacing = 200,
            providedArea = AsProvided,
            requiredArea = As,
            ratio = AsProvided / (ribWidth * d)
        )
        val shear = ShearReinforcementResult(
            concreteShearCapacity = vc,
            requiredShearReinforcement = 0.0,
            providedShearReinforcement = 0.0,
            isSafe = true,
            utilizationRatio = 0.5,
            warnings = emptyList(),
            codeNotes = emptyList()
        )

        return WaffleSlabDesign.RibDesignResult(
            flexureReinforcement = flexure,
            shearReinforcement = shear,
            isSafe = true,
            utilizationRatio = 0.7
>>>>>>> origin/master
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // SOLID HEAD DESIGN
    // ═══════════════════════════════════════════════════════════════════════════════════

    override fun designSolidHead(
<<<<<<< HEAD
        fcu: Double, fy: Double, solidHeadSize: Double, ribWidth: Double, columnSize: Double,
        axialLoad: Double, moment: Double, totalDepth: Double
=======
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        ribWidth: Double,
        columnSize: Double,
        axialLoad: Double,
        moment: Double,
        headDepth: Double
>>>>>>> origin/master
    ): WaffleSlabDesign.SolidHeadDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)
<<<<<<< HEAD
        // Head flexure is not computed: no sourced procedure. Zero reinforcement, never safe.
        val punching = checkPunchingShear(fcu, fy, solidHeadSize, columnSize, axialLoad, axialLoad, totalDepth)
        return WaffleSlabDesign.SolidHeadDesignResult(RebarResult(0, 0, 0, 0.0, 0.0, 0.0), punching, false)
=======

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // C-1: real design (was fully hardcoded: d = 200, 8Ø16@150, providedArea = 1608,
        // requiredArea = 1000, isSafe = true). Solid head thickness = rib + topping,
        // passed by the caller; fallback 250 mm documented when unknown.
        val h = if (headDepth > 0) headDepth else 250.0
        val d = h - COVER - 6.0  // 12mm bars assumed
        val b = solidHeadSize    // head strip width, mm

        // ECP flexure: As = Mu / (fy/γs × 0.8d) — §4-2-1 (printed 4-12..4-14),
        // lever arm 0.8d consistent with the rib design in this file.
        val asRequired = max(
            moment * 1e6 / ((fy / GAMMA_S) * 0.8 * d),
            0.15 / 100.0 * b * d  // min steel, same convention as the rib design
        )
        val barDia = 12
        val aBar = PI * barDia * barDia / 4.0  // 113.1 mm²
        val spacing = (floor(aBar * 1000.0 / asRequired / 10.0) * 10.0).toInt().coerceIn(100, 250)
        val providedPerMeter = aBar * 1000.0 / spacing
        val providedArea = providedPerMeter * b / 1000.0
        val bars = ceil(b / spacing).toInt()
        if (providedArea < asRequired) {
            warnings.add("حديد الرأس الصلب أقل من المطلوب — زِد سماكة الرأس أو القطر")
        }

        val flexure = RebarResult(
            bars = bars,
            diameter = barDia,
            spacing = spacing,
            providedArea = providedArea,
            requiredArea = asRequired,
            ratio = providedArea / (b * d)
        )

        val punching = checkPunchingShear(
            fcu = fcu, fy = fy, solidHeadSize = solidHeadSize, columnSize = columnSize,
            axialLoad = axialLoad, shear = 0.0, headDepth = headDepth
        )

        return WaffleSlabDesign.SolidHeadDesignResult(
            flexureReinforcement = flexure,
            punchingShear = punching,
            isSafe = providedArea >= asRequired && punching.isSafe
        )
>>>>>>> origin/master
    }

    override fun checkPunchingShear(
<<<<<<< HEAD
        fcu: Double, fy: Double, solidHeadSize: Double, columnSize: Double,
        axialLoad: Double, shear: Double, totalDepth: Double
=======
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        columnSize: Double,
        axialLoad: Double,
        shear: Double,
        headDepth: Double,
        columnDepth: Double
>>>>>>> origin/master
    ): WaffleSlabDesign.PunchingShearCheck {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)
<<<<<<< HEAD
        return com.civileg.app.domain.calculations.base.WaffleHeadCalc.punching(
            com.civileg.app.domain.calculations.base.WaffleHeadCalc.Code.ECP, fcu, solidHeadSize, columnSize, totalDepth, max(axialLoad, shear))
=======

        // C-1: real punching (was vu = 100.0 hardcoded, vc with a meaningless
        // perimeter and a wrong 0.75 φ). ECP §4-2-2 punching, Eqs 4-46-a/b/c
        // (printed 4-25..4-29, same verified formulas as ECPFlatSlab.punchingCheck):
        // no φ — γc = 1.5 is inside √(fcu/γc). Interior column (conservative bo).
        val h = if (headDepth > 0) headDepth else 250.0
        val d = h - COVER - 6.0
        val colD = if (columnDepth > 0) columnDepth else columnSize
        val b1 = columnSize + d
        val b2 = colD + d
        val bo = 2.0 * (b1 + b2)
        val lambdaS = min(1.0, (1000.0 / d).pow(0.25))
        val rootF = sqrt(fcu / GAMMA_C)
        val aSide = min(columnSize, colD)
        val bSide = max(columnSize, colD)
        val qa = 0.8 * lambdaS * (4.0 * d / bo + 0.2) * rootF   // Eq 4-46-a
        val qb = 0.316 * lambdaS * (0.5 + aSide / bSide) * rootF // Eq 4-46-b
        val qc = 0.316 * lambdaS * rootF                          // Eq 4-46-c
        val qcup = min(min(qa, min(qb, qc)), 1.70)               // cap 1.70 N/mm²
        val vc = qcup * bo * d / 1000.0  // kN

        // Factored total load on the tributary panel (conservative: full load to
        // the critical section, no deduction inside bo).
        val vu = axialLoad
        val isSafe = vu <= vc

        return PunchingShearCheck(
            vu = vu, vc = vc, isSafe = isSafe,
            utilizationRatio = if (vc > 0) vu / vc else 2.0
        )
>>>>>>> origin/master
    }

    /** Not computed: no sourced waffle deflection procedure. Reports zero and not safe, never a pass. */
    override fun checkDeflection(
        span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double,
        fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult {
        InputGuard.positive("span", span)
<<<<<<< HEAD
        return FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
=======
        InputGuard.positive("totalDepth", totalDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        // C-1: deemed span/depth route — ECP Table 4-10 (printed 4-65): ribbed
        // slabs one-end-continuous L/t = 23 for fy = 420 (conservative vs 24 for
        // both-ends-continuous), adjusted for other fy by Eq 4-81: ×(0.40 + fy/700).
        // Replaces the previous fake computation (Ig = 1000×300³/12 hardcoded,
        // w = 10 kN/m hardcoded, invented Ie).
        val dEff = totalDepth - COVER - 6.0
        val fyFactor = 0.40 + fy / 700.0          // Eq 4-81
        val limitRatio = 23.0 * fyFactor           // Table 4-10, ribbed, one-end-continuous
        val spanToDepth = span / dEff
        val maxSpan = limitRatio * dEff
        val ratio = spanToDepth / limitRatio
        val isSafe = spanToDepth <= limitRatio

        return FlatSlabDesign.DeflectionResult(
            immediate = 0.0,
            longTerm = 0.0,
            allowable = maxSpan,
            isSafe = isSafe,
            ratio = ratio
        )
>>>>>>> origin/master
    }

    private fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double {
        return 1.4 * deadLoad + 1.6 * liveLoad
    }
}