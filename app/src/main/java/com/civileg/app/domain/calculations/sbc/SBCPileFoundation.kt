package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.utils.PileCapStatics
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.base.*
import kotlin.math.*

/**
 * SBC 304 Pile Foundation Design Implementation
 *
 * References:
 *  - geotechnical method, no SBC 304 clause supplied: Deep foundations (piles)
 *  - Load factors: SBC 304-CR-18 Table 5.3.1, 1.4D + 1.7L; service load x 1.7 = upper bound (no D/L split input)
 *  - Material safety factors (SBC clause not verified here) (γc = 1.5, γs = 1.15)
 *
 * Key SBC differences from ACI 318:
 *  - Geotechnical: uses fcu directly (cube strength) for bearing capacity
 *  - Structural: uses f'c = 0.8×fcu for reinforcement design (ACI-compatible)
 *  - Material partial safety factors: γc = 1.5, γs = 1.15
 *  - Strength reduction factors: φ_flexure = 0.9, φ_shear = 0.75
 *  - Load factors: 1.4D + 1.7L (Table 5.3.1b, printed)
 *
 * Geotechnical capacity:
 *  - Clay: Alpha method (α varies with cu and pile type)
 *  - Sand: Beta method (K × tan φ)
 *  - Rock: Socket capacity (5 × cu × tip area)
 *
 * Structural design:
 *  - Pile as short column under axial + lateral loads
 *  - φ = 0.65 compression (tied), 0.9 flexure, 0.75 shear (SBC 304 Table 21.2.1)
 *  - Minimum reinforcement: 1% of gross area (SBC 304 10.6.1.1)
 */
class SBCPileFoundation : PileFoundationDesign {

