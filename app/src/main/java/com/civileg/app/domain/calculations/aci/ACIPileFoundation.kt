package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.utils.PileCapStatics
import com.civileg.app.domain.*
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import kotlin.math.*

/**
 * ACI 318 Pile Foundation Design Implementation.
 *
 * References:
 *  - ACI 318 Chapter 13: Foundations (deep foundations §13.4)
 *  - ACI 318 §21.2.1: Strength reduction factors (φ flexure 0.9, shear 0.75, tied compression 0.65)
 *  - ACI 318 §22.5: One-way shear (Vc = 0.17·λ·√f'c·b·d)
 *  - ACI 318 §22.6.5: Two-way (punching) shear
 *  - ACI 318 §5.3.1: Load combinations (1.4D, 1.2D+1.6L governing)
 *  - FHWA-NHI-16-009: Driven pile geotechnical methods (alpha/beta)
 *  - Meyerhof (1951, 1956): bearing capacity & settlement
 *  - Broms (1964): lateral load analysis
 *  - Converse-Labarre (1937): group efficiency
 *
 * Key ACI differences from ECP/SBC:
 *  - Uses f'c (cylinder) = 0.8 × fcu (cube) — conversion applied once at entry
 *  - Strength reduction: φ_flexure = 0.9, φ_shear = 0.75, φ_tied = 0.65
 *  - Load factors: 1.2DL + 1.6L governing (also checks 1.4DL)
 *  - Geotechnical alpha/beta methods are soil-mechanics (code-independent) — same as SBC/ECP
 *  - Minimum pile reinforcement per ACI 10.6 (≈1%)
 *
 * ADR-010: كل معامل موثق ببنده. لا حذف — ملف جديد توسعي.
 */
class ACIPileFoundation : PileFoundationDesign {

    companion object {
        // ACI 318 strength reduction factors §21.2.1
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val PHI_TIED = 0.65
        private const val PHI_SPIRAL = 0.75

        // Cube → cylinder conversion (Egyptian/Saudi cube tests → ACI cylinder)
        private const val CUBE_TO_CYLINDER = 0.8

        // ACI 318 §5.3.1 load combinations
        private const val LF_DL_ALONE = 1.4
        private const val LF_DL = 1.2
        private const val LF_LL = 1.6
        /** Assumed bar diameter (mm) separating the two reinforcement layers of a cap. */
        private const val LAYER_OFFSET = 25.0

        // Concrete properties
        private const val CONCRETE_UNIT_WEIGHT = 24.0  // kN/m³ (ACI normal-weight)
        private const val STEEL_UNIT_WEIGHT = 7850.0   // kg/m³
        private const val MIN_REIN_RATIO = 0.01        // 1% min for piles (ACI 10.6)
        private const val MAX_REIN_RATIO = 0.08        // 8% max (ACI 10.6.1)
        private const val MIN_TIE_SPACING = 150.0      // mm
        private const val MAX_TIE_SPACING = 300.0      // mm

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
    }

    // ══════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT
    // ══════════════════════════════════════════════════════════════

