package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.base.*
import kotlin.math.*
import com.civileg.core.text.format

/**
 * SBC 304 Pile Foundation Design Implementation
 *
 * References:
 *  - geotechnical method, no SBC 304 clause supplied: Deep foundations (piles)
 *  - Load factors: SBC 304-CR-18 Table 5.3.1 (printed p.32), 1.4D + 1.7L; service load x 1.7 = upper bound (no D/L split input)
 *  - Material safety factors (SBC clause not verified here) (γc = 1.5, γs = 1.15)
 *
 * Key SBC differences from ACI 318:
 *  - Geotechnical: uses fcu directly (cube strength) for bearing capacity
 *  - Structural: uses f'c = 0.8×fcu for reinforcement design (ACI-compatible)
 *  - Material partial safety factors: γc = 1.5, γs = 1.15
 *  - Strength reduction factors: φ_flexure = 0.9, φ_shear = 0.75
 *  - Load factors: 1.4D + 1.7L (Table 5.3.1b, printed p.32)
 *
 * Geotechnical capacity:
 *  - Clay: Alpha method (α varies with cu and pile type)
 *  - Sand: Beta method (K × tan φ)
 *  - Rock: Socket capacity (5 × cu × tip area)
 *
 * Structural design:
 *  - Pile as short column under axial + lateral loads
 *  - φ = 0.65 compression (tied), 0.9 flexure, 0.75 shear (SBC 304 Table 21.2.1, p.169)
 *  - Minimum reinforcement: 1% of gross area (SBC 304 10.6.1.1, p.78)
 */
class SBCPileFoundation : PileFoundationDesign {

    companion object {
        // SBC 304 has NO gamma_c/gamma_s material factors (ACI 318-14 format): nominal strengths + phi factors.
        // f'c (cylinder) = 0.8 * fcu (cube).

        // SBC 304 strength reduction factors
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val PHI_COMPRESSION = 0.65

        // Load factors
        private const val LF_DL = 1.4
        // PILE-LF-1: SBC 304-CR-18 Table 5.3.1 (printed p.32): (a) U = 1.4D, (b) U = 1.4D + 1.7L + 0.5(Lr or R).
        // PileInput has no D/L split, so the service load is factored with 1.7, the upper bound of (b) (all load live).
        // The footnote [1] case 1.2D + 1.6L (special inspection approved) is not offered: no input for it.
        private const val LF_LL = 1.7

        // Concrete properties
        private const val CONCRETE_UNIT_WEIGHT = 25.0  // kN/m³
        private const val STEEL_UNIT_WEIGHT = 7850.0   // kg/m³
        private const val MIN_REIN_RATIO = 0.01        // 1% min for piles (column-like)
        private const val MIN_TIE_SPACING = 200.0      // mm
        private const val MAX_TIE_SPACING = 400.0      // mm

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
    }

    // ══════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT
    // ══════════════════════════════════════════════════════════════

    override fun designPile(input: PileInput): PileDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileLength", input.pileLength)
        InputGuard.nonNegative("input.axialLoad", input.axialLoad)
        InputGuard.notNull("input.soilType", input.soilType)
        InputGuard.notNull("input.pileType", input.pileType)

        val warnings = mutableListOf<String>()
        warnings.addAll(com.civileg.app.domain.pileSpacingWarnings(input))  // PILE-SPACING-1: El-Leithy p.91
        val codeNotes = mutableListOf<String>()

        codeNotes.add(CodeReference.SBC.PILE_CAPACITY)
        codeNotes.add("Pile foundation design: geotechnical rows are estimates (no SBC 304 geotechnical clause supplied)")
        codeNotes.add("Pile Type: ${input.pileType.displayName}, Soil: ${input.soilType.displayName}")
        codeNotes.add("Literature methods (books, not code clauses): clay alpha-method + Nc*cu (Skempton 1951); sand Nq (Berezantzev); lateral Broms (1964); group efficiency Converse-Labarre (1937); elastic settlement estimate with Es=25 MPa and 25 mm limit as app values. Cover = input (SBC 304-CR-18 Table 20.6.1.3.1 p.165: 75 mm cast against ground)")
        codeNotes.add("φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_comp = $PHI_COMPRESSION (SBC 304 Table 21.2.1 p.169); fc' = 0.8*fcu; service loads factored with $LF_LL = upper bound of U = 1.4D + 1.7L (SBC 304-CR-18 Table 5.3.1b, printed p.32; no D/L split input, special-inspection 1.2D + 1.6L not applied)")

        // ── 1. Geotechnical capacity ──────────────────────────────
        val capacity = calculatePileCapacity(input)
        codeNotes.add(String.format(
            "Qu = %.0f kN (Qs = %.0f, Qb = %.0f), Qa = %.0f kN (FS = %.1f)",
            capacity.ultimateCapacity, capacity.shaftResistance,
            capacity.endBearingResistance, capacity.allowableCapacity, capacity.fs
        ))

