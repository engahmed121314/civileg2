package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*

<<<<<<< HEAD
/** SBC 304-CR-18. Full panel design remains unassessed. */
class SBCWaffleSlabDesign : WaffleSlabDesign {
    override fun design(input: WaffleSlabDesign.WaffleSlabInput): WaffleSlabDesign.WaffleSlabResult {
        val supports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED)
        val slab = SlabType.Waffle(input.ribHeight + input.toppingThickness, input.ribWidth, input.ribHeight, input.ribSpacing, input.lx / 1000.0, input.ly / 1000.0, supports)
        val r = SBCWaffleReview.evaluate(slab, input.fcu, input.fy, false)
        return WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false, utilizationIsFailureMarker = true,
            safetyChecks = r.geometryChecks.map { SafetyCheckItem(it.name + " (" + it.source + ")", it.actual, it.limit, it.unit, it.passed) },
            warnings = listOf("Full design NOT ASSESSED: support case " + input.supportCase.name + "; no panel analysis, punching, serviceability or fabrication schedule"),
            codeNotes = listOf(r.referenceLabel) + r.notes + listOf("Topping temperature minimum only: ${r.toppingTemperatureMinimumMm2PerM} mm2/m; maximum spacing ${r.toppingTemperatureMaxSpacingMm} mm. No mesh selection or quantities.")
=======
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
 *  - Load factors: 1.4D + 1.7L (SBC 304 Table 5.3.1, printed p.32)
 */
class SBCWaffleSlabDesign : WaffleSlabDesign {