    override fun designPile(input: PileInput): PileDesignResult {
        // Rule 1.4: loud failures — validate before any maths
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("safetyFactor", input.effectiveSafetyFactor)
        InputGuard.positive("numberOfPiles", input.numberOfPiles)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.nonNegative("lateralLoad", input.lateralLoad)
        InputGuard.nonNegative("momentLoad", input.momentLoad)

        val warnings = mutableListOf<String>()
        warnings.addAll(com.civileg.app.domain.pileSpacingWarnings(input))  // PILE-SPACING-1: the design reference
        val codeNotes = mutableListOf<String>()

        val fc = input.fcu * CUBE_TO_CYLINDER
        codeNotes.add("ACI 318 Chapter 13: Deep Foundation Design")
        codeNotes.add(CodeReference.ACI.PILE_CAPACITY)
        codeNotes.add("f'c = 0.8 × fcu = %.1f MPa (cylinder) | ${CodeReference.ACI.FOOTING_REINFORCEMENT}".format(fc))
        codeNotes.add("φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_tied = $PHI_TIED (ACI 318 §21.2.1)")
        codeNotes.add("Load combos: 1.2D+1.6L governing, 1.4D checked (ACI 318 §5.3.1)")
        codeNotes.add("Pile Type: ${input.pileType.displayName}, Soil: ${input.soilType.displayName}")
        codeNotes.add("Literature methods (books, not code clauses): clay alpha-method + Nc*cu (Skempton 1951); sand Nq (Berezantzev); lateral Broms (1964); group efficiency Converse-Labarre (1937); elastic settlement estimate with Es=25 MPa and 25 mm limit as app values. Cover = input (SBC 304-CR-18 Table 20.6.1.3.1: 75 mm cast against ground)")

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
            "Group efficiency η = %.2f (Converse-Labarre), group capacity = %.0f kN (%s)",
            groupResult.efficiencyFactor, groupResult.groupCapacity, groupResult.pattern
        ))

        // ── 4. Lateral capacity ───────────────────────────────────
        val lateralResult = calculateLateralCapacity(input)
        val lateralOk = input.lateralLoad <= lateralResult.allowableLateralCapacity
        codeNotes.add(String.format(
            "Lateral (Broms 1964): Hu = %.0f kN, Ha = %.0f kN, M_max = %.1f kN.m (Vu = %.0f kN) → %s",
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
        codeNotes.add(String.format("Pile reinforcement (ACI 10.6): %s", pileReinf.barString))
        if (!pileReinf.isSafe) {
            warnings.add("Pile structural capacity insufficient — increase diameter or reinforcement")
        }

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
            "Pile cap (ACI 13.2/22.6): %.0f × %.0f × %.0f mm, concrete = %.2f m³, steel = %.0f kg",
            capResult.capWidth, capResult.capLength, capResult.capThickness,
            capResult.concreteVolume, capResult.steelWeight
        ))
        if (!capResult.punchingShearOk) warnings.add("Pile cap punching shear FAIL (ACI 22.6.5)")
        if (!capResult.beamShearOk) warnings.add("Pile cap beam shear FAIL (ACI 22.5.5)")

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
        // ACI 318-14 22.6.5 (punching) and 22.5.5 (one-way): cap checks are checks like the rest.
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
        if (!settlement.isOk) warnings.add("Settlement exceeds allowable 25 mm")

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
    // 2. GEOTECHNICAL CAPACITY (soil mechanics — code-independent)
    // ══════════════════════════════════════════════════════════════

    override fun calculatePileCapacity(input: PileInput): PileCapacityResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.positive("safetyFactor", input.effectiveSafetyFactor)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val fs = input.effectiveSafetyFactor

        var Qs = 0.0
        var Qb = 0.0

        when (input.soilType) {
            SoilType.CLAY -> {
                // PILE-GEO-1: the design reference (see BookPileGeotech); no concrete-code method
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.clay(input, D, L)
                Qs = qs; Qb = qb
            }
            SoilType.SAND -> {
                // PILE-GEO-1: the design reference (see BookPileGeotech)
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.sand(input, D, L)
                Qs = qs; Qb = qb
            }
            SoilType.ROCK -> {
                // Rock socket — FHWA §10
                Qs = 0.2 * input.cu * PI * D * input.embedmentDepth
                Qb = input.cu * 5.0 * PI * D * D / 4.0
            }
            SoilType.MIXED -> {
                val clayDepth = L * 0.4
                val sandDepth = L * 0.6
                // ACI-ALPHA-1: the clay part uses the design reference unit adhesion like the CLAY row; the API psi
                // curve that was here is not in the book. The 40/60 clay/sand split, the sand beta term and the Nq
                // end bearing of MIXED are still UNSOURCED app values (open item, delete or source).
                Qs = com.civileg.app.domain.BookPileGeotech.clayUnitAdhesion(input.pileType, input.cu) * PI * D * clayDepth
                val K = calculateKFactor(input.pileType)
                val beta = K * tan(input.phi * PI / 180.0)
                Qs += beta * input.gammaSoil * sandDepth / 2.0 * PI * D * sandDepth
                val Nq = exp(PI * tan(input.phi * PI / 180.0))
                Qb = Nq * input.gammaSoil * L * PI * D * D / 4.0
            }
        }

        // The legacy water-table factor applies only to ROCK and MIXED. CLAY and SAND (the design reference) take the water table
        // through the effective stress, so applying the factor again would count it twice.
        val legacyWaterFactor = input.soilType == SoilType.ROCK || input.soilType == SoilType.MIXED
        // Water table correction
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

    private fun calculateKFactor(pileType: PileType): Double {
        return when (pileType) {
            PileType.DRIVEN -> 1.0
            PileType.BORED -> 0.5
            PileType.CFA -> 0.7
            PileType.MICROPILE -> 0.4
        }
    }

    // ══════════════════════════════════════════════════════════════
    // 3. PILE CAP DESIGN (ACI 318 §13.2 / §22.5 / §22.6)
    // ══════════════════════════════════════════════════════════════

    override fun designPileCap(input: PileCapInput): PileCapResult {
        InputGuard.positive("axialLoad", input.axialLoad.coerceAtLeast(1.0))
        InputGuard.positive("numberOfPiles", input.numberOfPiles)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)

        val n = input.numberOfPiles
        val dPile = input.pileDiameter
        val s = input.pileSpacing

        val colW = input.columnWidth
        val colL = input.columnLength
        // Pile edge distance: detailing assumption (no ACI clause fixes it); not a code value.
        val minOverhang = max(dPile * 0.3, 150.0)