        // ── 2. Settlement ─────────────────────────────────────────
        val settlement = calculateSettlement(input)
        codeNotes.add(String.format(
            "Settlement: immediate = %.1f mm, total = %.1f mm (allowable = %.0f mm) → %s",
            settlement.immediateSettlement, settlement.totalSettlement,
            settlement.allowableSettlement, if (settlement.isOk) "OK" else "FAIL"
        ))

        // ── 3. Group efficiency ───────────────────────────────────
        val groupInput = PileGroupInput(
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            spacing = input.spacing,
            pattern = input.pileGroupPattern,
            soilType = input.soilType,
            pileLength = input.pileLength,
            pileType = input.pileType,
            cu = input.cu,
            phi = input.phi,
            gammaSoil = input.gammaSoil,
            safetyFactor = input.effectiveSafetyFactor
        )
        val groupResult = checkGroupEfficiency(groupInput)
        codeNotes.add(String.format(
            "Group efficiency η = %.2f, group capacity = %.0f kN (%s)",
            groupResult.efficiencyFactor, groupResult.groupCapacity, groupResult.pattern
        ))

        // ── 4. Lateral capacity ───────────────────────────────────
        val lateralResult = calculateLateralCapacity(input) as com.civileg.app.domain.calculations.base.LateralLoadResult
        val lateralOk = input.lateralLoad <= lateralResult.allowableLateralCapacity
        codeNotes.add(String.format(
            "Lateral: Hu = %.0f kN, Ha = %.0f kN, M_max = %.1f kN.m (Vu = %.0f kN) → %s",
            lateralResult.ultimateLateralCapacity, lateralResult.allowableLateralCapacity,
            lateralResult.maxBendingMoment, input.lateralLoad,
            if (lateralOk) "OK" else "FAIL"
        ))

        // ── 5. Negative skin friction ─────────────────────────────
        val negSkinFriction = calculateNegativeSkinFriction(input)
        if (negSkinFriction > 0) {
            codeNotes.add(String.format(
                "Negative skin friction = %.0f kN (embedment above water table)", negSkinFriction
            ))
            warnings.add(String.format(
                "Negative skin friction %.0f kN reduces net capacity", negSkinFriction
            ))
        }

        // ── 6. Pile structural reinforcement ──────────────────────
        val pileReinf = designPileReinforcement(input, input.axialLoad, input.momentLoad)
        codeNotes.add(String.format(
            "Pile reinforcement: %s", pileReinf.barString
        ))

        // ── 7. Pile cap design ────────────────────────────────────
        val capInput = PileCapInput(
            axialLoad = input.axialLoad,
            momentX = input.momentLoad,
            momentY = 0.0,
            lateralLoad = input.lateralLoad,
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            pileSpacing = input.spacing * input.pileDiameter,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            fcu = input.fcu,
            fy = input.fy,
            cover = input.capConcreteCover,
            pileGroupPattern = input.pileGroupPattern
        )
        val capResult = designPileCap(capInput)
        codeNotes.add(String.format(
            "Pile cap: %.0f × %.0f × %.0f mm, concrete = %.2f m³, steel = %.0f kg",
            capResult.capWidth, capResult.capLength, capResult.capThickness,
            capResult.concreteVolume, capResult.steelWeight
        ))