    companion object {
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
        codeNotes.add("phi per SBC 304 Table 21.2.1 (printed p.169): flexure $PHI_FLEXURE, shear $PHI_SHEAR")
        codeNotes.add("Load: Wu = 1.4D + 1.7L (SBC 304 Table 5.3.1, Eq 5.3.1b, printed p.32)")

        val fc = input.fcu

        // ── 1. Load combinations per SBC 304 §3-2 ───────────────
        val wu = 1.4 * input.deadLoad + 1.7 * input.liveLoad  // Table 5.3.1 (printed p.32)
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

        // ── 3. Column strip moment for solid head ─────────────────────
        val axialLoad = wu * input.lx * input.ly / 1e6  // kN (total factored load)
        val columnStripMoment = wu * input.lx * input.ly / 1e6 * input.lx / 1000.0 / 32.0  // kN.m approx
        val columnShear = axialLoad  // kN (punching shear demand ≈ Vu)
        val headDepth = input.ribHeight + input.toppingThickness  // mm (C-32 interface)

        // ── 4. Solid Head Design ────────────────────────────────────
        val solidHeadDesign = designSolidHead(
            fcu = input.fcu, fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            ribWidth = input.ribWidth,
            columnSize = input.columnWidth,
            axialLoad = axialLoad,
            moment = columnStripMoment,
            headDepth = headDepth
        )

        // ── 5. Punching Shear Check ──────────────────────────────────
        val punchingShearCheck = checkPunchingShear(
            fcu = input.fcu, fy = input.fy,
            solidHeadSize = input.solidHeadSize,
            columnSize = input.columnWidth,
            axialLoad = axialLoad,
            shear = columnShear,
            headDepth = headDepth,
            columnDepth = input.columnDepth
        )

        // ── 6. Deflection Check ──────────────────────────────────────
        val providedAs = ribDesign.flexureReinforcement.providedArea
        val deflectionCheck = checkDeflection(
            span = input.lx,
            totalDepth = input.ribHeight + input.toppingThickness,
            ribWidth = input.ribWidth,
            ribHeight = input.ribHeight,
            fcu = input.fcu, fy = input.fy,
            providedAs = providedAs,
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
        val steelWeight = ((numRibsX * providedSteel * (input.ly / 1000.0) / 1e6) + (numRibsY * providedSteel * (input.lx / 1000.0) / 1e6)) * STEEL_UNIT_WEIGHT

        // ── 7. Aggregate safety from all sub-checks ───────────────────
        val ribSafe = ribDesign.isSafe
        val solidHeadSafe = solidHeadDesign.isSafe
        val punchingSafe = punchingShearCheck.isSafe
        val deflectionSafe = deflectionCheck.isSafe
        val isSafe = ribSafe && solidHeadSafe && punchingSafe && deflectionSafe

        val ribUtil = ribDesign.utilizationRatio
        val punchUtil = punchingShearCheck.utilizationRatio
        val deflUtil = if (deflectionCheck.allowable > 0) deflectionCheck.longTerm / deflectionCheck.allowable else 0.0
        val utilizationRatio = maxOf(ribUtil, punchUtil, deflUtil)

        if (!isSafe) warnings.add("⚠ Waffle slab failed one or more SBC 304 checks")
        if (utilizationRatio > 1.0) warnings.add("⚠ Utilization ratio = ${String.format("%.2f", utilizationRatio)} > 1.0")

        safetyChecks.add(SafetyCheckItem("Rib flexure", ribDesign.utilizationRatio, 1.0, "SBC 304 §4-2", passed = ribDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Solid head", 0.0, 1.0, "SBC 304 §6-4", passed = solidHeadDesign.isSafe))
        safetyChecks.add(SafetyCheckItem("Punching shear", punchingShearCheck.utilizationRatio, 1.0, "SBC 304 §4-3", passed = punchingShearCheck.isSafe))
        safetyChecks.add(SafetyCheckItem("Deflection", deflUtil, 1.0, "SBC 304 §6-3", passed = deflectionCheck.isSafe))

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
            cost = concreteVolume * CONCRETE_COST_PER_M3 + steelWeight * STEEL_COST_PER_KG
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
        val fc = 0.8 * fcu  // SBC 304 = ACI 318-14: fc' = 0.8*fcu, no gamma_c
        val phi = PHI_FLEXURE

        // Effective depth
        val d = ribHeight - COVER - 10.0

        // totalLoad is ALREADY the factored area load wu (kN/m2) from design() - do not factor again.
        // Moment PER RIB = wu x tributary width (ribSpacing) x L^2 / 8, spans in mm -> m
        val spanM = clearSpan / 1000.0
        val tribM = ribSpacing / 1000.0
        val wu = totalLoad
        val mu = wu * tribM * spanM * spanM / 8.0 // kN.m per rib

        // Rn-ρ method
        val Mu = mu * 1e6 // N.mm
        val Rn = Mu / (PHI_FLEXURE * ribWidth * d * d)
        val m = fy / (0.85 * fc)
        val rho = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * m * Rn / fy))) / m
        val As = rho * ribWidth * d

        // Min steel — SBC 304 §9.6.1.2 (printed p.67): greater of 0.25*sqrt(fc')/fy and 1.4/fy, x bw*d
        val minAs = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * ribWidth * d

        val AsProvided = maxOf(As, minAs)

        // Bar selection
        val barDia = 16.0
        val barArea = PI * 16.0 * 16.0 / 4.0
        val nBars = ceil(AsProvided / barArea).toInt().coerceIn(2, 6)

        // Shear per rib: Vu = wu x trib x L/2 (kN)
        val Vu = wu * tribM * spanM / 2.0
        // Vc = 1.1 x 0.17*sqrt(fc')*bw*d — SBC 304 §22.5.6.1 (printed p.174) with the two-way
        // joist allowance of §8.8.1.5 (printed p.56); phi 0.75 (Table 21.2.1, printed p.169)
        val vc = 1.1 * 0.17 * sqrt(fc) * ribWidth * d / 1000.0
        val phiVc = PHI_SHEAR * vc

        // Shear check — SBC 304 §22.5
        val shearDemand = Vu  // kN
        val shearIsSafe = shearDemand <= phiVc
        val shearUtilRatio = if (phiVc > 0) shearDemand / phiVc else 2.0

        // Shear reinforcement if needed
        // Av/s = (Vu - phi*Vc) / (fyt * d) — SBC 304 §22.5.10.5.3 Vs = Av*fyt*d/s (printed p.180)
        val requiredAvS = if (!shearIsSafe && phiVc > 0) {
            (shearDemand - phiVc) * 1000.0 / (fy * d)  // mm²/mm
        } else 0.0
        val providedAvS = if (requiredAvS > 0) {
            // Use 2-leg stirrups Ø8 @ spacing
            val stirrupDia = 8.0
            val stirrupArea = 2.0 * PI * stirrupDia * stirrupDia / 4.0
            val maxSpacing = minOf(0.75 * d, 300.0)
            val spacing = if (requiredAvS > 0) min(maxSpacing, stirrupArea / requiredAvS) else maxSpacing
            stirrupArea / spacing
        } else 0.0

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
            requiredShearReinforcement = requiredAvS,
            providedShearReinforcement = providedAvS,
            isSafe = shearIsSafe,
            utilizationRatio = shearUtilRatio,
            warnings = if (!shearIsSafe) listOf("Shear demand exceeds φVc") else emptyList(),
            codeNotes = listOf("SBC 304 §4-3: φVc = ${String.format("%.1f", phiVc)} kN, Vu = ${String.format("%.1f", shearDemand)} kN")
        )