<<<<<<< HEAD
        // Pile positions (x along the cap width, y along the cap length) from the pattern or the standard layout for n.
        val layout = PileCapStatics.layout(n, s, input.pileGroupPattern)
        // Cap edge = pile edge + overhang on every side (never less than the column + overhang for a single pile)
        val capWidth = max(layout.extentX + dPile, colW) + 2 * minOverhang
        val capLength = max(layout.extentY + dPile, colL) + 2 * minOverhang
        val fc = input.fcu * CUBE_TO_CYLINDER  // MPa cylinder

        // PileCapInput loads are service (the geotech path compares them to the ALLOWABLE capacity);
        // factor with 1.6 = upper bound of U = 1.2D + 1.6L (ACI 318-14 5.3.1; the same 1.2D + 1.6L is printed
        // as footnote [1] of SBC 304-CR-18 Table 5.3.1). No D/L split input, so the exact factor (1.2 to 1.6) is not applied.
        val lf = LF_LL
        val pu = input.axialLoad * lf
        // Column eccentricity adds a moment; momentX/Y are moments ABOUT the x/y axes (kN.m, service).
        val mxU = (input.momentX + input.axialLoad * input.eccentricityY) * lf
        val myU = (input.momentY + input.axialLoad * input.eccentricityX) * lf
        val reactions = PileCapStatics.reactions(layout, pu, mxU, myU)
        val notes = mutableListOf<String>()
        layout.note?.let { notes.add(it) }
        notes.add("Loads are service loads factored by $lf, the upper bound of 1.2D + 1.6L (no dead/live split is input)")
        if (PileCapStatics.hasUplift(reactions)) notes.add("A pile reaction is negative (uplift); it is left out of the section moments and shears")
        notes.add("Deep-beam (strut-and-tie) behaviour of a stocky cap is not checked; the beam-shear and flexure checks here assume a slender cap")
        notes.add("Column punching assumes an interior column; pile punching uses the equivalent square of each pile and the cap outline")

        // Section moments at the column faces (ACI 318-14 Table 13.2.7.1); bars along x resist MuX, along y MuY.
        val muX = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.X, colW / 2.0)
        val muY = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0)
        // The direction with the larger moment sits in the lower layer (d); the other layer sits one bar higher.
        val xIsLower = muX >= muY
        // vc = min(0.33, 0.17(1+2/β), 0.083(2+αs·d/bo))·√f'c — interior αs=40
        val beta = max(colW, colL) / min(colW, colL).coerceAtLeast(1.0)
        val vc1 = 0.33 * sqrt(fc)
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * sqrt(fc)
        val m = input.fy / (0.85 * fc)
        val rhoMin = max(0.25 * sqrt(fc) / input.fy, 1.4 / input.fy)