        // ── 8. Overall safety ─────────────────────────────────────
        // PILE-AXIAL-1: capacity.allowableCapacity is the allowable capacity of ONE pile and input.axialLoad is
        // the TOTAL load on the cap. The old code compared them directly (netCapacity >= input.axialLoad),
        // divided the total by the per-pile net capacity for the utilisation, and clamped the result to 2.0,
        // so a cap that was 2x or 20x overstressed both read 200%. Every ratio below is demand/capacity for
        // one pile, the dragload is added to the per-pile load, and the utilisation is the largest named
        // ratio with no clamp.
        val loadPerPile = input.axialLoad / input.numberOfPiles
        val allowablePerPile = capacity.allowableCapacity * groupResult.efficiencyFactor
        val axialDemandPerPile = loadPerPile + negSkinFriction
        val axialUtil = if (allowablePerPile > 0.0) axialDemandPerPile / allowablePerPile else 2.0
        // PILE-CONC-1: El-Leithy Deep Foundations p.36, Qall(pile) = A_pile x F_co, F_co 4.0 N/mm2 (lower bound of 4.0 to 5.0)
        val concreteUtil = com.civileg.app.domain.pileConcreteWorkingUtil(input.pileDiameter, axialDemandPerPile)
        val capNotAssessed = input.capacityNotAssessed
        val axialUtilVerdict = if (capNotAssessed) 0.0 else axialUtil  // PILE-NA-1
        val axialOk = capNotAssessed || axialUtil <= 1.0
        val capLoadNA = !input.capLoadCombinationAssessed  // PILE-LF-1
        if (capLoadNA) warnings.add(com.civileg.app.domain.PILE_CAP_NOT_ASSESSED_NOTE)
        val lateralUtilRatio = if (lateralResult.allowableLateralCapacity > 0) {
            input.lateralLoad / lateralResult.allowableLateralCapacity
        } else 0.0
        val settlementUtil = if (settlement.allowableSettlement > 0.0)
            settlement.totalSettlement / settlement.allowableSettlement else 0.0
        val punchingUtil = if (capLoadNA || capResult.punchingShearCapacity <= 0.0) 0.0 else
            capResult.punchingShearStress / capResult.punchingShearCapacity
        val beamShearUtil = if (capLoadNA || capResult.beamShearCapacity <= 0.0) 0.0 else
            capResult.beamShearStress / capResult.beamShearCapacity
        val steelUtil = if (capLoadNA || pileReinf.isSafe) 0.0 else 1.0  // PILE-LF-1
        val governingCheck = listOf(
            "axial capacity (load + dragload)" to axialUtilVerdict,
            "settlement" to settlementUtil,
            "cap punching shear" to punchingUtil,
            "cap one-way shear" to beamShearUtil,
            "lateral load" to lateralUtilRatio,
            "pile longitudinal steel" to steelUtil,
            "pile concrete working stress" to concreteUtil
        ).maxByOrNull { it.second }?.first ?: "none"
        val maxUtil = maxOf(axialUtilVerdict, settlementUtil, punchingUtil, beamShearUtil, lateralUtilRatio, steelUtil, concreteUtil)
        // Cap punching (SBC 304 Table 22.6.5.2, printed p.178) and one-way shear (Eq 22.5.5.1, printed p.173)
        // are checks like the rest: a failing cap cannot sit under a passing status.
        val overallSafe = axialOk && lateralOk && settlement.isOk && (capLoadNA || pileReinf.isSafe) &&
            (capLoadNA || (capResult.punchingShearOk && capResult.beamShearOk)) && concreteUtil <= 1.0

        if (capNotAssessed) warnings.add(com.civileg.app.domain.PILE_CAPACITY_NOT_ASSESSED_NOTE)
        if (!axialOk) warnings.add(String.format(
            "Pile axial %.0f kN per pile (load %.0f + dragload %.0f) > allowable %.0f kN per pile",
            axialDemandPerPile, loadPerPile, negSkinFriction, allowablePerPile
        ))
        codeNotes.add(String.format("Utilisation %.3f (demand/capacity, one pile): governing check %s; design axial %.1f kN = load %.1f + dragload %.1f kN per pile",
            maxUtil, governingCheck, axialDemandPerPile, loadPerPile, negSkinFriction))

        return PileDesignResult(
            pileType = input.pileType.displayName,
            soilType = input.soilType.displayName,
            pileDiameterMm = input.pileDiameter,
            pileLengthM = input.pileLength,
            numberOfPiles = input.numberOfPiles,
            fcu = input.fcu,
            fy = input.fy,
            axialLoad = input.axialLoad,
            lateralLoad = input.lateralLoad,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            capacityResult = capacity,
            groupResult = groupResult,
            settlementResult = settlement,
            capResult = capResult,
            lateralCapacity = lateralResult.allowableLateralCapacity,
            lateralUtilizationRatio = lateralUtilRatio,
            negativeSkinFriction = negSkinFriction,
            pileReinforcement = pileReinf,
            isSafe = overallSafe,
            capacityNotAssessed = capNotAssessed,
            capChecksNotAssessed = capLoadNA,
            utilizationRatio = maxUtil,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 2. GEOTECHNICAL CAPACITY
    // ══════════════════════════════════════════════════════════════

    override fun calculatePileCapacity(input: PileInput): PileCapacityResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileLength", input.pileLength)
        InputGuard.notNull("input.soilType", input.soilType)
        InputGuard.notNull("input.pileType", input.pileType)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val fs = input.effectiveSafetyFactor

        var Qs = 0.0  // shaft resistance (kN)
        var Qb = 0.0  // end bearing (kN)

        when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY -> {
                // PILE-GEO-1: El-Leithy Deep Foundations p.40, p.44 (see BookPileGeotech); no concrete-code method
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.clay(input, D, L)
                Qs = qs; Qb = qb
            }
            com.civileg.app.domain.SoilType.SAND -> {
                // PILE-GEO-1: El-Leithy Deep Foundations p.41, p.42, p.45 (see BookPileGeotech)
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.sand(input, D, L)
                Qs = qs; Qb = qb
            }
            com.civileg.app.domain.SoilType.ROCK -> {
                // Socket capacity — geotechnical method, no SBC 304 clause supplied
                Qs = 0.2 * input.cu * PI * D * input.embedmentDepth  // side friction in socket
                Qb = input.cu * 5.0 * PI * D * D / 4.0  // end bearing on rock
            }
            com.civileg.app.domain.SoilType.MIXED -> {
                // Split calculation: 40% clay, 60% sand
                val clayDepth = L * 0.4
                val sandDepth = L * 0.6
                // Clay portion
                val alpha = calculateAlphaFactor(input.cu, input.pileType)
                Qs = alpha * input.cu * PI * D * clayDepth
                // Sand portion
                val K = calculateKFactor(input.pileType)
                val beta = K * tan(input.phi * PI / 180.0)
                Qs += beta * input.gammaSoil * sandDepth / 2.0 * PI * D * sandDepth
                // End bearing on sand layer
                val Nq = exp(PI * tan(input.phi * PI / 180.0))
                Qb = Nq * input.gammaSoil * L * PI * D * D / 4.0
            }
            else -> {}
        }

