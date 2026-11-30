package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ShearWallDesign
import kotlin.math.*

/**
 * ECP 203 / ECP 201-2020 Shear Wall Design Implementation
 *
 * References:
 *  - ECP 203 §6-7: Structural walls (general provisions)
 *  - ECP 203 §4-2: Flexural design (K-method / strain compatibility)
 *  - ECP 203 §4-3: Shear design
 *  - ECP 201 (Seismic): Special and ordinary wall requirements
 *  - ECP 203 §4-2-6: Ties and confinement
 *
 * Material safety factors: γc = 1.5, γs = 1.15
 *
 * Key design rules:
 *  - Wall as column: flexural design using K-method or strain compatibility
 *  - Axial + bending interaction
 *  - Concrete shear: Vc = 0.4×√fcu × b × L  (simplified for walls)
 *    or Vc = 0.24×√(fcu + 0.1×Nu/(b×d)) × b × d / γc
 *  - Steel shear: Vs = Asv×(fyv/γs)×d / s
 *  - Boundary element: when c/d > 0.3 or compression strain > 0.003 at boundary
 *  - Minimum ρv = 0.0025, ρh = 0.0025
 *  - Max spacing vertical: min(L/3, 3t, 450mm)
 *  - Max spacing horizontal: min(L/5, 3t, 450mm)
 *  - Coupling beam: diagonal reinforcement when V/(√fcu × bw × d) > 0.15
 *  - Slenderness: H/t ratio check (H = total height, t = thickness)
 */
class ECPShearWall : ShearWallDesign {