=======
        // Pile grid: rows x cols at square pitch s
        val rows = ceil(sqrt(n.toDouble())).toInt()
        val cols = ceil(n.toDouble() / rows).toInt()
        val capWidth = colW + 2 * minOverhang + (cols - 1) * s
        val capLength = colL + 2 * minOverhang + (rows - 1) * s
        // ACI 318-14 13.4.2.1: overall depth such that the effective depth of the bottom
        // reinforcement is at least 300 mm. dPile/2 + 150 is a starting proportion, not a code value.
        val capThickness = max(300.0 + input.cover + 20.0, dPile * 0.5 + 150.0)

        val dCap = capThickness - input.cover - 20.0
        val fc = input.fcu * CUBE_TO_CYLINDER  // MPa cylinder

        // ── Pile reactions: elastic group, reactions at pile centroids (ACI 13.4.2.2) ──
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

        // ACI 13.4.2.5: fraction of a pile reaction acting on a section, from the position of
        // the pile centre relative to the section (full at dpile/2 outside, zero at dpile/2
        // inside, linear between).
        fun pileFraction(offsetOutside: Double): Double = when {
            offsetOutside >= dPile / 2.0 -> 1.0
            offsetOutside <= -dPile / 2.0 -> 0.0
            else -> (offsetOutside + dPile / 2.0) / dPile
        }

        // ── Punching shear at d/2 from the column face (ACI 22.6.5 min-of-3, interior
        //    alpha_s = 40); demand = reactions outside the perimeter (13.4.2.5) ──
        val b1 = colW + dCap
        val b2 = colL + dCap
        val bo = 2.0 * (b1 + b2)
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
        val punchStress = VuPunch / (bo * dCap).coerceAtLeast(1.0) * 1000.0
        val punchCapacity = PHI_SHEAR * vcPunchStress

        // ── One-way shear at d from the column face (ACI 22.5.5: Vc = 0.17.sqrt(f'c).b.d)
        //    with the 13.4.2.5 centre rule ──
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
        val b = capLength
        val Rn = MuNmm / (PHI_FLEXURE * b * dCap * dCap)
        val m = input.fy / (0.85 * fc)
        val rhoReq = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * m * Rn / input.fy))) / m
        // Min steel: 13.3.1 refers shallow foundations to Ch 7/8; Table 7.6.1.1 (0.0020.Ag for
        // fy<420, else max(0.0018x420/fy, 0.0014).Ag, gross b x h) - not the beam minimum of
        // 9.6.1.2 previously used.
        val rhoMin = if (input.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / input.fy, 0.0014)
        val rho = rhoReq.coerceAtMost(0.025)
        val AsRequired = rho * b * dCap
        val AsMin = rhoMin * b * capThickness
        val AsDesign = max(AsRequired, AsMin)