        // The legacy water-table factor applies only to ROCK and MIXED. CLAY and SAND (El-Leithy) take the water table
        // through the effective stress, so applying the factor again would count it twice.
        val legacyWaterFactor = input.soilType == SoilType.ROCK || input.soilType == SoilType.MIXED
        // Water table correction — geotechnical method, no SBC 304 clause supplied
        if (legacyWaterFactor && input.waterTableDepth < L) {
            val submergedLength = maxOf(0.0, L - input.waterTableDepth)
            val correction = submergedLength / L
            Qs *= (1.0 - 0.5 * correction)
            Qb *= (1.0 - correction)
        }

        val Qu = Qs + Qb
        val Qa = Qu / fs

        return PileCapacityResult(
            ultimateCapacity = Qu,
            allowableCapacity = Qa,
            shaftResistance = Qs,
            endBearingResistance = Qb,
            fs = fs,
            utilizationRatio = if (Qa > 0) input.axialLoad / Qa else 2.0
        )
    }

    /**
     * Calculate alpha adhesion factor for clay.
     * engine table, source not supplied: alpha depends on cu and pile installation method.
     */
    private fun calculateAlphaFactor(cu: Double, pileType: PileType): Double {
        val baseAlpha = when {
            cu <= 25.0 -> 1.0
            cu <= 50.0 -> 1.0 - (cu - 25.0) / 100.0
            cu <= 100.0 -> 0.5
            else -> 0.5 * sqrt(100.0 / cu)
        }
        // Pile type reduction factors per SBC 304
        return when (pileType) {
            PileType.DRIVEN -> baseAlpha
            PileType.BORED -> baseAlpha * 0.7
            PileType.CFA -> baseAlpha * 0.8
            PileType.MICROPILE -> baseAlpha * 0.6
        }
    }

    /**
     * Calculate earth pressure coefficient K for sand.
     * engine table, source not supplied.
     */
    private fun calculateKFactor(pileType: PileType): Double {
        return when (pileType) {
            PileType.DRIVEN -> 1.0
            PileType.BORED -> 0.5
            PileType.CFA -> 0.7
            PileType.MICROPILE -> 0.4
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 3. PILE CAP DESIGN
    // ══════════════════════════════════════════════════════════════

    override fun designPileCap(input: PileCapInput): PileCapResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileSpacing", input.pileSpacing)
        InputGuard.positive("input.numberOfPiles", input.numberOfPiles.toDouble())

        val n = input.numberOfPiles
        val dPile = input.pileDiameter
        val s = input.pileSpacing

        // ── Cap dimensions ────────────────────────────────────────
        val colW = input.columnWidth
        val colL = input.columnLength
        val minOverhang = max(dPile * 0.3, 150.0)  // SBC 304 min overhang

        // Grid sizing (CAP-GRID-1): the old formula added ONE spacing for any n > 2, so for
        // n >= 5 (3x3 grid) the outer pile row at +/-s from centre fell OUTSIDE the cap
        // (n=9, s=1800, dPile=600: pile edge at 2100mm vs cap half-width 1330mm).
        val gridSide = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
        val gridRows = gridSide
        val gridCols = kotlin.math.ceil(n.toDouble() / gridRows).toInt()
        val capWidth = colW + 2 * minOverhang + (gridCols - 1) * s
        val capLength = colL + 2 * minOverhang + (gridRows - 1) * s
        val fpc = 0.8 * input.fcu  // fc' cylinder from cube input (SBC 304 uses fc')
        // PileInput loads are service (the geotechnical path compares them to the ALLOWABLE capacity); factor them here.
        val lf = LF_LL  // 1.7 = upper bound of 1.4D + 1.7L, SBC 304-CR-18 Table 5.3.1b printed p.32 (unknown D/L split)
        val puTotal = input.axialLoad * lf

        // ── Load per pile with the column moments (statics: R = P/n + My*x/Sum(x^2) + Mx*y/Sum(y^2)) ──
        // momentX/Y are moments ABOUT the X/Y axes. Piles on a square grid at +/- s/2 about the cap centre.
        val PperPile = puTotal / n
        val muX = input.momentX * lf
        val muY = input.momentY * lf
        val nSide = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
        val xMax = (nSide - 1) / 2.0 * s / 1000.0  // m
        val sum2 = 2.0 * xMax * xMax * nSide  // Sum(x^2) = Sum(y^2) for a square grid, m2
        val maxPileReaction = PperPile +
            (if (xMax > 1e-9) (abs(muX) + abs(muY)) * xMax / sum2 else 0.0)

        // Thickness-independent demands
        val shearSpan = (capWidth - colW) / 2.0 - dPile / 2.0
        // Pile column centre offsets from the cap centre along the cap width (CAP-SHEAR-1)
        val pileXs = (0 until gridCols).map { (it - (gridCols - 1) / 2.0) * s }
        var VuBeam = 0.0  // one-way shear demand, d-dependent per SBC 13.4.2.5 (set inside the loop)
        val Mu = maxPileReaction * shearSpan / 1000.0  // kN.m (kN x mm -> kN.mm, /1000) — cantilever-strip model
        val MuNmm = Mu * 1e6
        val b = capLength  // mm
        val beta = max(colW, colL) / min(colW, colL)

        // ── CAP-THICK-1: size the thickness for punching and one-way shear ──
        // The lower bound max(300, dPile/2+150) frequently failed punching or one-way shear and the
        // engine only reported the failure (or, in flexure, fell back to a silent 4% ratio). Iterate
        // +50 mm until punching (SBC 304 Table 22.6.5.2, printed p.178), one-way shear (Eq 22.5.5.1,
        // printed p.173) and the flexure singly-reinforced limit all pass; capped at 2500 mm, where
        // the checks stay false and the result fails honestly.
        // SBC 304-CR-18 13.4.2.1 (printed p.97): the cap's effective depth of bottom reinforcement
        // is at least 300 mm, so start at d = 300 rather than t = 300.
        var capThickness = max(300.0 + input.cover + 20.0, dPile * 0.5 + 150.0)
        val maxCapThickness = 2500.0
        var dCap = 0.0
        var bo = 0.0
        var VuPunch = 0.0
        var vcPunch = 0.0
        var punchOk = false
        var punchStress = 0.0
        var punchCapacity = 0.0
        var beamOk = false
        var beamShearStress = 0.0
        var beamShearCapacity = 0.0
        var AsRequired = 0.0
        var AsMin = 0.0
        var overReinforced = false
        while (true) {
            dCap = capThickness - input.cover - 20.0  // effective depth (assume 20mm bar)

            // ── Punching shear check (at column face + d/2) ───────────
            val b1 = colW + dCap
            val b2 = colL + dCap
            bo = 2.0 * (b1 + b2)
            VuPunch = puTotal  // piles lie outside the column critical perimeter (conservative, no deduction)
            // SBC 304 Table 22.6.5.2 (printed p.178): vc = min of 0.33, 0.17(1+2/beta), 0.083(2+as*d/bo), all *sqrt(fc'); as=40 interior (22.6.5.3)
            val vcStress = PHI_SHEAR * minOf(0.33, 0.17 * (1 + 2.0 / beta), 0.083 * (2 + 40.0 * dCap / bo)) * sqrt(fpc)
            vcPunch = vcStress * bo * dCap / 1000.0  // kN
            punchOk = VuPunch <= vcPunch
            punchStress = VuPunch * 1000.0 / (bo * dCap)  // MPa
            punchCapacity = vcStress  // MPa

            // ── One-way (beam) shear check, section at d from the column face ──
            // SBC 304-CR-18 13.4.2.5 (printed p.97) (CAP-SHEAR-1): a pile whose centre is dPile/2
            // or more OUTSIDE the section contributes its full reaction; dPile/2 or more INSIDE
            // contributes zero; between the two, linear interpolation. The old model counted every
            // pile beyond the section in full, which drove unrealistic thicknesses (1850 mm for a
            // 9-pile cap -> 1300 mm here).
            val sectionX = colW / 2.0 + dCap
            var pileShearCount = 0.0
            for (x in pileXs) {
                val distOut = x - sectionX
                pileShearCount += when {
                    distOut >= dPile / 2.0 -> 1.0
                    distOut <= -dPile / 2.0 -> 0.0
                    else -> (distOut + dPile / 2.0) / dPile
                }
            }
            VuBeam = maxPileReaction * gridRows * pileShearCount  // one side of a symmetric grid; max reaction (conservative)
            val vcBeam = PHI_SHEAR * 0.17 * sqrt(fpc) * capLength * dCap / 1000.0  // kN (SBC 304 Eq 22.5.5.1, printed p.173)
            beamOk = VuBeam <= vcBeam
            beamShearStress = VuBeam * 1000.0 / (capLength * dCap)  // MPa
            beamShearCapacity = PHI_SHEAR * 0.17 * sqrt(fpc)

            // ── Flexure singly-reinforced limit (SBC 304 / ACI 318-14 Rn method) ──
            val rn = MuNmm / (PHI_FLEXURE * b * dCap * dCap)  // MPa
            val rhoTerm = 2.0 * rn / (0.85 * fpc)
            overReinforced = rhoTerm >= 1.0
            AsRequired = if (overReinforced) b * dCap * 0.04  // only reachable at the 2500 mm cap
            else (0.85 * fpc / input.fy) * (1.0 - sqrt(1.0 - rhoTerm)) * b * dCap
            // SBC 304-CR-18 Table 8.6.1.1 (printed p.61): 0.0020Ag for fy < 420, else
            // max(0.0018*420/fy, 0.0014)Ag; gross thickness. (CAP-MIN-1: was a flat 0.0018 mis-cite.)
            val rhoMinSlab = if (input.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / input.fy, 0.0014)
            AsMin = rhoMinSlab * b * capThickness

            if ((punchOk && beamOk && !overReinforced) || capThickness >= maxCapThickness) break
            capThickness += 50.0
        }
        val AsDesign = max(AsRequired, AsMin)

        // Select bars: first diameter whose required count lands a spacing within 100..300 mm
        var selDia = BAR_DIAMETERS.last()
        var selSpacing = 100
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val nBars = ceil(AsDesign / area).toInt().coerceAtLeast(4)
            val sp = floor(b / nBars).toInt()
            if (sp in 100..300) {
                selDia = dia; selSpacing = sp; break
            }
        }
        val AsProvided = PI * selDia * selDia / 4.0 * (capLength / selSpacing).toInt()

        val flexRebar = RebarDetail(
            bars = (capLength / selSpacing).toInt(),
            diameter = selDia.toInt(),
            spacing = selSpacing,
            area = AsProvided,
            requiredArea = AsRequired,
            ratio = if (AsRequired > 0) AsProvided / AsRequired else 1.0
        )

        // ── Punching reinforcement (if needed) ────────────────────
        val punchRebar = if (!punchOk) {
            val vsReq = max(0.0, VuPunch - vcPunch)
            val studsPerRow = max(4, (bo / 150.0).toInt())
            RebarDetail(
                bars = studsPerRow * 2,
                diameter = 12,
                spacing = 150,
                area = studsPerRow * 2 * PI * 12 * 12 / 4.0,
                requiredArea = vsReq,
                ratio = 1.2
            )
        } else null

        // ── Quantities ────────────────────────────────────────────
        val concreteVolume = capWidth * capLength * capThickness / 1e9  // m³
        val steelWeight = (AsProvided * capWidth / 1e9 + AsProvided * capLength / 1e9) * STEEL_UNIT_WEIGHT  // mm2 x mm / 1e9 = m3

        return PileCapResult(
            capWidth = capWidth,
            capLength = capLength,
            capThickness = capThickness,
            punchingShearOk = punchOk,
            punchingShearStress = punchStress,
            punchingShearCapacity = punchCapacity,
            beamShearOk = beamOk,
            beamShearStress = beamShearStress,
            beamShearCapacity = beamShearCapacity,
            flexuralReinforcement = flexRebar,
            punchingReinforcement = punchRebar,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 4. SETTLEMENT (Meyerhof simplified)
    // ══════════════════════════════════════════════════════════════

    override fun calculateSettlement(input: PileInput): PileSettlementResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileLength", input.pileLength)
        InputGuard.nonNegative("input.axialLoad", input.axialLoad)
        InputGuard.notNull("input.soilType", input.soilType)

        // PILE-AXIAL-1: the formula below is a single-pile settlement formula (Es * D, with the PILE
        // diameter), so it takes the load of ONE pile. It was fed the total cap load, which made the
        // settlement of an n-pile group n times too large.
        val Q = input.axialLoad / input.numberOfPiles  // kN per pile
        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength

        // Modulus of compressibility based on soil type
        val Es = when (input.soilType) {
            SoilType.CLAY -> 15000.0 * input.cu / 100.0  // kPa (correlated with cu)
            SoilType.SAND -> 20000.0 * max(1.0, (input.phi - 25.0) / 15.0)  // kPa
            SoilType.ROCK -> 300000.0  // kPa
            SoilType.MIXED -> 20000.0  // kPa (conservative)
        }

        // Meyerhof simplified: δ = Q / (Es × D) × correction factor
        val immediateSettlement = if (Es > 0 && D > 0) {
            Q / (Es * D) * 0.5 * 1000  // mm
        } else 0.0

        // Consolidation settlement for clay
        val consolidationSettlement = if (input.soilType == SoilType.CLAY) {
            immediateSettlement * 0.3  // empirical multiplier
        } else 0.0

        val totalSettlement = immediateSettlement + consolidationSettlement
        val allowableSettlement = 25.0  // SBC 304 general limit

        return PileSettlementResult(
            immediateSettlement = immediateSettlement,
            consolidationSettlement = consolidationSettlement,
            totalSettlement = totalSettlement,
            allowableSettlement = allowableSettlement,
            isOk = totalSettlement <= allowableSettlement
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 5. GROUP EFFICIENCY (Converse-Labarre)
    // ══════════════════════════════════════════════════════════════

    override fun checkGroupEfficiency(input: PileGroupInput): PileGroupResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.numberOfPiles", input.numberOfPiles.toDouble())

        val n = input.numberOfPiles
        val d = input.pileDiameter / 1000.0  // m
        val s = input.spacing * d             // spacing in m (spacing = xD)

        // Converse-Labarre formula
        val m = ceil(sqrt(n.toDouble())).toInt()
        val angle = atan(s / d)
        val efficiency = 1.0 -
            (m - 1) * (s - d) / (m * s) * angle * 2.0 / PI

        // Individual pile capacity from the user's soil inputs. PILE-GROUP-EFF-1: this was the
        // literal 500.0 kN for every soil, so the group capacity never moved with cu, phi, gamma
        // or the safety factor (El-Leithy, Deep Foundations, p.35-37: Q_all belongs to the single
        // pile in that soil; p.90: load on pile = total load / number of piles).
        val singleCapacity = calculatePileCapacity(
            PileInput(
                pileType = input.pileType,
                pileDiameter = input.pileDiameter,
                pileLength = input.pileLength,
                numberOfPiles = 1,
                spacing = input.spacing,
                axialLoad = 0.0,
                lateralLoad = 0.0,
                momentLoad = 0.0,
                soilType = input.soilType,
                cu = input.cu,
                phi = input.phi,
                gammaSoil = input.gammaSoil,
                safetyFactor = input.safetyFactor
            )
        ).allowableCapacity
        val groupCapacity = efficiency * n * singleCapacity

        // Pattern string
        val rows = ceil(sqrt(n.toDouble())).toInt()
        val cols = ceil(n.toDouble() / rows).toInt()
        val pattern = if (rows == cols) "${rows}×${cols}" else "${rows}×${cols} (${n} piles)"

        return PileGroupResult(
            efficiencyFactor = efficiency.coerceIn(0.5, 1.0),
            groupCapacity = groupCapacity,
            individualCapacity = singleCapacity,
            spacing = s * 1000.0,  // mm
            numberOfPiles = n,
            pattern = pattern
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 6. LATERAL CAPACITY (Broms method)
    // ══════════════════════════════════════════════════════════════

    override fun calculateLateralCapacity(input: PileInput): LateralLoadResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileLength", input.pileLength)
        InputGuard.notNull("input.soilType", input.soilType)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val cu = input.cu                    // kPa
        val gamma = input.gammaSoil          // kN/m³

        // Broms method for cohesive soil (clay)
        val HuClay = if (input.soilType == com.civileg.app.domain.SoilType.CLAY || input.soilType == com.civileg.app.domain.SoilType.MIXED) {
            val momentCapacity = 2.0 * cu * D * D  // kN.m/m
            val depthToFixity = 1.5 * D + sqrt(maxOf(0.0, (1.5 * D).pow(2) + 2.0 * momentCapacity / (9.0 * cu * D)))
            9.0 * cu * D * (depthToFixity + 1.5 * D) / (depthToFixity + 1.5 * D + L).coerceAtLeast(1.0)
        } else 0.0

        // Broms method for cohesionless soil (sand)
        val HuSand = if (input.soilType == com.civileg.app.domain.SoilType.SAND || input.soilType == com.civileg.app.domain.SoilType.MIXED) {
            val phi = input.phi * PI / 180.0
            val Kp = tan(PI / 4 + phi / 2).pow(2)
            val depthToFixitySand = (1.5 * D * Kp).pow(0.5) * (L / D).pow(0.33)
            1.5 * gamma * D * D * Kp * minOf(depthToFixitySand, L * 0.3)
        } else 0.0

        // Rock: very high lateral capacity
        val HuRock = if (input.soilType == com.civileg.app.domain.SoilType.ROCK) {
            3.0 * cu * D  // socket provides fixity
        } else 0.0

        val Hu = maxOf(HuClay, HuSand, HuRock)
        val Ha = Hu / 2.0  // SBC: FS = 2.0 for lateral
        val Mmax = Hu * D * 0.67  // approximate max moment at ~1.3D depth
        val depthToFixity = min(1.5 * D, L * 0.3)
        val deflectionHead = if (Hu > 0) Hu * D * D * D / (8.0 * 25000.0 * PI * (D / 2).pow(4)) * 1000 else 0.0

        return LateralLoadResult(
            ultimateLateralCapacity = Hu,
            allowableLateralCapacity = Ha,
            maxBendingMoment = Mmax,
            depthToFixity = depthToFixity,
            deflectionAtHead = min(deflectionHead, 25.0)  // cap at 25mm for display
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 7. NEGATIVE SKIN FRICTION
    // ══════════════════════════════════════════════════════════════

    override fun calculateNegativeSkinFriction(input: PileInput): Double {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.positive("input.pileLength", input.pileLength)

        if (input.waterTableDepth >= input.pileLength) return 0.0

        val D = input.pileDiameter / 1000.0  // m
        val compressibleDepth = min(input.waterTableDepth, input.pileLength)

        if (compressibleDepth <= 0) return 0.0

        // Negative skin friction in compressible layer above water table
        val gammaEffective = input.gammaSoil - 9.81  // submerged unit weight
        val avgStress = gammaEffective.coerceAtLeast(5.0) * compressibleDepth / 2.0

        // K × tan δ for shaft friction in consolidating layer
        // PILE-NSF-2: El-Leithy, Deep Foundations (2016) p.57: negative skin friction in sand Fs = 0.3 * K_HC * sigma'
        // (K_HC from table 4-6, p.45). Was K = 0.5 with tan(2/3 phi).
        val qf = 0.3 * input.pileType.kHc * avgStress

        return qf * PI * D * compressibleDepth  // kN
    }

    // ══════════════════════════════════════════════════════════════
    // 8. PILE STRUCTURAL REINFORCEMENT
    // ══════════════════════════════════════════════════════════════

    override fun designPileReinforcement(
        input: PileInput,
        axialLoad: Double,
        moment: Double
    ): PileReinforcementResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("input.fcu", input.fcu)
        InputGuard.positive("input.fy", input.fy)
        InputGuard.positive("input.pileDiameter", input.pileDiameter)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.nonNegative("moment", moment)

        val D = input.pileDiameter       // mm
        val cover = input.capConcreteCover  // mm (rebar cover in pile)
        val tieDia = 10.0                // mm
        val d = D - cover - tieDia       // effective depth mm
        val Ag = PI * (D / 2.0).pow(2)   // gross area mm²

        // Factored loads: PileInput loads are service (geotech path compares to ALLOWABLE); factor with LF_LL (Table 5.3.1b upper bound, printed p.32)
        val Pu = axialLoad * LF_LL       // kN
        val Mu = moment * LF_LL          // kN.m
        val fpc = 0.8 * input.fcu        // fc' cylinder from cube input

        // SBC 304: Po = 0.85*fc'*(Ag-As) + fy*As (Eq 22.4.2.2, printed p.172); Pn,max = 0.80*Po tied (Table 22.4.2.1, p.172); φ = 0.65 (Table 21.2.1, p.169)
        val minAs = MIN_REIN_RATIO * Ag  // 0.01*Ag: SBC 304 10.6.1.1 (printed p.78), pile as column
        val maxAs = 0.08 * Ag            // 10.6.1.1 (p.78)

        // Required As from combined axial + moment
        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val leverArm = d * 0.7  // app value, conservative

        var AsRequired = 0.0
        if (MuNmm > 0 && leverArm > 0) {
            AsRequired = max(0.0, (MuNmm - PuN * (d - D / 2.0)) / (PHI_FLEXURE * input.fy * leverArm))
        }

        // Minimum from axial: solve 0.80*0.65*(0.85*fc'*(Ag-As) + fy*As) >= Pu
        val AsMinAxial = max(0.0, (PuN / (0.80 * PHI_COMPRESSION) - 0.85 * fpc * Ag) / (input.fy - 0.85 * fpc))

        AsRequired = maxOf(AsRequired, AsMinAxial, minAs).coerceAtMost(maxAs)

        // ── Select longitudinal bars ──────────────────────────────
        var selDia = 20.0
        var selCount = 6
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val count = ceil(AsRequired / area).toInt().coerceAtLeast(6)
            if (count <= 20 && count >= 4) {
                selDia = dia; selCount = count; break
            }
        }
        val AsProvided = selCount * PI * selDia * selDia / 4
        val ratio = AsProvided / Ag

        // ── Ties design ───────────────────────────────────────────
        val tieSpacing = kotlin.math.min(
            MAX_TIE_SPACING,
            kotlin.math.max(MIN_TIE_SPACING, (16.0 * selDia).toInt().toDouble())
        ).toInt()

        // ── Capacity check ────────────────────────────────────────
        val AsTotal = AsProvided
        val Pn = 0.80 * PHI_COMPRESSION * (
            0.85 * fpc * (Ag - AsTotal) + input.fy * AsTotal
        ) / 1000.0  // kN
        val isSafe = Pn >= Pu

        return PileReinforcementResult(
            longitudinalBars = selCount,
            longitudinalDiameter = selDia.toInt(),
            longitudinalArea = AsProvided,
            requiredLongitudinalArea = AsRequired,
            tiesDiameter = tieDia.toInt(),
            tiesSpacing = tieSpacing,
            isSafe = isSafe,
            ratio = ratio
        )
    }
}