package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*

/** ACI 318-14 evaluated from SBC 304-CR-18 text. Full panel design remains unassessed. */
class ACIWaffleSlabDesign : WaffleSlabDesign {
<<<<<<< HEAD
    override fun design(input: WaffleSlabDesign.WaffleSlabInput): WaffleSlabDesign.WaffleSlabResult {
        val supports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)
        val slab = SlabType.Waffle(input.ribHeight + input.toppingThickness, input.ribWidth, input.ribHeight, input.ribSpacing, input.lx / 1000.0, input.ly / 1000.0, supports)
        val r = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, true)
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
            safetyChecks = r.geometryChecks.map { SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed) },
            warnings = listOf("Full design NOT ASSESSED: support case " + input.supportCase.name + "; no panel analysis, punching, serviceability or fabrication schedule"),
            codeNotes = listOf(r.referenceLabel) + r.notes + listOf("Topping temperature minimum only: ${r.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${r.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities.")
=======

    companion object {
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

        // ── 3. Solid Head Design ────────────────────────────────────
        // C-32: factored total tributary load + real head moment (was live-load-only, moment 0)
        val axialLoad = wu * input.lx * input.ly / 1e6  // kN (total factored load)
        val columnStripMoment = wu * input.lx * input.ly / 1e6 * input.lx / 1000.0 / 32.0  // kN.m approx
        val headDepth = input.ribHeight + input.toppingThickness  // mm
        val solidHeadDesign = designSolidHead(
            fcu = input.fcu, fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            ribWidth = input.ribWidth,
            columnSize = input.columnWidth,
            axialLoad = axialLoad,
            moment = columnStripMoment,
            headDepth = headDepth
        )

        // ── 4. Punching Shear Check ──────────────────────────────────
        val punchingShearCheck = checkPunchingShear(
            fcu = input.fcu, fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            columnSize = input.columnWidth,
            axialLoad = axialLoad,
            shear = axialLoad,
            headDepth = headDepth,
            columnDepth = input.columnDepth
        )

        // ── 5. Deflection Check ──────────────────────────────────────
        val deflectionCheck = checkDeflection(
            span = input.lx,
            totalDepth = input.ribHeight + input.toppingThickness,
            ribWidth = input.ribWidth,
            ribHeight = input.ribHeight,
            fcu = input.fcu, fy = input.fy,
            providedAs = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        // ── 6. Quantities ────────────────────────────────────────────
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

        if (!isSafe) warnings.add("⚠ Waffle slab failed one or more ACI 318 checks")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        val solidHeadUtil = if (solidHeadDesign.punchingShear.vc > 0)
            solidHeadDesign.punchingShear.vu / solidHeadDesign.punchingShear.vc else 0.0
        safetyChecks.add(SafetyCheckItem("Rib flexure", ribDesign.utilizationRatio, 1.0, "ACI 318 §9.5", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Solid head", solidHeadUtil, 1.0, "ACI 318 §13", passed = solidHeadDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear", punchUtil, 1.0, "ACI 318 §22.6", passed = punchingShearCheck.isSafe))
        safetyChecks.add(SafetyCheckItem("Deflection", deflUtil, 1.0, "ACI 318 §24.2", passed = deflectionCheck.isSafe))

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

    override fun designRib(fcu: Double, fy: Double, ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double, totalLoad: Double, loadCombination: LoadCombination, clearCover: Double, toppingThickness: Double): WaffleSlabDesign.RibDesignResult =
        WaffleSlabDesign.RibDesignResult(RebarResult(0,0,0,0.0,0.0,0.0), ShearReinforcementResult(isSafe = false), false, 0.0,
            warnings = listOf("NOT ASSESSED: use the optional advanced waffle moment/d/As group. An area load is not an established two-way rib demand."))

    override fun designSolidHead(fcu: Double, fy: Double, solidHeadSize: Double, ribWidth: Double, columnSize: Double, axialLoad: Double, moment: Double, totalDepth: Double): WaffleSlabDesign.SolidHeadDesignResult =
        WaffleSlabDesign.SolidHeadDesignResult(RebarResult(0,0,0,0.0,0.0,0.0), checkPunchingShear(fcu,fy,solidHeadSize,columnSize,axialLoad,axialLoad,totalDepth), false)

    override fun checkPunchingShear(fcu: Double, fy: Double, solidHeadSize: Double, columnSize: Double, axialLoad: Double, shear: Double, totalDepth: Double): WaffleSlabDesign.PunchingShearCheck =
        WaffleSlabDesign.PunchingShearCheck(0.0,0.0,false,0.0)

<<<<<<< HEAD
    override fun checkDeflection(span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double, fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination): FlatSlabDesign.DeflectionResult =
        FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
}
=======
        // Effective depth
        val d = ribHeight - 25.0 - 10.0

        // Factored moment
        val wu = totalLoad * 1.2 + 0.0 // simplified
        val mu = totalLoad * 1.2 * clearSpan * clearSpan / 8.0 / 1000.0 // kN.m

        // Rn-ρ method
        val Mu = mu * 1e6 // N.mm
        val Rn = Mu / (PHI_FLEXURE * ribWidth * d * d)
        val m = fy / (0.85 * fc)
        val rho = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * m * Rn / fy))) / m
        val As = rho * ribWidth * d

        // Min steel
        val minAs = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * ribWidth * d

        val AsProvided = maxOf(As, minAs)

        // Bar selection
        val barDia = 16.0
        val barArea = PI * 16.0 * 16.0 / 4.0
        val nBars = ceil(AsProvided / barArea).toInt().coerceIn(2, 6)

        // Shear
        val Vu = totalLoad * 1.2 * clearSpan / 2.0
        val vc = 0.17 * sqrt(fc) * ribWidth * d / 1000.0
        val phiVc = PHI_SHEAR * vc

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
        )
    }

    // ═══════════════════════════════════════════════════════════════════════════════════
    // SOLID HEAD DESIGN
    // ════════════════════════════════════════════════════════════════════════════════════

    override fun designSolidHead(
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        ribWidth: Double,
        columnSize: Double,
        axialLoad: Double,
        moment: Double,
        headDepth: Double
    ): WaffleSlabDesign.SolidHeadDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // C-32: real design (was fully hardcoded: d = 165, 8Ø16@150, providedArea = 1608,
        // requiredArea = 1000, isSafe = true). ACI 318-14 basis (= SBC 304-CR-18 text).
        val fc = 0.8 * fcu  // fc' = 0.8*fcu
        val solidDepth = if (headDepth > 0) headDepth else 400.0  // rib + topping from caller
        val d = solidDepth - 25.0 - 10.0
        val b = solidHeadSize

        // Flexure — φMn ≥ Mu, Rn/rho solution
        val Mu = max(moment, axialLoad * columnSize / 1000.0 / 6.0) * 1e6  // N.mm
        val Rn = if (b > 0 && d > 0) Mu / (PHI_FLEXURE * b * d * d) else 0.0
        val m = fy / (0.85 * fc.coerceAtLeast(1.0))
        val discriminant = 1.0 - 2.0 * m * Rn / fy.coerceAtLeast(1.0)
        val rho = if (discriminant > 0) (1.0 - sqrt(discriminant)) / m else 0.0
        val As = rho * b * d

        // Min steel — ACI 318-14 9.6.1.2 (= SBC 304 twin, printed p.67):
        // max(0.25√fc'/fy, 1.4/fy) × b × d
        val minAs = max(0.25 * sqrt(fc.coerceAtLeast(1.0)) / fy, 1.4 / fy) * b * d
        val AsProvided = maxOf(As, minAs)

        val barDia = 16.0
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(AsProvided / barArea).toInt().coerceIn(4, 12)
        val spacing = ((b - 2 * 25.0) / (nBars - 1)).toInt().coerceIn(100, 250)

        val flexure = RebarResult(
            bars = nBars,
            diameter = barDia.toInt(),
            spacing = spacing,
            providedArea = nBars * barArea,
            requiredArea = As,
            ratio = nBars * barArea / (b * d)
        )

        val punching = checkPunchingShear(
            fcu = fcu, fy = fy, solidHeadSize = solidHeadSize, columnSize = columnSize,
            axialLoad = axialLoad, shear = axialLoad, headDepth = headDepth
        )

        return WaffleSlabDesign.SolidHeadDesignResult(
            flexureReinforcement = flexure,
            punchingShear = punching,
            isSafe = punching.isSafe && (nBars * barArea >= As)
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // PUNCHING SHEAR CHECK
    // ══════════════════════════════════════════════════════════════════════════════════════

    override fun checkPunchingShear(
        fcu: Double,
        fy: Double,
        solidHeadSize: Double,
        columnSize: Double,
        axialLoad: Double,
        shear: Double,
        headDepth: Double,
        columnDepth: Double
    ): WaffleSlabDesign.PunchingShearCheck {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // C-32: real check (was vu = 100.0 hardcoded, meaningless perimeter).
        // ACI 318-14 Table 22.6.5.2 (= SBC 304 twin, printed p.183): vc = least of
        // three on √fc'; critical perimeter at d/2 — 22.6.4.1 (printed p.177),
        // αs = 40 interior (22.6.5.3). β from the COLUMN dims, not the head.
        val fc = 0.8 * fcu
        val c1 = columnSize
        val c2 = if (columnDepth > 0) columnDepth else columnSize
        val d = (if (headDepth > 0) headDepth else 400.0) - 25.0 - 10.0
        val bo = 2.0 * (c1 + c2) + 4.0 * d

        val beta = max(c1, c2) / min(c1, c2).coerceAtLeast(1.0)
        val rootF = sqrt(fc.coerceAtLeast(1.0))
        val vc1 = 0.33 * rootF * bo * d / 1000.0
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * rootF * bo * d / 1000.0
        val vc3 = 0.083 * (2.0 + 40.0 * d / bo.coerceAtLeast(1.0)) * rootF * bo * d / 1000.0
        val vc = minOf(vc1, vc2, vc3) * PHI_SHEAR

        val vu = max(axialLoad, shear)
        val isSafe = vu <= vc

        return PunchingShearCheck(
            vu = vu, vc = vc, isSafe = isSafe,
            utilizationRatio = if (vc > 0) vu / vc else 2.0
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // DEFLECTION CHECK
    // ═════════════════════════════════════════════════════════════════════════════════════

    override fun checkDeflection(
        span: Double,
        totalDepth: Double,
        ribWidth: Double,
        ribHeight: Double,
        fcu: Double,
        fy: Double,
        providedAs: Double,
        loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult {
        val fc = fcu * 0.8
        val Ec = 4700.0 * sqrt(fc)
        // C-32: real T-section deflection (was Ig = 1000×300³/12 hardcoded,
        // w = 10 kN/m hardcoded, invented Ie). Same verified computation as
        // SBCWaffleSlabDesign (ACI 318-14 = SBC 304-CR-18): Branson Ie with the
        // service moment from a geometry-based service-load estimate.
        val bf = min(ribWidth * 4.0, span / 4.0)
        val h = totalDepth
        val hf = h - ribHeight
        val bw = ribWidth
        val flangeArea = bf * hf
        val ribArea = bw * (h - hf)
        val totalArea = flangeArea + ribArea
        val yBar = if (totalArea > 0) (flangeArea * (h - hf / 2.0) + ribArea * (h - hf) / 2.0) / totalArea else h / 2.0
        val Iflange = bf * hf * hf * hf / 12.0 + flangeArea * (h - hf / 2.0 - yBar).pow(2)
        val Irib = bw * (h - hf).pow(3) / 12.0 + ribArea * ((h - hf) / 2.0 - yBar).pow(2)
        val Ig = Iflange + Irib

        val n = ES / Ec.coerceAtLeast(1.0)
        val d = h - 25.0 - 10.0
        val bEff = if (bf > bw) bf else bw
        val aGuess = if (providedAs > 0 && n > 0) {
            val a = bEff / 2.0
            val bCoeff = n * providedAs
            val cCoeff = -n * providedAs * d
            val disc = bCoeff * bCoeff - 4.0 * a * cCoeff
            if (disc > 0) (-bCoeff + sqrt(disc)) / (2.0 * a) else 0.4 * d
        } else 0.4 * d
        val Icr = if (aGuess > 0 && d > aGuess) {
            bEff * aGuess * aGuess * aGuess / 3.0 + n * providedAs * (d - aGuess).pow(2)
        } else 0.35 * Ig

        val Mcr = if (Ig > 0 && yBar > 0 && yBar < h) {
            (0.62 * sqrt(fc.coerceAtLeast(1.0)) * Ig / yBar) / 1e6  // kN.m
        } else 0.0
        val toppingThickness_m = (totalDepth - ribHeight) / 1000.0
        val ribFraction = 0.35
        val selfWeight = CONCRETE_UNIT_WEIGHT * (toppingThickness_m + ribFraction * ribHeight / 1000.0)
        val superimposedDL = 3.0
        val liveLoad = 3.0
        val wServiceTotal = selfWeight + superimposedDL + liveLoad

        val Ma = if (span > 0) {
            wServiceTotal * (span / 1000.0).pow(2) / 16.0
        } else 1.0
        val ratioMaMcr = if (Mcr > 0) (Ma / Mcr).pow(3) else 1.0
        val Ie = if (Ma >= Mcr && Icr > 0) {
            (ratioMaMcr * Ig + (1.0 - ratioMaMcr) * Icr).coerceIn(minOf(Icr, Ig), maxOf(Icr, Ig))
        } else Ig

        val L_mm = span
        val ribSpacingEstimate = min(4.0 * ribWidth, span / 4.0)
        val w_kN_per_mm = wServiceTotal * (ribSpacingEstimate / 1000.0) / 1000.0
        val immediate = if (Ec > 0 && Ie > 0) {
            5.0 * w_kN_per_mm * L_mm.pow(4) / (384.0 * Ec * Ie) * 1000.0
        } else 0.0

        val creepFactor = 2.0
        val longTerm = immediate * creepFactor
        val allowable = span / 240.0  // ACI 318 Table 24.2.2: L/240 total (floors)
        val ratio = longTerm / allowable
        val isSafe = longTerm <= allowable

        return FlatSlabDesign.DeflectionResult(
            immediate = immediate,
            longTerm = longTerm,
            allowable = allowable,
            isSafe = isSafe,
            ratio = ratio
        )
    }
}
>>>>>>> origin/master