>>>>>>> origin/master

        // ── CAP-THICK-1: size the thickness for punching, one-way shear and flexure ──
        // Iterate +50 mm until punching (ACI 318-14 Table 22.6.5.2), one-way shear in both directions
        // (Eq 22.5.5.1) and the rho <= 0.025 flexure limit in both directions all pass; capped at 2500 mm,
        // where the checks stay false and the result fails honestly.
        // ACI 318-14 13.4.2.1 (= SBC 304-CR-18 13.4.2.1): the cap's effective depth of bottom reinforcement is
        // at least 300 mm, so start at d = 300.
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
        while (true) {
            dCap = capThickness - input.cover - 20.0

            // ── Punching shear (ACI 22.6.5), full column load, no pile deduction (conservative) ──
            val b1 = colW + dCap
            val b2 = colL + dCap
            bo = 2.0 * (b1 + b2)
            VuPunch = pu
            val vc3 = 0.083 * (2.0 + 40.0 * dCap / bo.coerceAtLeast(1.0)) * sqrt(fc)
            val vcPunchStress = minOf(vc1, vc2, vc3)
            vcPunch = PHI_SHEAR * vcPunchStress * bo * dCap / 1000.0  // kN
            punchOk = VuPunch <= vcPunch
            punchStress = VuPunch / (bo * dCap).coerceAtLeast(1.0) * 1000.0
            punchCapacity = PHI_SHEAR * vcPunchStress

            // ── One-way (beam) shear at d from each column face (ACI 22.5.5, 13.4.2.5 pile fractions) ──
            val vuX = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.X, colW / 2.0 + dCap, dPile)
            val vuY = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0 + dCap, dPile)
            val stressX = vuX / (capLength * dCap) * 1000.0
            val stressY = vuY / (capWidth * dCap) * 1000.0
            beamShearStress = max(stressX, stressY)
            beamShearCapacity = PHI_SHEAR * 0.17 * sqrt(fc)
            beamOk = beamShearStress <= beamShearCapacity

            // ── Pile punching: governing pile through the cap, section d/2 from the pile (ACI 22.6.4.1), same stress limits ──
            pilePunch = PileCapStatics.pilePunching(layout, reactions, dPile, dCap, capWidth, capLength) { perim, sides ->
                val beta1 = 1.0  // equivalent square pile
                val alphaS = when (sides) { 0 -> 40.0; 1 -> 30.0; else -> 20.0 }
                PHI_SHEAR * minOf(0.33, 0.17 * (1.0 + 2.0 / beta1), 0.083 * (2.0 + alphaS * dCap / perim)) * sqrt(fc)
            }
            val pileOk = pilePunch?.ok ?: true

            // ── Flexure (ACI Rn-ρ, φ=0.9), each direction over the full cap dimension across it ──
            fun flex(mu: Double, b: Double, d: Double): Triple<Double, Double, Boolean> {
                val rn = mu * 1e6 / (PHI_FLEXURE * b * d * d)
                val rhoReq = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * m * rn / input.fy))) / m
                val over = rhoReq > 0.025
                val rho = max(rhoReq, rhoMin).coerceAtMost(0.025)  // the clamp is only reachable at the 2500 mm cap
                return Triple(rho * b * d, rhoMin * b * d, over)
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

        // Bar selection must PROVIDE at least AsDesign (AUDIT 2026-11-21): a diameter is accepted only
        // if its provided area meets the requirement.
        fun selectBars(asReq: Double, asMin: Double, b: Double): RebarDetail {
            val asDesign = max(asReq, asMin)
            var selDia = BAR_DIAMETERS.last()
            var selSpacing = 100
            for (dia in BAR_DIAMETERS) {
                val area = PI * dia * dia / 4
                val nBars = ceil(asDesign / area).toInt().coerceAtLeast(4)
                val sp = floor(b / nBars).toInt().coerceAtLeast(100)
                val provided = area * (b / sp).toInt()
                if (sp <= 300 && provided >= asDesign) {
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

        val concreteVolume = capWidth * capLength * capThickness / 1e9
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
        // PILE-AXIAL-1: single-pile settlement formula (Es * D, with the PILE diameter), so it takes the
        // load of ONE pile. It was fed the total cap load, which made an n-pile group's settlement n times
        // too large.
        val Q = input.axialLoad / input.numberOfPiles
        val D = input.pileDiameter / 1000.0
        val L = input.pileLength

        val Es = when (input.soilType) {
            SoilType.CLAY -> 15000.0 * input.cu / 100.0
            SoilType.SAND -> 20000.0 * max(1.0, (input.phi - 25.0) / 15.0)
            SoilType.ROCK -> 300000.0
            SoilType.MIXED -> 20000.0
        }

        val immediateSettlement = if (Es > 0 && D > 0) {
            Q / (Es * D) * 0.5 * 1000
        } else 0.0

        val consolidationSettlement = if (input.soilType == SoilType.CLAY) {
            immediateSettlement * 0.3
        } else 0.0

        val totalSettlement = immediateSettlement + consolidationSettlement
        val allowableSettlement = 25.0  // ACI 318 performance limit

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
        val n = input.numberOfPiles
        val d = input.pileDiameter / 1000.0
        val s = input.spacing * d

        // Standard Converse-Labarre (design decision 2026-11-21: replace the
        // engine variant that used atan(s/d) and dropped the (n-1)*m term):
        //   eta = 1 - theta * ((m-1)*ncols + (ncols-1)*m) / (90 * m * ncols)
        //   theta = atan(d/s) in DEGREES, m rows x ncols piles.
        val m = ceil(sqrt(n.toDouble())).toInt()
        val ncols = ceil(n.toDouble() / m).toInt()
        val thetaDeg = atan(d / s.coerceAtLeast(0.01)) * 180.0 / PI
        val efficiency = 1.0 - thetaDeg * ((m - 1) * ncols + (ncols - 1) * m) / (90.0 * m * ncols)

        // PILE-GROUP-EFF-1: the literal 500.0 kN default is replaced by the single-pile allowable
        // capacity from the user's own soil inputs (the design reference).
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

        val rows = ceil(sqrt(n.toDouble())).toInt()
        val cols = ceil(n.toDouble() / rows).toInt()
        val pattern = if (rows == cols) "${rows}×${cols}" else "${rows}×${cols} (${n} piles)"

        return PileGroupResult(
            efficiencyFactor = efficiency.coerceIn(0.5, 1.0),
            groupCapacity = groupCapacity,
            individualCapacity = singleCapacity,
            spacing = s * 1000.0,
            numberOfPiles = n,
            pattern = pattern
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 6. LATERAL CAPACITY (Broms 1964)
    // ══════════════════════════════════════════════════════════════

    override fun calculateLateralCapacity(input: PileInput): LateralLoadResult {
        val D = input.pileDiameter / 1000.0
        val L = input.pileLength
        val cu = input.cu
        val gamma = input.gammaSoil

        val HuClay = if (input.soilType == SoilType.CLAY || input.soilType == SoilType.MIXED) {
            val momentCapacity = 2.0 * cu * D * D
            val depthToFixity = 1.5 * D + sqrt(maxOf(0.0, (1.5 * D).pow(2) + 2.0 * momentCapacity / (9.0 * cu * D).coerceAtLeast(0.01)))
            9.0 * cu * D * (depthToFixity + 1.5 * D) / (depthToFixity + 1.5 * D + L).coerceAtLeast(1.0)
        } else 0.0

        val HuSand = if (input.soilType == SoilType.SAND || input.soilType == SoilType.MIXED) {
            val phi = input.phi * PI / 180.0
            val Kp = tan(PI / 4 + phi / 2).pow(2)
            val depthToFixitySand = (1.5 * D * Kp).pow(0.5) * (L / D.coerceAtLeast(0.01)).pow(0.33)
            1.5 * gamma * D * D * Kp * minOf(depthToFixitySand, L * 0.3)
        } else 0.0

        val HuRock = if (input.soilType == SoilType.ROCK) {
            3.0 * cu * D
        } else 0.0

        val Hu = maxOf(HuClay, HuSand, HuRock)
        val Ha = Hu / 2.0  // ACI: FS = 2.0 for lateral (service)
        val Mmax = Hu * D * 0.67
        val depthToFixity = min(1.5 * D, L * 0.3)
        val deflectionHead = if (Hu > 0) Hu * D * D * D / (8.0 * 25000.0 * PI * (D / 2).pow(4).coerceAtLeast(1e-9)) * 1000 else 0.0

        return LateralLoadResult(
            ultimateLateralCapacity = Hu,
            allowableLateralCapacity = Ha,
            maxBendingMoment = Mmax,
            depthToFixity = depthToFixity,
            deflectionAtHead = min(deflectionHead, 25.0)
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 7. NEGATIVE SKIN FRICTION
    // ══════════════════════════════════════════════════════════════

    override fun calculateNegativeSkinFriction(input: PileInput): Double {
        if (input.waterTableDepth >= input.pileLength) return 0.0

        val D = input.pileDiameter / 1000.0
        val compressibleDepth = min(input.waterTableDepth, input.pileLength)

        if (compressibleDepth <= 0) return 0.0

        val gammaEffective = (input.gammaSoil - 9.81).coerceAtLeast(5.0)
        val avgStress = gammaEffective * compressibleDepth / 2.0

        // PILE-NSF-2: the design reference: negative skin friction in sand Fs = 0.3 * K_HC * sigma'
        // (K_HC from table 4-6). Was K = 0.5 with tan(2/3 phi).
        val qf = 0.3 * input.pileType.kHc * avgStress

        return qf * PI * D * compressibleDepth
    }

    // ══════════════════════════════════════════════════════════════
    // 8. PILE STRUCTURAL REINFORCEMENT (ACI 10.6 / Ch.13)
    // ══════════════════════════════════════════════════════════════

    override fun designPileReinforcement(
        input: PileInput,
        axialLoad: Double,
        moment: Double
    ): PileReinforcementResult {
        val D = input.pileDiameter
        val cover = input.capConcreteCover
        val tieDia = 10.0
        val Ag = PI * (D / 2.0).pow(2)

        val fc = input.fcu * CUBE_TO_CYLINDER
        // Factored loads — governing of 1.2D+1.6L and 1.4D (use max envelope)
        val Pu = max(axialLoad * LF_DL_ALONE, axialLoad * LF_DL)
        val Mu = max(moment * LF_DL_ALONE, moment * LF_DL)

        val minAs = MIN_REIN_RATIO * Ag
        val maxAs = MAX_REIN_RATIO * Ag

        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val d = (D - cover - tieDia).coerceAtLeast(D * 0.5)
        val leverArm = d * 0.7

        var AsRequired = 0.0
        if (MuNmm > 0 && leverArm > 0) {
            AsRequired = max(0.0, (MuNmm - PuN * (d - D / 2.0)) / (PHI_FLEXURE * input.fy * leverArm))
        }

        // Axial: φPn = φ[0.85·f'c·(Ag−As) + fy·As] (ACI 22.4.2, tied φ=0.65)
        val AsMinAxial = if (fc > 0) {
            max(0.0, (PuN / PHI_TIED - 0.85 * fc * Ag) / (input.fy - 0.85 * fc).coerceAtLeast(1.0))
        } else minAs

        AsRequired = maxOf(AsRequired, AsMinAxial, minAs).coerceAtMost(maxAs)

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
        val ratio = AsProvided / Ag.coerceAtLeast(1.0)

        val tieSpacing = min(
            MAX_TIE_SPACING,
            max(MIN_TIE_SPACING, (16.0 * selDia))
        ).toInt()

        val Pn = PHI_TIED * (0.85 * fc * (Ag - AsProvided) + input.fy * AsProvided) / 1000.0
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