        val ribIsSafe = shearIsSafe && (AsProvided >= As)
        val ribUtilRatio = maxOf(
            if (As > 0) AsProvided / As else 0.0,
            shearUtilRatio
        )

        return WaffleSlabDesign.RibDesignResult(
            flexureReinforcement = flexure,
            shearReinforcement = shear,
            isSafe = ribIsSafe,
            utilizationRatio = ribUtilRatio
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // SOLID HEAD DESIGN
    // ═══════════════════════════════════════════════════════════════════════════════════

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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val fc = 0.8 * fcu  // SBC 304 = ACI 318-14: fc' = 0.8*fcu, no gamma_c
        // C-32: real head thickness from the caller (rib + topping); fallback 400
        // only when the caller passes nothing (documented).
        val solidDepth = if (headDepth > 0) headDepth else 400.0
        val d = solidDepth - COVER - 10.0  // effective depth
        val b = solidHeadSize  // width of solid head section

        // ── Flexural design of solid head — SBC 304 §4-2 ──
        val Mu = max(moment, axialLoad * columnSize / 1000.0 / 6.0) * 1e6  // N.mm (use moment or eccentricity)
        val Rn = if (b > 0 && d > 0) Mu / (PHI_FLEXURE * b * d * d) else 0.0
        val m = fy / (0.85 * fc.coerceAtLeast(1.0))
        val discriminant = 1.0 - 2.0 * m * Rn / fy.coerceAtLeast(1.0)
        val rho = if (discriminant > 0) (1.0 - sqrt(discriminant)) / m else 0.0
        val As = rho * b * d

        // Min steel — SBC 304 §9.6.1.2 (printed p.67): greater of 0.25*sqrt(fc')/fy and 1.4/fy, x b*d
        val minAs = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d
        val AsProvided = maxOf(As, minAs)

        // Bar selection — Saudi market sizes
        val barDia = 16.0
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(AsProvided / barArea).toInt().coerceIn(4, 12)
        val spacing = ((b - 2 * COVER) / (nBars - 1)).toInt().coerceIn(100, 250)

        val flexure = RebarResult(
            bars = nBars,
            diameter = barDia.toInt(),
            spacing = spacing,
            providedArea = nBars * barArea,
            requiredArea = As,
            ratio = nBars * barArea / (b * d)
        )

        // ── Punching shear at solid head — SBC 304 §4-3 ──
        // Critical perimeter at d/2 from the column face — SBC 304 §22.6.4.1 (printed p.177)
        val bo = 2.0 * (columnSize + columnSize) + 4.0 * d  // square column c1=c2=columnSize
        val beta = 1.0  // square column
        // Table 22.6.5.2 (printed p.183): vc = least of three on sqrt(fc'); alphaS=40 interior (22.6.5.3, printed p.177)
        val vc1 = 0.33 * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0  // kN
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0  // kN
        val vc3 = 0.083 * (2.0 + 40.0 * d / bo.coerceAtLeast(1.0)) * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0  // kN
        val vc = minOf(vc1, vc2, vc3) * PHI_SHEAR
        val vu = axialLoad  // punching shear demand ≈ Vu from column reaction
        val punchingIsSafe = vu <= vc
        val punchingUtil = if (vc > 0) vu / vc else 2.0

        val punching = PunchingShearCheck(
            vu = vu, vc = vc,
            isSafe = punchingIsSafe,
            utilizationRatio = punchingUtil
        )

        val headIsSafe = punchingIsSafe && (nBars * barArea >= As)

        return WaffleSlabDesign.SolidHeadDesignResult(
            flexureReinforcement = flexure,
            punchingShear = punching,
            isSafe = headIsSafe
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // PUNCHING SHEAR CHECK
    // ════════════════════════════════════════════════════════════════════════════════════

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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("solidHeadSize", solidHeadSize)
        InputGuard.positive("columnSize", columnSize)
        InputGuard.nonNegative("axialLoad", axialLoad)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val fc = 0.8 * fcu  // fc' = 0.8*fcu
        // Critical section perimeter at d/2 from column face — SBC 304 §22.6.4.1 (printed p.177)
        val c1 = columnSize
        val c2 = if (columnDepth > 0) columnDepth else columnSize
        // C-32: real head thickness (rib + topping) from the caller; fallback 400.
        val d = (if (headDepth > 0) headDepth else 400.0) - COVER - 10.0
        val bo = 2.0 * (c1 + c2) + 4.0 * d  // perimeter of critical section at d/2

        val beta = max(c1, c2) / min(c1, c2).coerceAtLeast(1.0)
        // Table 22.6.5.2 (printed p.183): vc = least of three on sqrt(fc')
        val vc1 = 0.33 * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0
        val vc3 = 0.083 * (2.0 + 40.0 * d / bo.coerceAtLeast(1.0)) * sqrt(fc.coerceAtLeast(1.0)) * bo * d / 1000.0
        val vc = minOf(vc1, vc2, vc3) * PHI_SHEAR

        // Punching shear demand: Vu = axialLoad from column reaction
        val vu = max(axialLoad, shear)  // use the larger of direct axial or shear demand
        val isSafe = vu <= vc

        return PunchingShearCheck(
            vu = vu, vc = vc, isSafe = isSafe,
            utilizationRatio = if (vc > 0) vu / vc else 2.0
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════
    // DEFLECTION CHECK
    // ════════════════════════════════════════════════════════════════════════════════════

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
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("span", span)
        InputGuard.positive("totalDepth", totalDepth)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribHeight", ribHeight)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("providedAs", providedAs)
        InputGuard.notNull("loadCombination", loadCombination)

        val fc = 0.8 * fcu  // fc' = 0.8*fcu
        val Ec = 4700.0 * sqrt(fc.coerceAtLeast(1.0))  // SBC 304 §19.2.2.1.b (printed p.151): Ec = 4700*sqrt(fc')

        // Gross moment of inertia of T-section (rib + topping flange)
        val bf = min(ribWidth * 4.0, span / 4.0)  // effective flange width — SBC 304 §6-2 (≈4×ribWidth typical spacing)
        val h = totalDepth  // total depth (rib + topping)
        val hf = h - ribHeight  // topping thickness
        val bw = ribWidth  // rib width
        // T-section Ig by composite area
        val flangeArea = bf * hf
        val ribArea = bw * (h - hf)
        val totalArea = flangeArea + ribArea
        val yBar = if (totalArea > 0) (flangeArea * (h - hf / 2.0) + ribArea * (h - hf) / 2.0) / totalArea else h / 2.0
        val Iflange = bf * hf * hf * hf / 12.0 + flangeArea * (h - hf / 2.0 - yBar).pow(2)
        val Irib = bw * (h - hf).pow(3) / 12.0 + ribArea * ((h - hf) / 2.0 - yBar).pow(2)
        val Ig = Iflange + Irib

        // Cracked moment of inertia
        val n = ES / Ec.coerceAtLeast(1.0)
        val d = h - COVER - 10.0  // effective depth
        // Cracked neutral axis depth (compression only in flange assumed for T-section)
        val bEff = if (bf > bw) bf else bw
        val aGuess = if (providedAs > 0 && n > 0) {
            // Solve quadratic: bEff*x²/2 = n*As*(d-x)
            val a = bEff / 2.0
            val bCoeff = n * providedAs
            val cCoeff = -n * providedAs * d
            val disc = bCoeff * bCoeff - 4.0 * a * cCoeff
            if (disc > 0) (-bCoeff + sqrt(disc)) / (2.0 * a) else 0.4 * d
        } else 0.4 * d
        val Icr = if (aGuess > 0 && d > aGuess) {
            bEff * aGuess * aGuess * aGuess / 3.0 + n * providedAs * (d - aGuess).pow(2)
        } else 0.35 * Ig  // fallback if calculation is invalid

        // Effective moment of inertia — Branson's equation (SBC 304 §6-3)
        val Mcr = if (Ig > 0 && yBar > 0 && yBar < h) {
            (0.62 * sqrt(fc.coerceAtLeast(1.0)) * Ig / yBar) / 1e6  // kN.m
        } else 0.0
        // ── Service load estimation from geometry (SBC 304 §6-3) ──
        // Self-weight: concrete × [topping + rib fraction]
        //   topping = (totalDepth - ribHeight) in meters
        //   rib contribution ≈ 35% of ribHeight (typical waffle rib/solid ratio)
        val toppingThickness_m = (totalDepth - ribHeight) / 1000.0
        val ribFraction = 0.35  // typical rib-to-solid area ratio for waffle slabs
        val selfWeight = CONCRETE_UNIT_WEIGHT * (toppingThickness_m + ribFraction * ribHeight / 1000.0)  // kN/m²
        val superimposedDL = 3.0   // kN/m² — typical SBC: finishes + partitions
        val liveLoad = 3.0         // kN/m² — typical SBC office/residential
        val wServiceTotal = selfWeight + superimposedDL + liveLoad  // kN/m² total service load

        val Ma = if (span > 0) {
            // Service moment: w×L²/16 (approximate for interior span)
            wServiceTotal * (span / 1000.0).pow(2) / 16.0  // kN.m
        } else 1.0
        val ratioMaMcr = if (Mcr > 0) (Ma / Mcr).pow(3) else 1.0
        val Ie = if (Ma >= Mcr && Icr > 0) {
            (ratioMaMcr * Ig + (1.0 - ratioMaMcr) * Icr).coerceIn(minOf(Icr, Ig), maxOf(Icr, Ig))
        } else Ig

        // Immediate deflection — 5wL⁴/(384EI) — SBC 304 §6-3
        // w = total service load (kN/m²) × rib spacing (≈4×ribWidth typical)
        val L_mm = span
        val ribSpacingEstimate = min(4.0 * ribWidth, span / 4.0)  // mm — effective spacing
        val w_kN_per_mm = wServiceTotal * (ribSpacingEstimate / 1000.0) / 1000.0  // kN/mm (load per rib)
        val immediate = if (Ec > 0 && Ie > 0) {
            5.0 * w_kN_per_mm * L_mm.pow(4) / (384.0 * Ec * Ie) * 1000.0  // mm
        } else 0.0

        // Long-term deflection with creep — SBC 304 §6-3
        val creepFactor = 2.0  // conservative for 5-year+ sustained load
        val longTerm = immediate * creepFactor
        val allowable = span / 250.0  // SBC 304 §6-3: L/250 for total deflection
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