    companion object {
<<<<<<< HEAD
        // SBC 304 has NO gamma_c/gamma_s material factors (ACI 318-14 format): nominal strengths + phi factors.
        // f'c (cylinder) = 0.8 * fcu (cube).
=======
        // SBC 304 material safety factors
>>>>>>> origin/master

        // SBC 304 strength reduction factors
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val PHI_COMPRESSION = 0.65

        // Load factors
        private const val LF_DL = 1.4
        // PILE-LF-1: SBC 304-CR-18 Table 5.3.1: (a) U = 1.4D, (b) U = 1.4D + 1.7L + 0.5(Lr or R).
        // PileInput has no D/L split, so the service load is factored with 1.7, the upper bound of (b) (all load live).
        // The footnote [1] case 1.2D + 1.6L (special inspection approved) is not offered: no input for it.
        private const val LF_LL = 1.7
        /** Assumed bar diameter (mm) separating the two reinforcement layers of a cap. */
        private const val LAYER_OFFSET = 25.0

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
        warnings.addAll(com.civileg.app.domain.pileSpacingWarnings(input))  // PILE-SPACING-1: the design reference
        val codeNotes = mutableListOf<String>()

        codeNotes.add(CodeReference.SBC.PILE_CAPACITY)
        codeNotes.add("Pile foundation design: geotechnical rows are estimates (no SBC 304 geotechnical clause supplied)")
        codeNotes.add("Pile Type: ${input.pileType.displayName}, Soil: ${input.soilType.displayName}")
<<<<<<< HEAD
        codeNotes.add("Literature methods (books, not code clauses): clay alpha-method + Nc*cu (Skempton 1951); sand Nq (Berezantzev); lateral Broms (1964); group efficiency Converse-Labarre (1937); elastic settlement estimate with Es=25 MPa and 25 mm limit as app values. Cover = input (SBC 304-CR-18 Table 20.6.1.3.1: 75 mm cast against ground)")
        codeNotes.add("φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_comp = $PHI_COMPRESSION (SBC 304 Table 21.2.1); fc' = 0.8*fcu; service loads factored with $LF_LL = upper bound of U = 1.4D + 1.7L (SBC 304-CR-18 Table 5.3.1b, printed; no D/L split input, special-inspection 1.2D + 1.6L not applied)")
=======
        codeNotes.add("SBC 304 Table 21.2.1 (printed p.169): φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_tied = $PHI_COMPRESSION - SBC 304 has no γc/γs material factors")
>>>>>>> origin/master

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
        // PILE-CONC-1: the design reference, Qall(pile) = A_pile x F_co, F_co 4.0 N/mm2 (lower bound of 4.0 to 5.0)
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
        // Cap punching (SBC 304 Table 22.6.5.2, printed) and one-way shear (Eq 22.5.5.1, printed)
        // are checks like the rest: a failing cap cannot sit under a passing status.
        val overallSafe = axialOk && lateralOk && settlement.isOk && (capLoadNA || pileReinf.isSafe) &&
            (capLoadNA || (capResult.punchingShearOk && capResult.beamShearOk)) && concreteUtil <= 1.0

        if (capNotAssessed) warnings.add(com.civileg.app.domain.PILE_CAPACITY_NOT_ASSESSED_NOTE)
        if (!axialOk) warnings.add(String.format(
            "Pile axial %.0f kN per pile (load %.0f + dragload %.0f) > allowable %.0f kN per pile",
            axialDemandPerPile, loadPerPile, negSkinFriction, allowablePerPile
        ))
        codeNotes.add(String.format(java.util.Locale.US,
            "Utilisation %.3f (demand/capacity, one pile): governing check %s; design axial %.1f kN = load %.1f + dragload %.1f kN per pile",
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
                // PILE-GEO-1: the design reference (see BookPileGeotech); no concrete-code method
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.clay(input, D, L)
                Qs = qs; Qb = qb
            }
            com.civileg.app.domain.SoilType.SAND -> {
                // PILE-GEO-1: the design reference (see BookPileGeotech)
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

        // The legacy water-table factor applies only to ROCK and MIXED. CLAY and SAND (the design reference) take the water table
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

        // ── Cap dimensions from the real pile positions ──
        val colW = input.columnWidth
        val colL = input.columnLength
<<<<<<< HEAD
        val minOverhang = max(dPile * 0.3, 150.0)  // SBC 304 min overhang
        val layout = PileCapStatics.layout(n, s, input.pileGroupPattern)
        // Cap edge = pile edge + overhang on every side (never less than the column + overhang for a single pile)
        val capWidth = max(layout.extentX + dPile, colW) + 2 * minOverhang
        val capLength = max(layout.extentY + dPile, colL) + 2 * minOverhang
        val fpc = 0.8 * input.fcu  // fc' cylinder from cube input (SBC 304 uses fc')
        // PileInput loads are service (the geotechnical path compares them to the ALLOWABLE capacity); factor them here.
        val lf = LF_LL  // 1.7 = upper bound of 1.4D + 1.7L, SBC 304-CR-18 Table 5.3.1b printed (unknown D/L split)
        val puTotal = input.axialLoad * lf

        // ── Pile reactions: R = P/n + Mx*y/Sum(y^2) + My*x/Sum(x^2); momentX/Y are moments ABOUT the x/y axes ──
        val mxU = (input.momentX + input.axialLoad * input.eccentricityY) * lf
        val myU = (input.momentY + input.axialLoad * input.eccentricityX) * lf
        val reactions = PileCapStatics.reactions(layout, puTotal, mxU, myU)
        val notes = mutableListOf<String>()
        layout.note?.let { notes.add(it) }
        notes.add("Loads are service loads factored by $lf, the upper bound of 1.4D + 1.7L (no dead/live split is input)")
        if (PileCapStatics.hasUplift(reactions)) notes.add("A pile reaction is negative (uplift); it is left out of the section moments and shears")
        notes.add("Deep-beam (strut-and-tie) behaviour of a stocky cap is not checked; the beam-shear and flexure checks here assume a slender cap")
        notes.add("Column punching assumes an interior column; pile punching uses the equivalent square of each pile and the cap outline")

        // Section moments at the column faces; bars along x resist MuX, along y MuY (kN.m).
        val muX = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.X, colW / 2.0)
        val muY = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0)
        val xIsLower = muX >= muY  // the larger-moment direction sits in the lower layer
        val beta = max(colW, colL) / min(colW, colL)

        // ── CAP-THICK-1: size the thickness for punching, one-way shear and flexure ──
        // Iterate +50 mm until punching (SBC 304 Table 22.6.5.2, printed), one-way shear (Eq 22.5.5.1,
        // printed) in both directions and the flexure singly-reinforced limit in both directions pass;
        // capped at 2500 mm, where the checks stay false and the result fails honestly.
        // SBC 304-CR-18 13.4.2.1: the cap's effective depth of bottom reinforcement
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
        var overReinforced = false
        var pilePunch: PileCapStatics.PilePunch? = null
        var asReqX = 0.0
        var asReqY = 0.0
        var asMinX = 0.0
        var asMinY = 0.0
        // SBC 304-CR-18 Table 8.6.1.1: 0.0020Ag for fy < 420, else max(0.0018*420/fy, 0.0014)Ag; gross thickness.
        val rhoMinSlab = if (input.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / input.fy, 0.0014)
        while (true) {
            dCap = capThickness - input.cover - 20.0  // effective depth (assume 20mm bar)

            // ── Punching shear check (at column face + d/2), full column load, no pile deduction (conservative) ──
            val b1 = colW + dCap
            val b2 = colL + dCap
            bo = 2.0 * (b1 + b2)
            VuPunch = puTotal
            // SBC 304 Table 22.6.5.2: vc = min of 0.33, 0.17(1+2/beta), 0.083(2+as*d/bo), all *sqrt(fc'); as=40 interior (22.6.5.3)
            val vcStress = PHI_SHEAR * minOf(0.33, 0.17 * (1 + 2.0 / beta), 0.083 * (2 + 40.0 * dCap / bo)) * sqrt(fpc)
            vcPunch = vcStress * bo * dCap / 1000.0  // kN
            punchOk = VuPunch <= vcPunch
            punchStress = VuPunch * 1000.0 / (bo * dCap)  // MPa
            punchCapacity = vcStress  // MPa

            // ── One-way (beam) shear at d from each column face (SBC 304-CR-18 13.4.2.5 pile fractions, Eq 22.5.5.1) ──
            val vuX = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.X, colW / 2.0 + dCap, dPile)
            val vuY = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0 + dCap, dPile)
            beamShearStress = max(vuX * 1000.0 / (capLength * dCap), vuY * 1000.0 / (capWidth * dCap))  // MPa
            beamShearCapacity = PHI_SHEAR * 0.17 * sqrt(fpc)
            beamOk = beamShearStress <= beamShearCapacity