    companion object {
        // Material safety factors — ECP 203 §2-3-1
        private const val GAMMA_C = 1.5        // concrete
        private const val GAMMA_S = 1.15       // steel

        // Stress block parameters
        private const val ALPHA = 0.85          // Whitney block factor
        private const val BETA_1_BASE = 0.85    // β1 for fcu ≤ 28 MPa
        private const val EPSILON_CU = 0.003    // extreme fiber strain at failure
        private const val ES = 200000.0         // steel modulus (MPa)

        // Reinforcement limits — ECP 203 §6-7
        private const val RHO_V_MIN = 0.0025   // min vertical reinforcement ratio
        private const val RHO_H_MIN = 0.0025   // min horizontal reinforcement ratio
        private const val RHO_V_MAX = 0.06     // max vertical reinforcement ratio

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        // Distributed bars >= 10 mm: ECP 203-2025 6-8-3-3-1 (b) and 6-8-3-3-2 (b), printed p.6-91
        private val SMALL_BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0)
    }

    // ══════════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT — designWall
    // ══════════════════════════════════════════════════════════════════

    override fun designWall(input: ShearWallInput): ShearWallResult {
        // ── InputGuard (ADR-010) — ECP 203/201 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("clearCover", input.clearCover)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.nonNegative("shearForce", input.shearForce)
        InputGuard.nonNegative("bendingMoment", input.bendingMoment)
        InputGuard.notNull("wallType", input.wallType)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<ShearWallSafetyCheck>()

        codeNotes.add(CodeReference.ECP.SW_SHEAR)
        codeNotes.add("ECP 203 §6-7 / ECP 201: Shear Wall Design")
        codeNotes.add("Wall Type: ${input.wallType.displayName}")
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S")

        // ── Effective section properties ───────────────────────────
        val Lw = input.wallLength
        val bw = input.wallThickness
        val Hw = input.wallHeight * input.numberOfStories  // total height (mm)
        val d = 0.8 * Lw  // effective depth (mm)
        val Ag = Lw * bw  // gross area (mm²)
        val cover = input.clearCover

        // Effective flange width for L/T walls
        val flangeW = if (input.flangeWidth > 0) {
            min(input.flangeWidth, 6.0 * bw + Lw / 2.0)  // ECP: min(6bw, Lw/2 from web face)
        } else 0.0
        val flangeT = if (input.flangeThickness > 0) input.flangeThickness else 0.0
        val effectiveBw = bw + if (flangeT > 0) flangeT else 0.0

        codeNotes.add(String.format("Lw = %.0f mm, bw = %.0f mm, Hw = %.0f mm (%d stories)",
            Lw, bw, Hw, input.numberOfStories))
        if (flangeW > 0) {
            codeNotes.add(String.format("Flange: %.0f × %.0f mm, effective bw = %.0f mm",
                flangeW, flangeT, effectiveBw))
        }

        // (Removed: "Lw < 5 bw" and "bw < 150 mm" warnings had no printed ECP 203-2025 source.)

        // ── 1. Compression zone depth (a) ──────────────────────────
        val c = calculateNeutralAxisDepth(
            Mu = input.bendingMoment, Pu = input.axialLoad,
            Lw = Lw, bw = bw, fcu = input.fcu, fy = input.fy
        )
        val beta1 = calculateBeta1(input.fcu)
        val a = beta1 * c  // Whitney stress block depth
        codeNotes.add(String.format("Neutral axis c = %.1f mm, block depth a = β1×c = %.1f mm", c, a))

        // ── 2. Flexural design ─────────────────────────────────────
        val (Mn, Pn) = calculateFlexuralStrength(input)
        val flexOk = input.bendingMoment <= Mn && input.axialLoad <= Pn
        val flexUtilRatio = max(
            if (Mn > 0) input.bendingMoment / Mn else 2.0,
            if (Pn > 0) input.axialLoad / Pn else 0.0
        )
        // Flexure/axial capacity is NOT assessed: the Mn/Pn model (circular bar selection, ACI beta1, 0.85/0.08Ag Pn,
        // d = 0.8 Lw) has no printed ECP source. Rows removed; strain-compatibility replacement pending.

        // ── 3. Vertical reinforcement selection ────────────────────
        val vertRebar = designVerticalReinforcement(input, a, d, c)
        codeNotes.add(String.format("Vertical: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            vertRebar.bars, vertRebar.diameter, vertRebar.spacing,
            vertRebar.providedArea, vertRebar.requiredArea))

        // ── 4. Shear design ────────────────────────────────────────
        val (Vc, Vs) = calculateShearStrength(input)
        val VnMax = maxWallShearKn(input)  // Eq 6-65 cap, ECP 203-2025 PDF p.285
        val Vn = min(Vc + Vs, VnMax)
        val shearOk = input.shearForce <= Vn
        val shearUtilRatio = if (Vn > 0) input.shearForce / Vn else 2.0
        // Shear is NOT assessed: Eq 6-65 (p.6-92) is a stress limit whose d, hw and mu_st inputs the app does not
        // define from a source (d = 0.8 Lw is unsourced), and the ordinary-wall Vc is unverified. Row removed.

        // Horizontal reinforcement
        val horzRebar = designHorizontalReinforcement(input, Vc, d)
        codeNotes.add(String.format("Horizontal: %dΦ%d @ %d mm c/c (As = %.0f mm², req = %.0f mm²)",
            horzRebar.bars, horzRebar.diameter, horzRebar.spacing,
            horzRebar.providedArea, horzRebar.requiredArea))

        // Minimum-steel ratios are met by construction (see minVerticalRatio / minHorizontalRatio).

        // ── 5. Boundary element design ────────────────────────────
        val (beType, beRebar) = designBoundaryElements(input)
        if (beType != BoundaryElementType.NONE) {
            codeNotes.add(String.format("Boundary element: %s", beType.displayName))
            beRebar?.let {
                codeNotes.add(String.format("  BE rebar: %dΦ%d @ %d mm", it.bars, it.diameter, it.spacing))
            }
        }

        // ── 6. Coupling beam design ────────────────────────────────
        val couplingResult = designCouplingBeam(input)
        if (couplingResult != null) {
            codeNotes.add(String.format(
                "Coupling beam: %dΦ%d diagonal, transverse Φ%d @ %d mm",
                couplingResult.diagonalBars, couplingResult.diagonalBarDiameter,
                couplingResult.transverseBarsDiameter, couplingResult.transverseBarsSpacing
            ))
        }

        // ── 7. Slenderness check ───────────────────────────────────
        val (slenderOk, slendernessRatio) = checkSlenderness(input)
        val unassessed = mutableListOf<String>()
        unassessed.add("Flexure and axial capacity: ECP strain-compatibility check not implemented")
        unassessed.add("Wall shear capacity (ECP Eq 6-65): required inputs/definitions not implemented")
        if (input.wallType == WallType.COUPLED) {
            unassessed.add("Coupling beam (ECP 6-8-3-7): beam shear input and sourced checks not implemented")
        }
        if (input.wallType != WallType.ORDINARY && input.endZoneLength <= 0.0) {
            unassessed.add("End-zone length: auto length c/2 depends on the unassessed flexural neutral axis")
        }
        if (input.wallType == WallType.ORDINARY) {
            // ECP 203-2025 6-5-1-1 / 6-5-3 (printed pp.6-58, 6-63): wall thickness >= 120 mm.
            safetyChecks.add(ShearWallSafetyCheck("Thickness bw >= 120 mm (6-5-1-1)", bw, 120.0, "mm", bw >= 120.0))
            unassessed.add("Wall slenderness He/t (Table 6-13): support conditions and effective length not implemented")
            if (input.fy != 240.0 && input.fy < 350.0) {
                unassessed.add("Vertical steel minimum: fy = %.0f MPa is not a grade in Table 6-14 (240 or >= 350); layout ratio is not code-verified".format(input.fy))
            }
            if (input.fyv != 240.0 && input.fyv < 350.0) {
                unassessed.add("Horizontal steel minimum: fyv = %.0f MPa is not a grade in 6-5-2-2-2 (240 or >= 350); layout ratio is not code-verified".format(input.fyv))
            }
            unassessed.add("Vertical steel: Table 6-14 stress-state row not assessed, the largest row (envelope) is drawn")
        }
        if (thicknessRuleApplies(input)) {
            val hu = input.clearHeight
            if (hu == null || hu <= 0.0) {
                unassessed.add("Wall thickness bw >= hu/10 (ECP 203-2025 6-8-3-2): clear storey height hu not entered")
            } else {
                safetyChecks.add(ShearWallSafetyCheck(
                    "Thickness (hu/bw <= 10)", slendernessRatio, 10.0, "ratio", slenderOk
                ))
                codeNotes.add(String.format(
                    "bw >= hu/10 (ECP 203-2025 6-8-3-2, printed p.6-90): hu = %.0f mm, hu/10 = %.0f mm, bw = %.0f mm",
                    hu, hu / 10.0, bw))
            }
        }

        // ── 8. Quantities per story ────────────────────────────────
        val concreteVolPerStory = Lw * bw * input.wallHeight / 1e9  // m³
        val vertBarsCount = vertRebar.bars.toDouble()
        val vertLength = vertBarsCount * input.wallHeight / 1000.0  // m
        val vertWeight = vertLength * PI * (vertRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0  // kg
        val horzBarsCount = 2.0 * ((input.wallHeight / horzRebar.spacing) + 1)
        val horzLength = horzBarsCount * Lw / 1000.0
        val horzWeight = horzLength * PI * (horzRebar.diameter / 2.0).pow(2) / 1e6 * 7850.0
        val totalWeight = vertWeight + horzWeight

        // ── 9. Overall safety ──────────────────────────────────────
        val beOk = beRebar?.let { it.providedArea >= it.requiredArea } ?: true
        if (beRebar != null) {
            safetyChecks.add(ShearWallSafetyCheck(
                "End-zone vertical steel (As,req <= As,prov)", beRebar.requiredArea, beRebar.providedArea, "mm2", beOk
            ))
        }
        // isSafe means every required check ran and passed; unassessed items keep it false (verdict INCOMPLETE).
        val overallSafe = unassessed.isEmpty() && slenderOk && beOk
        // Utilization only from assessed checks (thickness ratio/10, end-zone steel req/prov).
        // NaN when no ratio was assessed: never a fake zero.
        val assessedRatios = listOfNotNull(
            if (slendernessRatio > 0.0) slendernessRatio / 10.0 else null,
            beRebar?.let { if (it.providedArea > 0) it.requiredArea / it.providedArea else 2.0 })
        val maxUtil = assessedRatios.maxOrNull() ?: Double.NaN

        return ShearWallResult(
            isSafe = overallSafe,
            utilizationRatio = maxUtil,
            flexuralOk = flexOk,
            momentCapacity = Mn,
            axialCapacity = Pn,
            compressionDepth = a,
            verticalReinforcement = vertRebar,
            boundaryElementType = beType,
            boundaryElementReinforcement = beRebar,
            shearOk = shearOk,
            shearCapacity = Vn,
            concreteShearCapacity = Vc,
            steelShearCapacity = Vs,
            horizontalReinforcement = horzRebar,
            slendernessOk = slenderOk,
            slendernessRatio = slendernessRatio,
            couplingBeamResult = null,  // invented coupling-beam estimate removed (see unassessed)
            concreteVolumePerStory = concreteVolPerStory,
            steelWeightPerStory = totalWeight,
            warnings = warnings,
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            unassessed = unassessed,
            sourceVerified = true
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 2. FLEXURAL STRENGTH — Wall as column (K-method)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate flexural (Mn) and axial (Pn) capacity.
     * Uses simplified K-method per ECP 203 §4-2.
     *
     * Treats the wall section as a column with:
     *  - Distributed reinforcement (minimum ρ = 0.0025)
     *  - Concentrated reinforcement at tension/compression ends
     *
     * Iterative solution for neutral axis depth under combined loading.
     */
    override fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double> {
        // ── InputGuard (ADR-010) — ECP 203/201 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val fcu = input.fcu
        val fy = input.fy
        val cover = input.clearCover
        val Mu = input.bendingMoment       // kN.m
        val Pu = input.axialLoad           // kN
        val d = 0.8 * Lw                   // effective depth (mm)
        val MuNmm = Mu * 1e6               // N.mm
        val PuN = Pu * 1000.0              // N

        val fcDesign = 0.67 * fcu / GAMMA_C   // ECP concrete design stress
        val fsDesign = fy / GAMMA_S           // ECP steel design stress
        val Ag = Lw * bw

        // ── Iterative neutral axis solution ────────────────────────
        var a = 50.0  // initial guess for stress block depth
        for (iteration in 1..60) {
            val leverArm = d - a / 2.0
            if (leverArm <= 0) break

            // As from moment equilibrium:
            // Mu = As × fs × (d - a/2) + Pu × (d - Lw/2)
            val AsTension = max(0.0, (MuNmm - PuN * (d - Lw / 2.0)) / (fsDesign * leverArm))

            // Update a from equilibrium: C = T + Pu
            // fc × bw × a = As × fs + Pu
            a = if (bw > 0 && fcDesign > 0) {
                (AsTension * fsDesign + PuN) / (fcDesign * bw)
            } else a

            // Limit to tension-controlled section (c/d ≤ 0.3 for ECP special walls)
            val beta1 = calculateBeta1(fcu)
            a = (a / beta1).coerceAtMost(0.3 * d) * beta1
        }

        // ── Final As calculation ───────────────────────────────────
        val leverArm = d - a / 2.0
        val AsRequired = if (leverArm > 0) {
            max(0.0, (MuNmm - PuN * (d - Lw / 2.0)) / (fsDesign * leverArm))
        } else 0.0

        // ── Distributed vertical reinforcement (minimum) ───────────
        val distAsPerMeter = RHO_V_MIN * bw * 1000.0  // mm²/m

        // ── Concentrated end reinforcement ─────────────────────────
        // Select bars for tension side
        var tenDia = 16.0
        var tenCount = 4
        var tenSpacing = 200.0
        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val count = ceil(AsRequired / barArea).toInt().coerceAtLeast(4)
            val spacing = if (count > 1) (Lw - 2 * cover) / (count - 1) else Lw
            // Max spacing: min(L/3, 3t, 450mm) per ECP
            val maxSp = minOf(Lw / 3.0, 3 * bw, 450.0)
            if (spacing >= 100.0 && spacing <= maxSp) {
                tenDia = dia; tenCount = count; tenSpacing = spacing; break
            }
        }
        val AsProvided = tenCount * PI * tenDia * tenDia / 4

        // ── Compression side reinforcement ─────────────────────────
        var compDia = tenDia
        var compCount = max(2, tenCount / 3)
        val AsCompProvided = compCount * PI * compDia * compDia / 4

        // ── Moment capacity Mn ─────────────────────────────────────
        val Mn = (AsProvided * fsDesign * leverArm + PuN * (d - Lw / 2.0)) / 1e6  // kN.m

        // ── Axial capacity Pn ──────────────────────────────────────
        // ECP 203: Pn = α × [0.67×fcu/γc × (Ag - Ast_total) + fy/γs × Ast_total]
        val totalAs = AsProvided + AsCompProvided + distAsPerMeter * Lw / 1000.0
        val AstCapped = totalAs.coerceAtMost(Ag * 0.08)
        val Pn = 0.85 * (fcDesign * (Ag - AstCapped) + fsDesign * AstCapped) / 1000.0  // kN

        return Pair(Mn, Pn)
    }

    // ══════════════════════════════════════════════════════════════════
    // 3. SHEAR STRENGTH — ECP 203 §4-3
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate concrete and steel shear capacities per ECP 203.
     *
     * Concrete shear: Vc = 0.24 × √(fcu + 0.1×Nu/(b×d)) × b × d / γc
     *   Simplified: Vc ≈ 0.4 × √fcu × b × L (for preliminary)
     *
     * Steel shear: Vs = Asv × (fyv/γs) × d / s
     *
     * @return Pair<Vc_kN, Vs_kN>
     */
    override fun calculateShearStrength(input: ShearWallInput): Pair<Double, Double> {
        // ── InputGuard (ADR-010) — ECP 203/201 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fyv", input.fyv)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val fcu = input.fcu
        val fyv = input.fyv
        val Vu = input.shearForce       // kN
        val Nu = input.axialLoad         // kN (compression positive)
        val d = 0.8 * Lw
        val NuN = Nu * 1000.0           // N

        // ── Concrete shear capacity ────────────────────────────────
        // ECP 203 §4-3 for walls with axial load:
        // Vc = 0.24 × √(fcu + 0.1 × Nu/(b×d)) × b × d / γc
        // ECP 203-2025 (scan PDF p.285-286, printed 6-92/6-93) replaces the former 0.24 formula:
        //  SPECIAL/COUPLED (ductile shear walls): Vc = 0.9 αc √(fcu/γc) bw d, Eq 6-65 concrete term.
        //  ORDINARY: no dedicated wall shear clause was read; the ch.4 beam rule with stirrups is used
        //  (cracked qcu = 0.12 √(fcu/γc) x δc, Eq 4-30/4-31, PDF p.101). UNVERIFIED applicability.
        val vcStress = wallConcreteShearStress(input)
        val Vc = vcStress * bw * d / 1000.0  // kN

        // ── Steel shear required ───────────────────────────────────
        val VsRequired = max(0.0, Vu - Vc)
        val fyvDesign = fyv / GAMMA_S

        // ── Select horizontal reinforcement for Vs ─────────────────
        // Minimum: ρh = 0.0025 → Asv/s = 0.0025 × bw
        val minAsvPerS = RHO_H_MIN * bw  // mm²/mm
        val designAsvPerS = max(VsRequired * 1000.0 / (fyvDesign * d).coerceAtLeast(1.0), minAsvPerS)

        // Select bar diameter and spacing
        var selDia = 10.0
        var selSpacing = 200.0
        // Max spacing: min(L/5, 3t, 450mm) per ECP
        // ECP 203-2025 6-8-3-3-2 (PDF p.284, printed 6-91): distributed steel spacing <= 200 mm in shear walls.
        val maxSpacing = if (input.wallType == WallType.ORDINARY) minOf(Lw / 5.0, 3 * bw, 450.0)
                         else minOf(Lw / 5.0, 3 * bw, 200.0)

        for (dia in SMALL_BAR_DIAMETERS) {
            val asBar = PI * dia * dia / 4
            val spacing = asBar / designAsvPerS
            if (spacing >= 75.0 && spacing <= maxSpacing) {
                selDia = dia; selSpacing = spacing; break
            }
        }
        selSpacing = selSpacing.coerceAtMost(maxSpacing)

        // Eq 6-65 caps the total: qumax <= 0.55 √(fcu/γc) (PDF p.285, printed 6-92)
        // Provided Vs
        val asProvided = PI * selDia * selDia / 4 / selSpacing  // mm²/mm
        val Vs = asProvided * fyvDesign * d / 1000.0  // kN

        return Pair(Vc, Vs)
    }

    // ══════════════════════════════════════════════════════════════════
    // 4. BOUNDARY ELEMENT DESIGN — ECP 201 / ECP 203
    // ══════════════════════════════════════════════════════════════════

    /**
     * End-zone (concentrated) vertical steel and ties for ductile walls.
     * ECP 203-2025 6-8-3-3-3, printed pp.6-91/6-92; ordinary walls return NONE.
     */
    override fun designBoundaryElements(input: ShearWallInput): Pair<BoundaryElementType, RebarResult?> {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        // ECP 203-2025 6-8-3 (concentrated end steel, ties) applies to ductile walls only (6-8-3-1, p.6-90).
        // No printed ECP criterion for ordinary walls was found: nothing is designed or shown for them.
        if (input.wallType == WallType.ORDINARY) return Pair(BoundaryElementType.NONE, null)

        val Lw = input.wallLength
        val bw = input.wallThickness
        val c = calculateNeutralAxisDepth(
            Mu = input.bendingMoment, Pu = input.axialLoad,
            Lw = Lw, bw = bw, fcu = input.fcu, fy = input.fy
        )

        // End-zone length: Fig 6-42 (printed p.6-91) marks the end zone as c/2. User value wins.
        val beLength = (if (input.endZoneLength > 0) input.endZoneLength else c / 2.0)
            .coerceIn(bw, Lw / 3.0)

        // ECP 203-2025 6-8-3-3-3 (c), printed p.6-91: concentrated vertical steel at each wall end
        // >= 0.2 % of the gross wall concrete area inside the critical zone (>= 0.1 % outside it).
        // The design section is the base, i.e. inside the critical zone, so 0.2 % governs.
        // Hand check: Lw 4000, bw 300 -> 0.002 x 4000 x 300 = 2400 mm2 per end.
        val reqAsBe = 0.002 * Lw * bw

        // Bars >= 12 mm (6-8-3-3-3 b). Layout choice (not a code value): first diameter needing <= 12 bars.
        val candidates = BAR_DIAMETERS.filter { it >= 12.0 }
        var beBarDia = candidates.last()
        var beBarCount = ceil(reqAsBe / (PI * beBarDia * beBarDia / 4)).toInt().coerceAtLeast(4)
        for (dia in candidates) {
            val n = ceil(reqAsBe / (PI * dia * dia / 4)).toInt().coerceAtLeast(4)
            if (n <= 12) { beBarDia = dia; beBarCount = n; break }
        }
        val provAsBe = beBarCount * PI * beBarDia * beBarDia / 4

        // Ties: 6-8-3-3-3 (d), printed p.6-92, refers to the column-tie rule of 6-8-2-2-3 (printed p.6-89, item ي):
        // s0 = min(8 x smallest bar dia, 24 x tie dia, half the smaller section dimension, 150 mm).
        // Tie diameter rule below is the app's (no printed value read): UNVERIFIED, listed in the patch notes.
        val tieDia = max(8.0, beBarDia / 4.0).coerceAtLeast(10.0)
        val tieSpacing = minOf(8.0 * beBarDia, 24.0 * tieDia, min(beLength, bw) / 2.0, 150.0)

        val rebarResult = RebarResult(
            bars = beBarCount,
            diameter = beBarDia.toInt(),
            spacing = tieSpacing.toInt(),
            providedArea = provAsBe,
            requiredArea = reqAsBe,
            ratio = provAsBe / reqAsBe
        )
        return Pair(BoundaryElementType.SPECIAL, rebarResult)
    }

    // ══════════════════════════════════════════════════════════════════
    // 5. COUPLING BEAM DESIGN — ECP 201 §8-5
    // ══════════════════════════════════════════════════════════════════

    /**
     * Design coupling beam for coupled shear walls.
     *
     * ECP 201 §8-5 / ACI 18.10.7:
     *  - When V / (√fcu × bw × d) > 0.15 → diagonal reinforcement required
     *  - Diagonal bars: Asd = V / (2 × fy × sin θ)
     *  - θ = arctan(hb / Lb)
     *  - Transverse reinforcement around diagonal bars
     *
     * @return CouplingBeamResult or null if not applicable
     */
    override fun designCouplingBeam(input: ShearWallInput): CouplingBeamResult? {
        // ── InputGuard (ADR-010) — ECP 203/201 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)

        // Only for coupled walls
        if (input.wallType != WallType.COUPLED) return null
        if (input.couplingBeamLength <= 0 || input.couplingBeamHeight <= 0) return null

        val Lb = input.couplingBeamClearSpan.let { if (it > 0) it else input.couplingBeamLength }
        val hb = input.couplingBeamHeight
        val bw = input.wallThickness
        val fcu = input.fcu
        val fy = input.fy

        // Calculate beam shear from wall equilibrium
        // For coupled walls: coupling beam shear ≈ M_beam / (Lw/2) approximately
        // Use provided shear if non-zero, else estimate from moment
        val Vb = if (input.shearForce > 0 && input.couplingBeamClearSpan > 0) {
            // Estimate coupling beam shear as fraction of wall base shear
            input.shearForce * 0.3  // approximate 30% redistribution
        } else if (input.bendingMoment > 0) {
            input.bendingMoment * 1000.0 / (input.wallLength / 2.0) * 0.15 / 1000.0
        } else {
            input.shearForce * 0.3
        }

        // ── Check if diagonal reinforcement needed ─────────────────
        val d = hb - 50.0  // effective depth of beam
        val vuRatio = if (bw > 0 && d > 0) {
            Vb * 1000.0 / (sqrt(fcu) * bw * d)
        } else 0.0

        val needsDiagonal = vuRatio > 0.15 || input.wallType == WallType.COUPLED

        if (!needsDiagonal) {
            // Conventional reinforcement (not typical for coupled walls but possible)
            return CouplingBeamResult(
                diagonalBars = 0, diagonalBarDiameter = 0,
                transverseBarsDiameter = 10, transverseBarsSpacing = 150,
                isSafe = true, utilizationRatio = 0.5
            )
        }

        // ── Diagonal reinforcement design ───────────────────────────
        val theta = atan(hb / Lb)  // angle of diagonal
        val sinT = sin(theta)

        // Asd = Vb / (2 × (fy/γs) × sin θ)
        val fsDesign = fy / GAMMA_S
        val AsdPerLeg = if (sinT > 0.1) {
            Vb * 1000.0 / (2.0 * fsDesign * sinT)
        } else 0.0

        // Select diagonal bar diameter
        var diagDia = 20.0
        var diagCount = 4  // 2 per diagonal group
        for (dia in BAR_DIAMETERS) {
            val barArea = PI * dia * dia / 4
            val count = ceil(AsdPerLeg / barArea).toInt().coerceAtLeast(2)
            if (count <= 8 && barArea >= AsdPerLeg / 4.0) {
                diagDia = dia; diagCount = count * 2; break  // ×2 for both diagonals
            }
        }

        // ── Transverse reinforcement around diagonal bars ──────────
        // Per ECP 201: spacing ≤ min(hb/4, 6×db, 100mm)
        val transDia = max(8.0, diagDia / 3.0).coerceAtLeast(10.0)
        val transSpacing = minOf(hb / 4.0, 6 * diagDia, 100.0).toInt().coerceAtLeast(50)

        // ── Utilization check ──────────────────────────────────────
        val providedAs = diagCount / 2 * PI * diagDia * diagDia / 4
        val capacityV = 2.0 * providedAs * fsDesign * sinT / 1000.0
        val utilRatio = if (capacityV > 0) Vb / capacityV else 2.0

        return CouplingBeamResult(
            diagonalBars = diagCount,
            diagonalBarDiameter = diagDia.toInt(),
            transverseBarsDiameter = transDia.toInt(),
            transverseBarsSpacing = transSpacing,
            isSafe = utilRatio <= 1.0,
            utilizationRatio = utilRatio
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 6. SLENDERNESS CHECK — H/t ratio
    // ══════════════════════════════════════════════════════════════════

    /**
     * Check wall slenderness: H_total / thickness.
     * ECP 203: walls with H/t > 25 require second-order analysis.
     * For braced structures: limit may be relaxed to H/t ≤ 30.
     *
     * @return Pair<isOk, ratio>
     */
    override fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double> {
        // ── InputGuard (ADR-010) — ECP 203/201 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("wallLength", input.wallLength)
        InputGuard.positive("wallThickness", input.wallThickness)
        InputGuard.positive("wallHeight", input.wallHeight)

        // ECP 203-2025 6-8-3-2 (printed p.6-90): wall thickness >= hu/10, hu = clear storey height.
        // hu is a user input. Not entered => not assessed (ratio 0.0, reported in ShearWallResult.unassessed).
        val hu = input.clearHeight
        if (hu == null || hu <= 0.0) return Pair(true, 0.0)
        val ratio = hu / input.wallThickness
        return Pair(!thicknessRuleApplies(input) || ratio <= 10.0, ratio)
    }

    /** 6-8-3 covers ductile walls only (6-8-3-1, p.6-90). Flanged/barbell walls: Fig 6-42-b not modelled, so skipped. */
    private fun thicknessRuleApplies(input: ShearWallInput): Boolean =
        input.wallType != WallType.ORDINARY && input.flangeThickness <= 0.0

    // ══════════════════════════════════════════════════════════════════
    // 7. NEUTRAL AXIS DEPTH CALCULATION
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate neutral axis depth (c) from extreme compression fiber.
     * Uses iterative strain compatibility / K-method with improved convergence:
     * - Better initial guess based on input geometry
     * - Damping factor (α=0.5) to prevent oscillation
     * - Oscillation detection via history tracking
     * - Robust fallback for non-convergence
     *
     * ECP 203 §4-2: K-method for wall sections under combined M + P
     */
    private fun calculateNeutralAxisDepth(
        Mu: Double, Pu: Double, Lw: Double, bw: Double,
        fcu: Double, fy: Double
    ): Double {
        val d = 0.8 * Lw
        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val fcDesign = 0.67 * fcu / GAMMA_C
        val fsDesign = fy / GAMMA_S
        val beta1 = calculateBeta1(fcu)

        // ── تحسين: تقدير أولي أفضل بدلاً من c=50 الثابت ──
        // إذا كان Mu صغيراً نسبياً: c صغير (حوالي 0.1-0.2d)
        // إذا كان Pu كبيراً: c أكبر
        val muRatio = if (PuN * d > 0) MuNmm / (PuN * d) else 0.5
        val initialGuess = (0.1 + 0.3 * muRatio.coerceIn(0.0, 1.0)) * d
        var c = initialGuess.coerceIn(10.0, 0.5 * d)

        val maxIterations = 80
        val dampingFactor = 0.5  // α = 0.5: مزيج متساوٍ من القديم والجديد لمنع التذبذب
        val tolerance = 0.5  // mm — تoleran_ce للتقارب

        var prevC = c
        var oscillationCount = 0
        var converged = false

        for (i in 1..maxIterations) {
            val cOld = c
            val a = beta1 * c
            val leverArm = d - a / 2.0

            // ── حماية: ذراع العزم يجب أن يكون موجباً ──
            if (leverArm <= 0) {
                c = cOld * 0.5  // تراجع — منطقة الضغط أكبر من العمق
                continue
            }

            // تقدير مساحة التسليح من التوازن
            val AsEst = max(0.0, (MuNmm - PuN * (d - Lw / 2.0)) / (fsDesign * leverArm))

            // C = T + Pu: fc × bw × a = As × fs + Pu
            val newA = if (bw > 0 && fcDesign > 0) {
                (AsEst * fsDesign + PuN) / (fcDesign * bw)
            } else a

            val cNew = (newA / beta1).coerceIn(1.0, 0.9 * d)

            // ── تحسين: damping لمنع التذبذب ──
            // c_next = (1-α)×cOld + α×cNew
            c = (1.0 - dampingFactor) * cOld + dampingFactor * cNew

            // ── فحص التقارب ──
            if (abs(c - cOld) < tolerance) {
                converged = true
                break
            }

            // ── كشف التذبذب: إذا تغيرت الإشارة بين (c-cOld) و (cOld-prevC) ──
            val deltaCurrent = c - cOld
            val deltaPrevious = cOld - prevC
            if (i > 2 && deltaCurrent * deltaPrevious < 0) {
                oscillationCount++
                if (oscillationCount > 5) {
                    // تذبذب مستمر — خفض damping أكثر
                    c = (cOld + c) / 2.0  // المتوسط البسيط
                }
            }
            prevC = cOld
        }

        // ── إذا لم يتقارب: استخدم قيمة تحفظية ──
        if (!converged) {
            // تقدير تحفظي: c ≈ Pu / (fc × bw) / β1
            val fallbackC = if (bw > 0 && fcDesign > 0) {
                (PuN / (fcDesign * bw)) / beta1
            } else 0.2 * d
            c = fallbackC.coerceIn(10.0, 0.5 * d)
        }

        return c.coerceIn(0.0, 0.5 * d)  // limit c/d ≤ 0.5 for ductility per ECP §4-2-1-3
    }

    // ══════════════════════════════════════════════════════════════════
    // 8. β1 FACTOR
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate β1 (Whitney stress block factor).
     * β1 = 0.85 for fcu ≤ 28 MPa, reduce by 0.05 per 7 MPa above.
     * Minimum β1 = 0.65.
     */
    private fun calculateBeta1(fcu: Double): Double {
        return if (fcu <= 28.0) BETA_1_BASE
        else (BETA_1_BASE - 0.05 * ((fcu - 28.0) / 7.0)).coerceAtLeast(0.65)
    }

    // ══════════════════════════════════════════════════════════════════
    // 9. VERTICAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    /**
     * Design vertical reinforcement (distributed + concentrated at ends).
     * Minimum ρv = 0.0025.
     * Maximum spacing: min(L/3, 3t, 450mm).
     */
    /** Minimum vertical steel ratio (total of both faces), ECP 203-2025.
     *  Ductile walls: 6-8-3-3-1 (printed p.6-91) 0.25 %.
     *  Ordinary walls: Table 6-14 (printed p.6-62). The stress state (all tension / all compression / bending)
     *  needs the flexural check, so the largest of the three rows is used (envelope):
     *  fy = 240: 0.80 %; fy >= 350: 0.45 %. 240 < fy < 350 is not in the table; the 240 row is used. */
    internal fun minVerticalRatio(input: ShearWallInput): Double =
        if (input.wallType != WallType.ORDINARY) 0.0025
        else if (input.fy >= 350.0) 0.0045 else 0.0080

    /** Minimum horizontal steel ratio. Ductile: 6-8-3-3-1/2 (p.6-91) 0.25 %. Ordinary: 6-5-2-2-2 (p.6-62):
     *  0.30 % for fy = 240, 0.25 % for fy >= 350 (240 < fy < 350 not in the clause: 0.30 % used). */
    internal fun minHorizontalRatio(input: ShearWallInput): Double =
        if (input.wallType != WallType.ORDINARY) 0.0025
        else if (input.fyv >= 350.0) 0.0025 else 0.0030

    /** Picks the smallest bar (from [dias], >= minDia) whose area at the maximum permitted spacing gives the
     *  required area per curtain; if none does, the largest bar at a reduced spacing. No spacing is invented. */
    private fun pickCurtain(areaPerMeterPerCurtain: Double, sMax: Double, minDia: Double, dias: List<Double>): Pair<Double, Double> {
        val ok = dias.filter { it >= minDia }
        for (dia in ok) {
            if (PI * dia * dia / 4.0 * 1000.0 / sMax >= areaPerMeterPerCurtain) return Pair(dia, sMax)
        }
        val dia = ok.last()
        val s = Math.floor(PI * dia * dia / 4.0 * 1000.0 / areaPerMeterPerCurtain / 5.0) * 5.0
        return Pair(dia, s.coerceAtLeast(50.0))
    }

    /**
     * Minimum-steel LAYOUT of the distributed vertical bars (two curtains, one per face).
     * Not a capacity result: flexure is not assessed. Ordinary: Table 6-14 envelope, bars >= 10 mm,
     * spacing <= 250 mm (6-5-2-2-1, p.6-62). Ductile: 0.25 %, bars >= 10 mm, spacing <= 200 mm (6-8-3-3-1/2, p.6-91).
     */
    private fun designVerticalReinforcement(
        input: ShearWallInput, a: Double, d: Double, c: Double
    ): RebarResult {
        val Lw = input.wallLength
        val bw = input.wallThickness
        val reqTotal = minVerticalRatio(input) * bw * Lw                       // mm2
        val perCurtainPerM = minVerticalRatio(input) * bw * 1000.0 / 2.0         // mm2/m
        val sMax = if (input.wallType == WallType.ORDINARY) 250.0 else 200.0
        val (dia, s) = pickCurtain(perCurtainPerM, sMax, 10.0, SMALL_BAR_DIAMETERS)
        val perCurtain = Math.floor((Lw - 2 * input.clearCover) / s).toInt() + 1
        val bars = 2 * perCurtain
        val prov = bars * PI * dia * dia / 4.0
        return RebarResult(
            bars = bars, diameter = dia.toInt(), spacing = s.toInt(),
            providedArea = prov, requiredArea = reqTotal,
            ratio = if (reqTotal > 0) prov / reqTotal else 1.0
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 10. HORIZONTAL REINFORCEMENT DESIGN
    // ══════════════════════════════════════════════════════════════════

    /**
     * Minimum-steel LAYOUT of the horizontal bars (two curtains). Shear capacity is not assessed.
     * Ordinary: 6-5-2-2-2 (p.6-62): bar >= max(8 mm, 0.25 x vertical bar), spacing <= min(15 x vertical bar, 200 mm).
     * Ductile: 0.25 %, bars >= 10 mm, spacing <= 200 mm (6-8-3-3-1/2, p.6-91).
     * Result: bars = bars per metre of wall height (both faces), area per metre of height.
     */
    private fun designHorizontalReinforcement(
        input: ShearWallInput, Vc: Double, d: Double
    ): RebarResult {
        val bw = input.wallThickness
        val vert = designVerticalReinforcement(input, 0.0, 0.0, 0.0)
        val ordinary = input.wallType == WallType.ORDINARY
        val minDia = if (ordinary) max(8.0, 0.25 * vert.diameter) else 10.0
        val sMax = if (ordinary) min(15.0 * vert.diameter, 200.0) else 200.0
        val reqPerM = minHorizontalRatio(input) * bw * 1000.0                    // mm2/m, both faces
        val (dia, s) = pickCurtain(reqPerM / 2.0, sMax, minDia, listOf(8.0) + SMALL_BAR_DIAMETERS)
        val perM = 2 * Math.ceil(1000.0 / s).toInt()
        val prov = 2.0 * PI * dia * dia / 4.0 * 1000.0 / s
        return RebarResult(
            bars = perM, diameter = dia.toInt(), spacing = s.toInt(),
            providedArea = prov, requiredArea = reqPerM,
            ratio = if (reqPerM > 0) prov / reqPerM else 1.0
        )
    }

    // ══════════════════════════════════════════════════════════════════
    // 11. EFFECTIVE FLANGE WIDTH — L/T SHAPED WALLS
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate effective flange width for L or T shaped walls.
     * ECP 203: effective flange = min(6bw, Lw/2 from web face)
     */
    private fun calculateEffectiveFlangeWidth(
        flangeWidth: Double, wallThickness: Double, wallLength: Double
    ): Double {
        if (flangeWidth <= 0) return 0.0
        return min(flangeWidth, min(6.0 * wallThickness, wallLength / 2.0))
    }

    // ══════════════════════════════════════════════════════════════════
    // 12. MAXIMUM SHEAR CAPACITY CHECK
    // ══════════════════════════════════════════════════════════════════

    /**
     * Check maximum shear capacity: Vn_max = 0.5 × √fcu × b × d / γc
     * ECP 203 limits the maximum shear that can be resisted.
     */
    private fun checkMaxShearCapacity(input: ShearWallInput): Boolean =
        input.shearForce <= maxWallShearKn(input)

    /** Eq 6-65 upper cap qumax <= 0.55 √(fcu/γc) (PDF p.285, printed 6-92), as force in kN with d = 0.8 Lw (no source for d). */
    fun maxWallShearKn(input: ShearWallInput): Double =
        ECP2025WallShear.maxShearStress(input.fcu, GAMMA_C) * input.wallThickness * 0.8 * input.wallLength / 1000.0

    /** Concrete shear stress of the wall, N/mm2 (see calculateShearStrength for sources). */
    fun wallConcreteShearStress(input: ShearWallInput): Double {
        val acN = input.wallThickness * input.wallLength
        val nu = input.axialLoad * 1000.0
        return when (input.wallType) {
            WallType.ORDINARY -> ECP2025WallShear.ordinaryConcreteStress(input.fcu, nu / acN, GAMMA_C)
            else -> ECP2025WallShear.ductileConcreteStress(
                input.fcu, input.wallHeight * input.numberOfStories, input.wallLength, nu, acN, GAMMA_C)
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // 13. MINIMUM WALL THICKNESS CHECK
    // ══════════════════════════════════════════════════════════════════

    /**
     * Check minimum wall thickness per ECP 203.
     * Ordinary: min 150mm, Special: min 200mm (seismic), Coupled: min 200mm
     */
    private fun checkMinThickness(input: ShearWallInput): Pair<Boolean, Double> {
        val minT = when (input.wallType) {
            WallType.ORDINARY -> 150.0
            WallType.SPECIAL -> 200.0
            WallType.COUPLED -> 200.0
        }
        return Pair(input.wallThickness >= minT, minT)
    }

    // ══════════════════════════════════════════════════════════════════
    // 14. DEVELOPMENT LENGTH CALCULATION
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate development length per ECP 203 §5-2.
     * Ld = (fy / (4 × √fcu)) × db  (simplified, normal weight concrete)
     * Minimum Ld = 20 × db
     */
    private fun calculateDevelopmentLength(barDia: Double, fcu: Double, fy: Double, isTension: Boolean): Double {
        val sqrtFcu = sqrt(fcu).coerceAtLeast(1.0)
        val LdBasic = fy / (4.0 * sqrtFcu) * barDia
        val LdMin = 20.0 * barDia
        return if (isTension) {
            max(LdBasic, LdMin)
        } else {
            max(LdBasic * 0.75, LdMin * 0.75)  // compression: 75% of tension
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // 15. REINFORCEMENT INDEX — ρω (mechanical ratio)
    // ══════════════════════════════════════════════════════════════════

    /**
     * Calculate mechanical reinforcement index ρω = ρ × fy / fcu.
     * Used for ductility checks in seismic design.
     */
    private fun calculateMechanicalRatio(rho: Double, fy: Double, fcu: Double): Double {
        return rho * fy / fcu
    }

    // ══════════════════════════════════════════════════════════════════
    // 16. OVERSTRENGTH CHECK FOR SPECIAL WALLS
    // ══════════════════════════════════════════════════════════════════

    /**
     * Check that the wall can develop its flexural overstrength
     * before shear failure (capacity design principle).
     * Vn ≥ 1.2 × Mn / Lw  (ECP 201 capacity design)
     */
    private fun checkOverstrength(input: ShearWallInput, Mn: Double, Vn: Double): Boolean {
        val Lw = input.wallLength
        val Voverstrength = 1.2 * Mn * 1000.0 / Lw / 1000.0  // kN
        return Vn >= Voverstrength
    }
}