            // ── Pile punching: governing pile through the cap, section d/2 from the pile (ACI 22.6.4.1), same stress limits ──
            pilePunch = PileCapStatics.pilePunching(layout, reactions, dPile, dCap, capWidth, capLength) { perim, sides ->
                val beta1 = 1.0  // equivalent square pile
                val alphaS = when (sides) { 0 -> 40.0; 1 -> 30.0; else -> 20.0 }
                PHI_SHEAR * minOf(0.33, 0.17 * (1.0 + 2.0 / beta1), 0.083 * (2.0 + alphaS * dCap / perim)) * sqrt(fpc)
=======
        // Pile edge distance: detailing assumption (no SBC clause fixes it); not a code value.
        val minOverhang = max(dPile * 0.3, 150.0)

        // Pile grid: rows x cols at square pitch s
        val rows = ceil(sqrt(n.toDouble())).toInt()
        val cols = ceil(n.toDouble() / rows).toInt()
        val capWidth = colW + 2 * minOverhang + (cols - 1) * s
        val capLength = colL + 2 * minOverhang + (rows - 1) * s
        // 13.4.2.1 (printed p.97): overall depth such that the effective depth of the bottom
        // reinforcement is at least 300 mm. dPile/2 + 150 is a starting proportion, not a code value.
        val capThickness = max(300.0 + input.cover + 20.0, dPile * 0.5 + 150.0)

        val dCap = capThickness - input.cover - 20.0  // effective depth (assume 20mm bar)
        // SBC 304 is f'c-based (cylinder), same basis as ACI 318: f'c = 0.8 x cube strength.
        // No gamma_c/gamma_s in SBC: design strength uses phi factors (Table 21.2.1, printed p.169).
        val fc = input.fcu * 0.8

        // ── Pile reactions: elastic group, reactions at pile centroids (13.4.2.2, printed p.97) ──
        val xStations = (0 until cols).map { (it - (cols - 1) / 2.0) * s }
        val yStations = (0 until rows).map { (it - (rows - 1) / 2.0) * s }
        val sumX2 = rows * xStations.sumOf { it * it }
        val sumY2 = cols * yStations.sumOf { it * it }
        val xMax = xStations.maxOrNull()?.let { abs(it) } ?: 0.0
        val yMax = yStations.maxOrNull()?.let { abs(it) } ?: 0.0
        // Governing (corner) pile reaction, kN; applied to the whole outer line (conservative)
        val rCorner = input.axialLoad / n +
            (if (sumX2 > 0) abs(input.momentY) * 1e3 * xMax / sumX2 else 0.0) +
            (if (sumY2 > 0) abs(input.momentX) * 1e3 * yMax / sumY2 else 0.0)

        // 13.4.2.5 (printed p.97): fraction of a pile reaction acting on a section, from the
        // position of the pile centre relative to the section (full at dpile/2 outside, zero at
        // dpile/2 inside, linear between).
        fun pileFraction(offsetOutside: Double): Double = when {
            offsetOutside >= dPile / 2.0 -> 1.0
            offsetOutside <= -dPile / 2.0 -> 0.0
            else -> (offsetOutside + dPile / 2.0) / dPile
        }

        // ── Punching shear at d/2 from the column face (22.6.5.2 min-of-3, printed p.183;
        //    interior column alpha_s = 40 per 22.6.5.3) ──
        val b1 = colW + dCap
        val b2 = colL + dCap
        val bo = 2.0 * (b1 + b2)
        // Demand = pile reactions outside the punching perimeter (piles inside carry no shear
        // on the section, 13.4.2.5); piles are normally fully outside.
        val punchPileCount = xStations.sumOf { xk ->
            rows * pileFraction(abs(xk) - colW / 2.0 - dCap / 2.0)
        }
        val VuPunch = rCorner * punchPileCount
        val beta = max(colW, colL) / min(colW, colL).coerceAtLeast(1.0)
        val vc1 = 0.33 * sqrt(fc)
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * sqrt(fc)
        val vc3 = 0.083 * (2.0 + 40.0 * dCap / bo.coerceAtLeast(1.0)) * sqrt(fc)
        val vcPunchStress = minOf(vc1, vc2, vc3)
        val vcPunch = PHI_SHEAR * vcPunchStress * bo * dCap / 1000.0  // kN
        val punchOk = VuPunch <= vcPunch
        val punchStress = VuPunch / (bo * dCap).coerceAtLeast(1.0) * 1000.0  // MPa
        val punchCapacity = PHI_SHEAR * vcPunchStress

        // ── One-way shear at d from the column face (22.5.5.1, printed p.174) with the
        //    13.4.2.5 centre rule ──
        val shearPileCount = xStations.filter { it > 0.0 }.sumOf { xk ->
            rows * pileFraction(xk - colW / 2.0 - dCap)
        }
        val VuBeam = rCorner * shearPileCount
        val vcBeam = PHI_SHEAR * 0.17 * sqrt(fc) * capLength * dCap / 1000.0  // kN
        val beamOk = VuBeam <= vcBeam
        val beamShearStress = VuBeam / (capLength * dCap).coerceAtLeast(1.0) * 1000.0
        val beamShearCapacity = PHI_SHEAR * 0.17 * sqrt(fc)

        // ── Flexure at the column face: the FULL pile line beyond the section, reactions at
        //    centroids (13.4.2.2) - the previous Mu = one pile x arm under-designed the steel ──
        val armMm = xStations.filter { it > colW / 2.0 }.maxOrNull()?.let { it - colW / 2.0 } ?: 0.0
        val pilesBeyondSection = rows * xStations.count { it > colW / 2.0 }
        val Mu = rCorner * pilesBeyondSection * armMm / 1000.0  // kN.m over the full cap width
        val MuNmm = Mu * 1e6
        val b = capLength  // mm

        // Rn-rho method with phi = 0.9 (Table 21.2.1); f'c cylinder basis
        val Rn = MuNmm / (PHI_FLEXURE * b * dCap * dCap)
        val mRatio = input.fy / (0.85 * fc)
        val rhoReq = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * mRatio * Rn / input.fy))) / mRatio
        // Min steel: 13.3.1 (printed p.95) refers shallow foundations to Ch 7/8; Table 7.6.1.1
        // (printed p.47): 0.0020.Ag for fy<420, else max(0.0018x420/fy, 0.0014).Ag, gross b x h.
        val rhoMin = if (input.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / input.fy, 0.0014)
        val AsMin = rhoMin * b * capThickness
        val AsRequired = max(rhoReq.coerceAtMost(0.025) * b * dCap, AsMin)
        val AsDesign = AsRequired

        // Bar selection must PROVIDE at least AsDesign (same fix as the ACI twin): a diameter is
        // accepted only if the delivered area at the coerced spacing meets the requirement.
        var selDia = BAR_DIAMETERS.last()
        var selSpacing = 100
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val nBars = ceil(AsDesign / area).toInt().coerceAtLeast(4)
            val sp = floor(b / nBars).toInt().coerceAtLeast(100)
            val provided = area * (b / sp).toInt()
            if (sp <= 300 && provided >= AsDesign) {
                selDia = dia; selSpacing = sp; break
>>>>>>> origin/master
            }
            val pileOk = pilePunch?.ok ?: true

            // ── Flexure singly-reinforced limit (SBC 304 / ACI 318-14 Rn method) ──
            fun flex(mu: Double, b: Double, d: Double): Triple<Double, Double, Boolean> {
                val rn = mu * 1e6 / (PHI_FLEXURE * b * d * d)  // MPa
                val rhoTerm = 2.0 * rn / (0.85 * fpc)
                val over = rhoTerm >= 1.0
                val asReq = if (over) b * d * 0.04  // only reachable at the 2500 mm cap
                else (0.85 * fpc / input.fy) * (1.0 - sqrt(1.0 - rhoTerm)) * b * d
                return Triple(asReq, rhoMinSlab * b * capThickness, over)
            }
            val dX = if (xIsLower) dCap else dCap - LAYER_OFFSET
            val dY = if (xIsLower) dCap - LAYER_OFFSET else dCap
            val fx = flex(muX, capLength, dX)
            val fy = flex(muY, capWidth, dY)
            asReqX = fx.first; asMinX = fx.second
            asReqY = fy.first; asMinY = fy.second
            overReinforced = fx.third || fy.third

            if ((punchOk && beamOk && pileOk && !overReinforced) || capThickness >= maxCapThickness) break
            capThickness += 50.0
        }

        // Select bars: first diameter whose required count lands a spacing within 100..300 mm
        fun selectBars(asReq: Double, asMin: Double, b: Double): RebarDetail {
            val asDesign = max(asReq, asMin)
            var selDia = BAR_DIAMETERS.last()
            var selSpacing = 100
            for (dia in BAR_DIAMETERS) {
                val area = PI * dia * dia / 4
                val nBars = ceil(asDesign / area).toInt().coerceAtLeast(4)
                val sp = floor(b / nBars).toInt()
                if (sp in 100..300) {
                    selDia = dia; selSpacing = sp; break
                }
            }
            val bars = (b / selSpacing).toInt()
            val asProv = PI * selDia * selDia / 4.0 * bars
            return RebarDetail(
                bars = bars, diameter = selDia.toInt(), spacing = selSpacing,
                area = asProv, requiredArea = asReq,
                ratio = if (asReq > 0) asProv / asReq else 1.0
            )
        }
        val barsX = selectBars(asReqX, asMinX, capLength)
        val barsY = selectBars(asReqY, asMinY, capWidth)
        val flexRebar = if (barsX.requiredArea >= barsY.requiredArea) barsX else barsY
        notes.add("Second reinforcement layer assumed ${LAYER_OFFSET.toInt()} mm above the first (bar diameter not known before selection)")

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
        val steelWeight = (barsX.area * capWidth / 1e9 + barsY.area * capLength / 1e9) * STEEL_UNIT_WEIGHT  // mm2 x mm / 1e9 = m3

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
            steelWeight = steelWeight,
            reinforcementAlongX = barsX,
            reinforcementAlongY = barsY,
            notes = notes,
            pilePunchingOk = pilePunch?.ok ?: true,
            pilePunchingStress = pilePunch?.stressMpa ?: 0.0,
            pilePunchingCapacity = pilePunch?.capacityMpa ?: 0.0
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
        // or the safety factor (the design reference: Q_all belongs to the single
        // pile in that soil: load on pile = total load / number of piles).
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
        // PILE-NSF-2: the design reference: negative skin friction in sand Fs = 0.3 * K_HC * sigma'
        // (K_HC from table 4-6). Was K = 0.5 with tan(2/3 phi).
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

        // Factored loads: PileInput loads are service (geotech path compares to ALLOWABLE); factor with LF_LL (Table 5.3.1b upper bound, printed)
        val Pu = axialLoad * LF_LL       // kN
        val Mu = moment * LF_LL          // kN.m
        val fpc = 0.8 * input.fcu        // fc' cylinder from cube input

<<<<<<< HEAD
        // SBC 304: Po = 0.85*fc'*(Ag-As) + fy*As (Eq 22.4.2.2, printed); Pn,max = 0.80*Po tied (Table 22.4.2.1); φ = 0.65 (Table 21.2.1)
        val minAs = MIN_REIN_RATIO * Ag  // 0.01*Ag: SBC 304 10.6.1.1, pile as column
        val maxAs = 0.08 * Ag            // 10.6.1.1
=======
        // SBC 304 = ACI 318-14 format: no gamma_c/gamma_s. Eq 22.4.2.2 (printed pp.172-173):
        // Po = 0.85.f'c.(Ag - As) + fy.As with cylinder f'c = 0.8.fcu; steel at fy under phi.
        val fcDesign = 0.85 * 0.8 * input.fcu  // MPa - Whitney block stress 0.85.f'c
        val fsDesign = input.fy                // MPa

        // ── Axial capacity check ──────────────────────────────────
        // φPn = φ[0.67×fcu/γc × (Ag - As) + fy/γs × As]
        val minAs = MIN_REIN_RATIO * Ag
        val maxAs = 0.08 * Ag
>>>>>>> origin/master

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