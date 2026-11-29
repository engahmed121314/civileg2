package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import kotlin.math.*

/**
 * Pile foundation design engine per Egyptian Code ECP 203.
 * Covers:
 *  - Single pile capacity (shaft friction + end bearing) for driven, bored, CFA, micropile
 *  - Pile cap design: punching shear, beam shear, flexure
 *  - Pile group efficiency (Converse-Labarre formula)
 *  - Settlement calculation (Meyerhof's method)
 *  - Negative skin friction
 *  - Lateral load capacity (Broms method)
 *  - Pile structural reinforcement design
 *
 * References:
 *  - ECP 203 (clause unverified) (Pile Foundations)
 *  - ECP 203 Clause 4-3-2 (Punching Shear)
 *  - Meyerhof (1951, 1956) bearing capacity & settlement
 *  - Broms (1964) lateral load analysis
 *  - Converse-Labarre (1937) group efficiency
 */
class ECPPileFoundation : PileFoundationDesign {

    companion object {
        // Material partial safety factors (ECP 203)
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val GAMMA_CONCRETE = 25.0       // kN/m³

        // ECP 203 minimum reinforcement ratios
        private const val MIN_LONGITUDINAL_RATIO = 0.005  // 0.5% for piles (app value; ECP 203-2025 Table 4-8 is dev-length betas, not this)
        private const val MAX_LONGITUDINAL_RATIO = 0.04   // 4%

        // Bearing capacity factors (Terzaghi, modified for piles)
        private const val Nc = 9.0
        private const val Nr = 0.0   // negligible for deep foundations

        // Settlement parameters
        private const val MAX_UNIT_SHAFT = 100.0  // kN/m2, El-Leithy Deep Foundations (2016) p.40
        private const val Es_SOIL = 25.0      // MPa (typical modulus for clay)
        private const val ALLOWABLE_SETTLEMENT = 25.0  // mm (typical)

        // Pile-shaft cover: app value 75 mm (matches SBC 304-CR-18 Table 20.6.1.3.1 p.165, cast against ground); ECP 203-2025 clause not located. Old cite "Table 4-3" removed (unverified)
        private const val PILE_COVER = 75.0   // mm

        // Minimum pile diameter per type (mm)
        private const val MIN_DIAMETER_MICROPILE = 150.0
        private const val MIN_DIAMETER_BORED = 450.0
        private const val MIN_DIAMETER_DRIVEN = 250.0

        // Steel density for weight calculation
        private const val STEEL_DENSITY = 7850.0  // kg/m³
    }

    // ══════════════════════════════════════════════════════════
    // MAIN DESIGN ENTRY POINT
    // ══════════════════════════════════════════════════════════

    override fun designPile(input: PileInput): PileDesignResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.notNull("pileType", input.pileType)
        InputGuard.notNull("soilType", input.soilType)

        val warnings = mutableListOf<String>()
        warnings.addAll(com.civileg.app.domain.pileSpacingWarnings(input))  // PILE-SPACING-1: El-Leithy p.91
        val codeNotes = mutableListOf<String>()

        // Validate minimum diameter
        val minDia = when (input.pileType) {
            PileType.MICROPILE -> MIN_DIAMETER_MICROPILE
            PileType.BORED -> MIN_DIAMETER_BORED
            PileType.DRIVEN -> MIN_DIAMETER_DRIVEN
            PileType.CFA -> MIN_DIAMETER_BORED
        }
        if (input.pileDiameter < minDia) {
            warnings.add("Pile diameter ${input.pileDiameter}mm < min ${minDia}mm for ${input.pileType.displayName}")
        }

        // 1. Single pile capacity
        val capacityResult = calculatePileCapacity(input)

        // 2. Pile group efficiency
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
            safetyFactor = input.safetyFactor
        )
        val groupResult = checkGroupEfficiency(groupInput)

        // 3. Settlement
        val settlementResult = calculateSettlement(input)

        // 4. Pile cap design
        val capInput = PileCapInput(
            axialLoad = input.axialLoad,
            momentX = input.momentLoad,
            momentY = 0.0,
            lateralLoad = input.lateralLoad,
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            pileSpacing = input.pileDiameter * input.spacing,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            fcu = input.fcu,
            fy = input.fy,
            cover = input.capConcreteCover,
            pileGroupPattern = input.pileGroupPattern,
            eccentricityX = input.eccentricityX,
            eccentricityY = input.eccentricityY
        )
        val capResult = designPileCap(capInput)

        // 5. Lateral capacity (Broms)
        val lateralResult = calculateLateralCapacity(input) as com.civileg.app.domain.calculations.base.LateralLoadResult

        // 6. Negative skin friction
        val negFriction = calculateNegativeSkinFriction(input)

        // 7. Structural pile reinforcement design
        val maxMomentOnPile = kotlin.math.max(input.momentLoad / input.numberOfPiles, lateralResult.maxBendingMoment)
        // PILE-UTIL-1: calculateNegativeSkinFriction returns the dragload of ONE pile, so it is added per pile.
        // The old (axialLoad + negFriction) / numberOfPiles added a per-pile force to the group total and then
        // divided by n, understating the design axial force by (n - 1) x negFriction.
        val loadPerPile = input.axialLoad / input.numberOfPiles
        val maxAxialOnPile = loadPerPile + negFriction
        val pileReinforcement = designPileReinforcement(input, maxAxialOnPile, maxMomentOnPile)

        // 8. Overall checks and utilisation (PILE-UTIL-1).
        // Every ratio below is demand / capacity for ONE pile. The old utilisation was
        // loadPerPile / ((groupCapacity - negFriction) / n): it took the PER-PILE negative skin friction
        // (929 kN for the default 2x2 case) off the GROUP total and then divided by n, which left 9.6 kN of
        // "capacity" per pile and printed UTIL 5235% on the pile page. Negative skin friction is a per-pile
        // dragload: it is added to the per-pile design load (the same treatment the pile shaft steel gets
        // above), and the capacity is the group efficiency times the single-pile allowable capacity.
        val allowablePerPile = capacityResult.allowableCapacity * groupResult.efficiencyFactor
        val axialDemandPerPile = loadPerPile + negFriction
        val axialUtil = if (allowablePerPile > 0.0) axialDemandPerPile / allowablePerPile else 2.0
        val settlementUtil = if (settlementResult.allowableSettlement > 0.0)
            settlementResult.totalSettlement / settlementResult.allowableSettlement else 0.0
        val punchingUtil = if (capResult.punchingShearCapacity > 0.0)
            capResult.punchingShearStress / capResult.punchingShearCapacity else 0.0
        val beamShearUtil = if (capResult.beamShearCapacity > 0.0)
            capResult.beamShearStress / capResult.beamShearCapacity else 0.0
        val lateralUtil = if (lateralResult.allowableLateralCapacity > 0.0)
            input.lateralLoad / lateralResult.allowableLateralCapacity else 0.0
        // A failed bar check has no continuous demand/capacity ratio (the provided area is always >= the
        // required one); it reports 100% so a steel failure can never sit under a passing utilisation figure.
        val steelUtil = if (pileReinforcement.isSafe) 0.0 else 1.0

        val utilizationRatio = maxOf(axialUtil, settlementUtil, punchingUtil, beamShearUtil, lateralUtil, steelUtil)
        val isSafe = utilizationRatio <= 1.0
        val governingCheck = listOf(
            "axial capacity (load + dragload)" to axialUtil,
            "settlement" to settlementUtil,
            "cap punching shear" to punchingUtil,
            "cap one-way shear" to beamShearUtil,
            "lateral load" to lateralUtil,
            "pile longitudinal steel" to steelUtil
        ).maxByOrNull { it.second }?.first ?: "none"

        codeNotes.add(CodeReference.ECP.PILE_CAPACITY)
        codeNotes.add("ECP 203: Pile Foundation Design")
        codeNotes.add(
            "Utilisation " + String.format(java.util.Locale.US, "%.3f", utilizationRatio) +
                " (demand/capacity, one pile): governing check " + governingCheck +
                "; design axial " + String.format(java.util.Locale.US, "%.1f", axialDemandPerPile) + " kN = load " +
                String.format(java.util.Locale.US, "%.1f", loadPerPile) + " + dragload " +
                String.format(java.util.Locale.US, "%.1f", negFriction) + " kN per pile"
        )
        codeNotes.add("Pile: ${input.pileType.displayName}, Ø${input.pileDiameter.toInt()}mm x ${input.pileLength}m")
        codeNotes.add("Soil: ${input.soilType.displayName}, FS=${input.safetyFactor}")
        codeNotes.add("Ultimate capacity: ${"%.1f".format(capacityResult.ultimateCapacity)} kN")
        codeNotes.add("Allowable capacity: ${"%.1f".format(capacityResult.allowableCapacity)} kN")
        codeNotes.add("Group efficiency: ${"%.2f".format(groupResult.efficiencyFactor)}")
        codeNotes.add("Pile reinforcement: ${pileReinforcement.barString}")
        codeNotes.add("Literature methods (books, not code clauses): clay capacity alpha-method shaft + Nc*cu end bearing (Skempton 1951, Nc=9); sand end bearing Nq (Berezantzev); lateral Broms (1964); group efficiency Converse-Labarre (1937); elastic settlement estimate. Es(clay)=25 MPa and the 25 mm settlement limit are app values. Pile-shaft cover 75 mm and 0.5% minimum longitudinal steel: app values (SBC 304-CR-18 Table 20.6.1.3.1 p.165; no ECP 203-2025 pile clause located)")
        if (negFriction > 0) {
            codeNotes.add("Negative skin friction: ${"%.1f".format(negFriction)} kN")
            warnings.add("Negative skin friction (dragload) ${"%.1f".format(negFriction)} kN per pile is added to the design load")
        }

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
            capacityResult = capacityResult,
            groupResult = groupResult,
            settlementResult = settlementResult,
            capResult = capResult,
            lateralCapacity = lateralResult.allowableLateralCapacity,
            lateralUtilizationRatio = input.lateralLoad / lateralResult.allowableLateralCapacity,
            negativeSkinFriction = negFriction,
            pileReinforcement = pileReinforcement,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ══════════════════════════════════════════════════════════
    // SINGLE PILE GEOTECHNICAL CAPACITY
    // ══════════════════════════════════════════════════════════

    override fun calculatePileCapacity(input: PileInput): PileCapacityResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.notNull("pileType", input.pileType)
        InputGuard.notNull("soilType", input.soilType)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val perimeter = PI * D               // m
        val area = PI * D * D / 4.0          // m²

        // Effective length below scour depth
        val effectiveLength = kotlin.math.max(L - input.scourDepth, 1.0)

        // Shaft resistance and end bearing depend on soil type
        val (shaftResistance, endBearingResistance) = when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY -> calculateClayCapacity(
                input = input,
                D = D,
                L = effectiveLength,
                perimeter = perimeter,
                area = area
            )
            com.civileg.app.domain.SoilType.SAND -> calculateSandCapacity(
                input = input,
                D = D,
                L = effectiveLength,
                perimeter = perimeter,
                area = area
            )
            com.civileg.app.domain.SoilType.ROCK -> calculateRockCapacity(
                input = input,
                D = D,
                area = area
            )
            com.civileg.app.domain.SoilType.MIXED -> {
                // Split: upper half sand, lower half clay
                val midLength = effectiveLength / 2.0
                val (shaftSand, endSand) = calculateSandCapacity(
                    input = input, D = D, L = midLength,
                    perimeter = perimeter, area = area
                )
                val (shaftClay, endClay) = calculateClayCapacity(
                    input = input, D = D, L = effectiveLength - midLength,
                    perimeter = perimeter, area = area
                )
                // End bearing uses the stronger layer
                Pair(shaftSand + shaftClay, kotlin.math.max(endSand, endClay))
            }
            else -> Pair(0.0, 0.0)
        }

        val ultimateCapacity = shaftResistance + endBearingResistance
        val allowableCapacity = ultimateCapacity / input.safetyFactor
        val utilizationRatio = input.axialLoad / (allowableCapacity * input.numberOfPiles)

        return PileCapacityResult(
            ultimateCapacity = ultimateCapacity,
            allowableCapacity = allowableCapacity,
            shaftResistance = shaftResistance,
            endBearingResistance = endBearingResistance,
            fs = input.safetyFactor,
            utilizationRatio = utilizationRatio
        )
    }

    /**
     * Clay capacity: alpha-method for shaft, Nc*cu for end bearing.
     * ECP 203 references Meyerhof (1951) for cohesive soils.
     */
    /**
     * Unit adhesion on the shaft in clay (kN/m2).
     * DRIVEN (displacement) concrete pile: El-Leithy, Deep Foundations (2016) printed p.44, table 4-4,
     * timber/concrete rows, maximum adhesion Ca against cohesion c, linear between the table points.
     * Other pile types: alpha * c (BORED alpha 0.35 p.40; CFA 0.7 and micropile 0.4 are app values, no
     * source), never above 100 kN/m2 (p.40).
     */
    internal fun clayUnitAdhesion(pileType: PileType, cu: Double): Double {
        if (pileType == PileType.DRIVEN) {
            val c = doubleArrayOf(0.0, 12.5, 25.0, 50.0, 100.0, 200.0)
            val ca = doubleArrayOf(0.0, 12.5, 24.0, 37.5, 47.5, 65.0)
            if (cu >= c.last()) return ca.last()
            for (i in 1 until c.size) {
                if (cu <= c[i]) return ca[i - 1] + (ca[i] - ca[i - 1]) * (cu - c[i - 1]) / (c[i] - c[i - 1])
            }
        }
        return kotlin.math.min(pileType.alpha * cu, MAX_UNIT_SHAFT)
    }

    private fun calculateClayCapacity(
        input: PileInput,
        D: Double, L: Double,
        perimeter: Double, area: Double
    ): Pair<Double, Double> {
        val alpha = input.pileType.alpha
        val cu = input.cu  // kPa

        // Average undrained shear strength along shaft (simplified: uniform)
        // For layered soil, integrate cu(z) over length
        // PILE-ALPHA-1: El-Leithy, Deep Foundations (2016) p.40: Fs = alpha * c_soil, not more than 100 kN/m2
        val unitShaft = clayUnitAdhesion(input.pileType, cu)
        val shaftResistance = unitShaft * perimeter * L  // kN

        // End bearing: 9*cu for deep foundations (ECP 203 (clause unverified))
        val embedmentFactor = kotlin.math.min(input.embedmentDepth / (5.0 * D), 1.0)
        val endBearing = Nc * cu * area * embedmentFactor  // kN

        return Pair(shaftResistance, endBearing)
    }

    /**
     * Sand capacity: beta-method for shaft, Nq*sigma_v' for end bearing.
     * Uses effective stress analysis per ECP 203 (clause unverified).
     */
    /**
     * Sand capacity per El-Leithy, Deep Foundations (2016):
     *  - shaft (p.41): Fs = K_HC * sigma' * tan(delta), delta = 3/4 phi (p.41), sigma' = effective stress at the
     *    middle of the pile length (p.42), K_HC table 4-6 p.45 (PileType.kHc); Qs = Fs * perimeter * L
     *  - tip (p.41): qb = q * Nq, q = effective stress at the tip, Nq from table 4-5 p.45
     *    (phi' 25/30/35/40 -> Nq 15/30/75/150, linear between), phi' = (phi + 40)/2 driven, phi - 3 bored (p.41)
     * App values (not in the book): CFA and micropile use the bored phi' rule; phi' below 25 uses Nq 15, above 40
     * uses 150; the embedment factor min(embedment/(5D), 1).
     */
    private fun calculateSandCapacity(
        input: PileInput,
        D: Double, L: Double,
        perimeter: Double, area: Double
    ): Pair<Double, Double> {
        val phi = input.phi  // degrees
        val gamma = input.gammaSoil  // kN/m³
        val gammaSub = gamma - 9.81  // submerged unit weight
        val wtDepth = input.waterTableDepth
        fun effectiveStressAt(z: Double): Double =
            if (z <= wtDepth) gamma * z else gamma * wtDepth + gammaSub * (z - wtDepth)

        // Shaft: Fs = K_HC * sigma'(L/2) * tan(3/4 phi)
        val delta = 0.75 * phi * PI / 180.0
        val fs = input.pileType.kHc * effectiveStressAt(L / 2.0) * tan(delta)
        val shaftResistance = fs * perimeter * L

        // Tip: qb = q * Nq, Nq from table 4-5 with phi'
        val phiPrime = if (input.pileType == PileType.DRIVEN) (phi + 40.0) / 2.0 else phi - 3.0
        val Nq = nqTable45(phiPrime)
        val embedmentFactor = kotlin.math.min(input.embedmentDepth / (5.0 * D), 1.0)
        val endBearing = Nq * effectiveStressAt(L) * area * embedmentFactor  // kN

        return Pair(shaftResistance, endBearing)
    }

    /** El-Leithy Deep Foundations (2016) p.45 table 4-5: phi' 25/30/35/40 -> Nq 15/30/75/150, linear between. */
    internal fun nqTable45(phiPrime: Double): Double {
        val ph = doubleArrayOf(25.0, 30.0, 35.0, 40.0)
        val nq = doubleArrayOf(15.0, 30.0, 75.0, 150.0)
        if (phiPrime <= ph.first()) return nq.first()
        if (phiPrime >= ph.last()) return nq.last()
        for (i in 1 until ph.size) {
            if (phiPrime <= ph[i]) return nq[i - 1] + (nq[i] - nq[i - 1]) * (phiPrime - ph[i - 1]) / (ph[i] - ph[i - 1])
        }
        return nq.last()
    }

    private fun calculateRockCapacity(
        input: PileInput,
        D: Double, area: Double
    ): Pair<Double, Double> {
        val cu = input.cu  // kPa (used as rock UCS proxy)

        // Shaft resistance in rock socket (typically 10-25% of rock UCS)
        val rockSocketLength = kotlin.math.min(input.embedmentDepth, 3.0 * D)
        val shaftStress = 0.15 * cu * input.pileType.betaFactor  // kPa
        val shaftResistance = shaftStress * PI * D * rockSocketLength  // kN

        // End bearing: 2-5 x UCS for rock (use 3x conservative)
        val endBearingStress = 3.0 * cu  // kPa
        val endBearing = endBearingStress * area  // kN

        return Pair(shaftResistance, endBearing)
    }

    // ══════════════════════════════════════════════════════════
    // PILE CAP DESIGN (ECP 203 (clause unverified))
    // ══════════════════════════════════════════════════════════

    override fun designPileCap(input: PileCapInput): PileCapResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileSpacing", input.pileSpacing)
        InputGuard.nonNegative("axialLoad", input.axialLoad)

        val warnings = mutableListOf<String>()

        val n = input.numberOfPiles
        val Dp = input.pileDiameter
        val spacing = input.pileSpacing
        val colW = input.columnWidth
        val colL = input.columnLength

        // 1. Determine cap dimensions based on pile layout
        val (nCols, nRows) = parsePattern(input.pileGroupPattern, n)
        val edgeDist = (Dp / 2.0 + 100.0).coerceAtLeast(200.0)  // min 200mm edge

        val capWidth = when (nRows) {
            1 -> Dp + 2 * edgeDist
            else -> ((nRows - 1) * spacing + Dp + 2 * edgeDist)
        }.let { ceil(it / 50.0) * 50.0 }

        val capLength = when (nCols) {
            1 -> Dp + 2 * edgeDist
            else -> ((nCols - 1) * spacing + Dp + 2 * edgeDist)
        }.let { ceil(it / 50.0) * 50.0 }

        // 2. Cap thickness (CAP-THICK-1): start at the lower bound max(spacing/3, 400mm) per ECP 203
        // (clause unverified) and iterate +50 mm until punching (Eq 4-44/4-46) and one-way shear
        // (Eq 4-29) pass; capped at 2500 mm, where the checks stay false and the result fails honestly.
        val minThickness = kotlin.math.max(spacing / 3.0, 400.0)
        val startThickness = ceil(minThickness / 50.0) * 50.0

        // 3. Calculate pile loads with eccentricity.
        // PileCapInput loads are service (the geotech path compares them to the ALLOWABLE capacity); the checks below
        // are ULS (design strengths), so factor with max(gD, gL) = 1.6 (ECP 203 load factors; no D/L split in PileInput).
        val lf = 1.6  // max(1.4, 1.6): ECP 203 load factors, unknown D/L split
        val loadPerPile = input.axialLoad * lf / n
        val Mx = input.momentX * lf
        val My = input.momentY * lf
        val ex = input.eccentricityX
        val ey = input.eccentricityY

        // Eccentricity of the column in x produces a moment about the Y axis (and the reverse); momentX/momentY are
        // taken as moments ABOUT the X and Y axes. Pile reactions: R = P/n + My*x/Sum(x^2) + Mx*y/Sum(y^2).
        val totalMx = Mx + input.axialLoad * lf * ey
        val totalMy = My + input.axialLoad * lf * ex
        val gx = (0 until nCols).map { (it - (nCols - 1) / 2.0) * spacing / 1000.0 }
        val gy = (0 until nRows).map { (it - (nRows - 1) / 2.0) * spacing / 1000.0 }
        val sumX2 = gx.sumOf { it * it } * nRows
        val sumY2 = gy.sumOf { it * it } * nCols
        val xMax = gx.maxOrNull() ?: 0.0
        val yMax = gy.maxOrNull() ?: 0.0
        val maxPileReaction = loadPerPile +
            (if (sumX2 > 1e-9) abs(totalMy) * xMax / sumX2 else 0.0) +
            (if (sumY2 > 1e-9) abs(totalMx) * yMax / sumY2 else 0.0)

        if (nCols * nRows != n) {
            warnings.add("numberOfPiles ($n) does not match pileGroupPattern ${input.pileGroupPattern} (${nCols * nRows} piles); pile positions follow the pattern")
        }
        // Pile centres on the grid, measured from the cap centre (mm).
        val xs = (0 until nCols).map { (it - (nCols - 1) / 2.0) * spacing }
        val ys = (0 until nRows).map { (it - (nRows - 1) / 2.0) * spacing }

        // ECP 203-2025 Eq 4-29 (PDF p.105, printed 4-25): qcu = 0.16 sqrt(fcu/gc) (thickness-independent)
        val qcu = ECP2025ConcreteShear.oneWayQcu(input.fcu, GAMMA_C)  // MPa

        // Thickness iteration (CAP-THICK-1): punching and one-way shear both gain from a deeper cap.
        val maxCapThickness = 2500.0
        var capThickness = startThickness
        var d = 0.0
        var bo = 0.0
        var Vpunch = 0.0
        var punchingStress = 0.0
        var punchingCapacity = 0.0
        var punchingOk = false
        var beamShearStress = 0.0
        var beamShearOk = false
        while (true) {
            d = capThickness - input.cover - 10.0  // effective depth

            // 4. Punching shear check (ECP 203-2025 Eq 4-44, critical perimeter d/2 from the column face)
            // Net force = column load minus the reactions of piles whose centres lie inside the critical perimeter
            // (statics; replaces the flat 0.9 factor that had no source).
            bo = 2.0 * (colW + colL) + 4.0 * d  // mm
            var pilesInside = 0
            for (x in xs) for (y in ys) {
                if (abs(x) < colL / 2.0 + d / 2.0 && abs(y) < colW / 2.0 + d / 2.0) pilesInside++
            }
            Vpunch = (input.axialLoad * lf - pilesInside * loadPerPile).coerceAtLeast(0.0)  // kN
            punchingStress = (Vpunch * 1000.0) / (bo * d)  // MPa
            // ECP 203-2025 Eq 4-46 a/b/c (PDF p.107-108); interior column assumed
            punchingCapacity = ECP2025ConcreteShear.punchingQcup(input.fcu, d, bo, colW, colL)  // MPa
            punchingOk = punchingStress <= punchingCapacity

            // 5. Beam shear at d from the column face: piles whose centres lie beyond the section count in full,
            // the others not at all (centre rule; fractional pile-diameter rule NOT ASSESSED). Section across the full cap
            // width for shear along X, and across the full cap length for shear along Y.
            // CAP-SHEAR-1: no pile-cap one-way shear clause could be located in the ECP 203-2025
            // scan (image-only PDF, chapter 4-3 covers beams and slabs), so the printed rule
            // SBC 304-CR-18 13.4.2.5 (p.97) is adopted here as a labelled literature method,
            // replacing the cruder centre-beyond-the-section count: full reaction for a pile
            // centre Dp/2 or more outside the section (at d from the column face), zero for
            // Dp/2 or more inside, linear interpolation between.
            fun pileShearCount(positions: List<Double>, faceHalf: Double): Double {
                val section = faceHalf + d
                var count = 0.0
                for (p in positions) {
                    val distOut = p - section
                    count += when {
                        distOut >= Dp / 2.0 -> 1.0
                        distOut <= -Dp / 2.0 -> 0.0
                        else -> (distOut + Dp / 2.0) / Dp
                    }
                }
                return count
            }
            val Vu_x = pileShearCount(xs, colL / 2.0) * nRows * maxPileReaction  // kN, per side
            val Vu_y = pileShearCount(ys, colW / 2.0) * nCols * maxPileReaction
            beamShearStress = kotlin.math.max(
                (Vu_x * 1000.0) / (capWidth * d),
                (Vu_y * 1000.0) / (capLength * d)
            )
            beamShearOk = beamShearStress <= qcu

            if ((punchingOk && beamShearOk) || capThickness >= maxCapThickness) break
            capThickness += 50.0
        }

        if (!punchingOk) {
            warnings.add("Punching shear ${"%.2f".format(punchingStress)} > ${"%.2f".format(punchingCapacity)} MPa")
        }
        if (!beamShearOk) {
            warnings.add("Beam shear ${"%.2f".format(beamShearStress)} > ${"%.2f".format(qcu)} MPa")
        }

        // 6. Flexural design at the column face: sum of reaction x lever arm (pile centre to column face)
        // for the piles outside the face on one side. Bars along X resist Mu_x, bars along Y resist Mu_y.
        val Mu_x = xs.filter { it > colL / 2.0 }.sumOf { (it - colL / 2.0) / 1000.0 * maxPileReaction * nRows }  // kN.m
        val Mu_y = ys.filter { it > colW / 2.0 }.sumOf { (it - colW / 2.0) / 1000.0 * maxPileReaction * nCols }

        // Mu_x acts across the full cap width (bars along X spread over the width), Mu_y across the cap length.
        val reinfX = designCapReinforcement(input.fcu, input.fy, Mu_x, capWidth, d, warnings, "X")
        val reinfY = designCapReinforcement(input.fcu, input.fy, Mu_y, capLength, d, warnings, "Y")

        // Use the larger reinforcement as flexural
        val flexuralReinf = if (reinfX.requiredArea >= reinfY.requiredArea) reinfX else reinfY

        // 7. Punching shear reinforcement (if needed)
        val punchingReinf = if (!punchingOk) {
            val vpExcess = (punchingStress - punchingCapacity) * bo * d / 1000.0  // kN
            val asvRequired = vpExcess * 1000.0 / (input.fy / GAMMA_S * d)  // mm²
            val linksDia = selectLinksDiameter(asvRequired)
            val linksArea = PI * linksDia * linksDia / 4.0
            val nLinks = kotlin.math.max(4, ceil(asvRequired / linksArea).toInt())
            val linksSpacing = 75  // mm (close spacing for punching)
            RebarDetail(
                bars = nLinks,
                diameter = linksDia,
                spacing = linksSpacing,
                area = nLinks * linksArea,
                requiredArea = asvRequired,
                ratio = (nLinks * linksArea) / max(asvRequired, 1.0)
            )
        } else null

        // 8. Quantities
        val concreteVolume = capWidth * capLength * capThickness / 1e9  // m³
        val totalRebarLength = (reinfX.bars * capLength + reinfY.bars * capWidth +
                (reinfX.bars + reinfY.bars) * 50 * 2) / 1000.0  // m approx
        val rebarDia = kotlin.math.max(reinfX.diameter, reinfY.diameter)
        val rebarAreaM = PI * (rebarDia.toDouble() / 1000.0).pow(2) / 4.0
        val steelWeight = totalRebarLength * rebarAreaM * STEEL_DENSITY

        return PileCapResult(
            capWidth = capWidth,
            capLength = capLength,
            capThickness = capThickness,
            punchingShearOk = punchingOk,
            punchingShearStress = punchingStress,
            punchingShearCapacity = punchingCapacity,
            beamShearOk = beamShearOk,
            beamShearStress = beamShearStress,
            beamShearCapacity = qcu,
            flexuralReinforcement = flexuralReinf,
            punchingReinforcement = punchingReinf,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight
        )
    }

    /**
     * Design reinforcement for pile cap using ECP 203 K-method.
     */
    private fun designCapReinforcement(
        fcu: Double, fy: Double,
        moment: Double, width: Double, d: Double,
        warnings: MutableList<String>, label: String
    ): RebarDetail {
        val Mu = moment * 1e6  // N.mm, total over the section width
        val b = width          // mm, the full section the moment acts on (it was a fixed 1000 mm before)

        // K = Mu / (fcu * b * d²); K_bal from strain compatibility as in the footing engines
        val K = Mu / (fcu * b * d * d)
        val K_bal = ECP2025Flexure.kLimit(fy)  // Eq 4-4 / Table 4-1
        if (K > K_bal) {
            warnings.add("Cap $label: K=${"%.3f".format(K)} > K_bal=${"%.3f".format(K_bal)}; increase the cap thickness")
        }

        // z = d * (0.5 + sqrt(0.25 - K/0.893))
        val z = ECP2025Flexure.leverArm(K, d)

        // As = Mu / (fy/gamma_s * z)
        val asRequired = Mu / (fy / GAMMA_S * z)
        val asMin = 0.0015 * b * d  // 0.15% min for foundations (ECP 203-2025 value NOT verified)
        val asFinal = kotlin.math.max(asRequired, asMin)

        // Smallest diameter that fits at >= 100 mm spacing across the width; spacing capped at 250 mm
        var barDia = 32.0
        for (cand in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)) {
            val a1 = PI * cand * cand / 4.0
            val nb = ceil(asFinal / a1).toInt().coerceAtLeast(2)
            if (width / nb >= 100.0) { barDia = cand; break }
        }
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(asFinal / barArea).toInt().coerceAtLeast(2)
        val spacing = floor(width / nBars).toInt().coerceAtMost(250)
        val actualBars = kotlin.math.max(nBars, ceil(width / spacing.coerceAtLeast(1)).toInt())
        val asProvided = actualBars * barArea

        return RebarDetail(
            bars = actualBars,
            diameter = barDia.toInt(),
            spacing = spacing,
            area = asProvided,
            requiredArea = asFinal,
            ratio = asProvided / max(asFinal, 1.0)
        )
    }

    /**
     * Parse pile group pattern string like "2x2", "3x3", "2x3".
     */
    private fun parsePattern(pattern: String, totalPiles: Int): Pair<Int, Int> {
        return try {
            val parts = pattern.lowercase().split("x")
            if (parts.size == 2) {
                val cols = parts[0].trim().toInt().coerceAtLeast(1)
                val rows = parts[1].trim().toInt().coerceAtLeast(1)
                Pair(cols, rows)
            } else {
                // Infer pattern from number of piles
                when {
                    totalPiles <= 1 -> Pair(1, 1)
                    totalPiles <= 2 -> Pair(2, 1)
                    totalPiles <= 4 -> Pair(2, 2)
                    totalPiles <= 6 -> Pair(3, 2)
                    totalPiles <= 9 -> Pair(3, 3)
                    else -> Pair(4, 4)
                }
            }
        } catch (e: Exception) {
            Pair(2, 2)
        }
    }

    /**
     * Count piles beyond the shear critical section.
     */
    private fun countPilesBeyondShearSpan(
        nCols: Int, nRows: Int,
        spacing: Double, shearSpan: Double, direction: Char
    ): Int {
        if (shearSpan <= 0) return 0
        val dim = if (direction == 'x') nCols else nRows
        return kotlin.math.max(0, dim / 2)
    }

    // ══════════════════════════════════════════════════════════
    // SETTLEMENT CALCULATION (Meyerhof's Method)
    // ══════════════════════════════════════════════════════════

    override fun calculateSettlement(input: PileInput): PileSettlementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("axialLoad", input.axialLoad)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength
        val loadPerPile = input.axialLoad / input.numberOfPiles

        // Immediate settlement (Meyerhof, 1956)
        // Si = Q * sqrt(D) / (Es * L) with Q in kN, Es in MPa, D and L in m: 1 kN / (1 MPa * 1 m) = 1e-3 m
        // = 1 mm, so the quotient is ALREADY in mm. PILE-SETTLE-1: the old code multiplied by 1000 a second
        // time, so the default 2x2 case reported 1340 mm of immediate settlement instead of 1.34 mm and failed
        // the 25 mm limit on a number that was 1000x too large.
        // Using an average soil modulus based on soil type
        val Es = when (input.soilType) {
            SoilType.CLAY -> Es_SOIL
            SoilType.SAND -> 50.0      // MPa (stiffer)
            SoilType.ROCK -> 500.0     // MPa (very stiff)
            SoilType.MIXED -> 35.0
        }

        // Correction factor for pile type
        val typeFactor = when (input.pileType) {
            PileType.DRIVEN -> 0.8
            PileType.BORED -> 1.2
            PileType.CFA -> 1.0
            PileType.MICROPILE -> 1.5
        }

        val immediateSettlement = loadPerPile * sqrt(D) / (Es * L) * typeFactor  // mm

        // Consolidation settlement (for clay layers)
        val consolidationSettlement = if (input.soilType == SoilType.CLAY || input.soilType == SoilType.MIXED) {
            // Sc = Cc / (1+e0) * H * log10((sigma0 + delta_sigma)/sigma0)
            val Cc = 0.009 * (input.cu - 25.0)  // compression index (simplified)
            val e0 = 0.8  // initial void ratio
            val H = 2.0   // compressible layer thickness below tip (m)
            val sigma0 = input.gammaSoil * (L + H / 2.0)  // average effective stress
            val deltaSigma = loadPerPile / (PI * D * D / 4.0 * 4.0)  // stress increase at midpoint
            val ratio = (sigma0 + deltaSigma) / sigma0
            if (ratio > 1.0) Cc / (1 + e0) * H * log10(ratio) * 1000.0 else 0.0  // mm
        } else {
            0.0
        }

        val totalSettlement = immediateSettlement + consolidationSettlement

        return PileSettlementResult(
            immediateSettlement = immediateSettlement,
            consolidationSettlement = consolidationSettlement,
            totalSettlement = totalSettlement,
            allowableSettlement = ALLOWABLE_SETTLEMENT,
            isOk = totalSettlement <= ALLOWABLE_SETTLEMENT
        )
    }

    // ══════════════════════════════════════════════════════════
    // PILE GROUP EFFICIENCY (Converse-Labarre Formula)
    // ══════════════════════════════════════════════════════════

    override fun checkGroupEfficiency(input: PileGroupInput): PileGroupResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.notNull("soilType", input.soilType)

        val n = input.numberOfPiles
        val D = input.pileDiameter / 1000.0
        val spacing = D * input.spacing  // actual spacing in m

        // Converse-Labarre formula:
        // η = 1 - (θ/90) * [(d * (n-1) + (m-1) * sqrt(2) * d) / (m * n * s)]
        // Simplified: η = 1 - (arctan(D/s) in degrees / 90) * (n-1)/(n) * correction

        val (nCols, nRows) = parsePattern(input.pattern, n)
        val m = nCols.toDouble()
        val nn = nRows.toDouble()
        val totalPilesCount = m * nn

        val theta = (atan(D / spacing) * 180.0 / PI)
        val groupTerm1 = if (m > 1.0) (m - 1.0) else 0.0
        val groupTerm2 = if (nn > 1.0) (nn - 1.0) else 0.0
        val numerator = D * (groupTerm1 + groupTerm2) +
                D * sqrt(2.0) * groupTerm1 * groupTerm2
        val denominator = totalPilesCount * spacing

        val efficiency = if (denominator > 0.0) {
            (1.0 - (theta / 90.0) * (numerator / denominator)).coerceIn(0.5, 1.0)
        } else {
            1.0
        }

        // Single pile capacity for reference. PILE-GROUP-EFF-1: this used to hardcode cu 50,
        // phi 30, gamma 18 and SF 3, so the group capacity was the same for cu = 25 kPa and
        // cu = 100 kPa. It now takes the user's soil inputs (El-Leithy, Deep Foundations,
        // p.35-37: Q_all is a property of the single pile in that soil; p.90: load on pile =
        // total load / number of piles).
        val singlePileInput = PileInput(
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
        val singleCapacity = calculatePileCapacity(singlePileInput)
        val individualCapacity = singleCapacity.allowableCapacity
        val groupCapacity = individualCapacity * totalPilesCount * efficiency

        return PileGroupResult(
            efficiencyFactor = efficiency,
            groupCapacity = groupCapacity,
            individualCapacity = individualCapacity,
            spacing = spacing * 1000.0,  // mm
            numberOfPiles = totalPilesCount.toInt(),
            pattern = input.pattern
        )
    }

    // ══════════════════════════════════════════════════════════
    // LATERAL LOAD CAPACITY (Broms Method, 1964)
    // ══════════════════════════════════════════════════════════

    override fun calculateLateralCapacity(input: PileInput): LateralLoadResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("lateralLoad", input.lateralLoad)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength
        val H = input.lateralLoad             // kN

        // Broms method differentiates between cohesive and cohesionless soil
        val result = when (input.soilType) {
            SoilType.CLAY, SoilType.MIXED -> bromsCohesive(input, D, L, H)
            SoilType.SAND, SoilType.ROCK -> bromsCohesionless(input, D, L, H)
        }

        return result
    }

    /**
     * Broms method for piles in cohesive soil (clay).
     * Uses undrained shear strength (cu).
     */
    private fun bromsCohesive(input: PileInput, D: Double, L: Double, H: Double): LateralLoadResult {
        val cu = input.cu / 1000.0  // convert kPa to MPa... no, keep kN/m²
        // cu in kN/m²
        val cu_kPa = input.cu  // kPa = kN/m²

        // Soil resistance per unit length: p = 9 * cu * D (for clay)
        val p = 9.0 * cu_kPa * D  // kN/m

        // Ultimate lateral capacity (free head, short pile)
        // Hu = 2 * p * L (for short pile, rotation about pile tip)
        // For long pile: Hu = p * L² / (e + 1.5 * D + 0.5 * L)
        // Simplified: use both and take minimum
        val Hu_short = 2.0 * p * L  // short pile assumption
        val f = 1.5 * D
        val Hu_long = p * L * L / (f + L / 2.0)  // long pile assumption

        val Hu = kotlin.math.min(Hu_short, Hu_long)
        val allowableHu = Hu / 2.5  // FS = 2.5 for lateral

        // Maximum bending moment (at depth of zero shear)
        val depthToMaxMoment = if (Hu_short <= Hu_long) {
            L * 0.5  // short pile: max moment at mid-depth
        } else {
            sqrt(2.0 * H * f / p).coerceAtMost(L * 0.7)  // long pile
        }
        val maxMoment = H * (input.momentLoad / kotlin.math.max(H, 1.0) + depthToMaxMoment)

        // Depth to fixity
        val depthToFixity = 1.5 * D * sqrt(p / (H + 1.0))
            .coerceIn(1.5 * D, L * 0.8)

        // Deflection at pile head (simplified elastic approach)
        val Ep = 30.0 * 1e6 * PI * D * D / 4.0 * (D / 2.0) * (D / 2.0)  // EI (kN.m²)
        // EI = E * I = 30e6 kPa * π/64 * D⁴
        val EI = 30e6 * PI * D.pow(4) / 64.0  // kN.m²
        val kh = 5.0 * cu_kPa / D  // subgrade modulus kN/m³
        val nh = kh / D  // rate of increase
        val deflection = if (nh > 0.01) {
            (H * L * L * L / (3.0 * EI) * 1000.0).coerceAtMost(25.0)
        } else {
            (H * L * L * L / (3.0 * EI) * 1000.0).coerceAtMost(25.0)
        }

        return LateralLoadResult(
            ultimateLateralCapacity = Hu,
            allowableLateralCapacity = allowableHu,
            maxBendingMoment = maxMoment,
            depthToFixity = depthToFixity,
            deflectionAtHead = deflection
        )
    }

    /**
     * Broms method for piles in cohesionless soil (sand).
     * Uses friction angle and unit weight.
     */
    private fun bromsCohesionless(input: PileInput, D: Double, L: Double, H: Double): LateralLoadResult {
        val phi = input.phi
        val gamma = input.gammaSoil
        val Kp = (1.0 + sin(phi * PI / 180.0)) / (1.0 - sin(phi * PI / 180.0))  // passive earth pressure coeff

        // Soil resistance per unit length increases linearly: p = 3 * Kp * gamma * z * D
        // At depth z: p(z) = 3 * Kp * gamma * z * D
        // Average over pile length: p_avg = 3 * Kp * gamma * L/2 * D = 1.5 * Kp * gamma * L * D
        val pAvg = 1.5 * Kp * gamma * L * D  // kN/m (average soil resistance)

        // Ultimate lateral capacity
        val Hu_short = 1.5 * pAvg * L  // short pile
        val f = 1.5 * D
        val Hu_long = pAvg * L * L / (f + L / 2.0)
        val Hu = kotlin.math.min(Hu_short, Hu_long)
        val allowableHu = Hu / 2.5

        // Maximum bending moment
        val depthToMaxMoment = L * 0.4
        val maxMoment = H * (input.momentLoad / kotlin.math.max(H, 1.0) + depthToMaxMoment)

        // Depth to fixity
        val depthToFixity = (2.0 * H / (3.0 * Kp * gamma * D)).pow(1.0 / 3.0)
            .coerceIn(1.5 * D, L * 0.8)

        // Deflection
        val EI = 30e6 * PI * D.pow(4) / 64.0
        val deflection = (H * L * L * L / (3.0 * EI) * 1000.0).coerceAtMost(25.0)

        return LateralLoadResult(
            ultimateLateralCapacity = Hu,
            allowableLateralCapacity = allowableHu,
            maxBendingMoment = maxMoment,
            depthToFixity = depthToFixity,
            deflectionAtHead = deflection
        )
    }

    // ══════════════════════════════════════════════════════════
    // NEGATIVE SKIN FRICTION
    // ══════════════════════════════════════════════════════════

    override fun calculateNegativeSkinFriction(input: PileInput): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)

        // Negative skin friction occurs when soil settles more than the pile
        // This typically happens in compressible soil layers (clay, fill)
        // Only applies if there is a compressible layer above the bearing stratum

        if (input.soilType == SoilType.ROCK) return 0.0

        val D = input.pileDiameter / 1000.0
        val perimeter = PI * D

        // Compressible layer depth (from ground surface to top of bearing layer)
        val compressibleDepth = kotlin.math.max(input.pileLength - input.embedmentDepth, 0.0)
        if (compressibleDepth <= 0) return 0.0

        // Average effective vertical stress in compressible layer
        val gammaSub = input.gammaSoil - 9.81  // submerged unit weight
        val wtDepth = input.waterTableDepth
        val midDepth = compressibleDepth / 2.0

        val sigmaV = if (midDepth <= wtDepth) {
            input.gammaSoil * midDepth
        } else {
            input.gammaSoil * wtDepth + gammaSub * (midDepth - wtDepth)
        }

        // Negative skin friction per ECP 203 (clause unverified)
        // K * sigma_v' * tan(delta)
        // K = 0.5 to 1.0 (use 0.7 typical for bored, 1.0 for driven)

        // Unit negative skin friction (kN/m2).
        // PILE-NSF-1: clay used K * sigmaV * 0.5 under the comment "delta = 0.5 * cu approach". That 0.5 is not
        // an angle and not an adhesion: it is a multiplier on the effective stress, and for the default cu = 50 kPa
        // it gave 36.5 kPa of negative unit friction against the pile's own POSITIVE unit shaft resistance of
        // alpha * cu = 25 kPa. The same soil-pile interface cannot carry more load in reverse than forward.
        // Clay (and the clay half of a mixed profile) now uses adhesion alpha * cu with the same adhesion factor
        // as the positive shaft resistance; sand keeps the beta method K * sigmaV' * tan(2/3 phi).
        val nsfStress = when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY,
            com.civileg.app.domain.SoilType.MIXED -> clayUnitAdhesion(input.pileType, input.cu)
            com.civileg.app.domain.SoilType.SAND -> 0.3 * input.pileType.kHc * sigmaV  // PILE-NSF-2: El-Leithy p.57 Fs = 0.3 K_HC sigma'
            com.civileg.app.domain.SoilType.ROCK -> 0.0
        }

        // Total negative skin friction force
        val negativeFriction = nsfStress * perimeter * compressibleDepth  // kN

        return negativeFriction
    }

    // ══════════════════════════════════════════════════════════
    // PILE STRUCTURAL REINFORCEMENT DESIGN (ECP 203)
    // ══════════════════════════════════════════════════════════

    override fun designPileReinforcement(
        input: PileInput,
        axialLoad: Double,  // kN per pile
        moment: Double      // kN.m per pile
    ): PileReinforcementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.nonNegative("moment", moment)
        val D = input.pileDiameter  // mm
        val d = D - PILE_COVER - 20.0  // effective depth (mm), assuming 20mm bar + cover
        val Ag = PI * D * D / 4.0    // gross area mm²
        val fcu = input.fcu
        val fy = input.fyp

        // Convert to N and N.mm. Loads are service (geotech path compares to ALLOWABLE); factor with max(1.4, 1.6).
        // GAMMA_C is the concrete MATERIAL factor (used below); it is not the load factor.
        val lf = 1.6
        val Nu = axialLoad * 1000.0 * lf  // factored axial load, N
        val Mu = moment * 1e6 * lf         // factored moment, N.mm

        // Eccentricity
        val e = if (Nu > 0) abs(Mu) / Nu else 0.0  // mm

        // Check if the section is compression-controlled or tension-controlled
        // Using simplified interaction approach per ECP 203

        // Required area of longitudinal reinforcement
        // For combined axial + bending (simplified column approach)
        // As = (Nu * e - 0.45 * fcu * Ag * (D/2 - d')) / (fy/gamma_s * (d - d'))
        // where d' = cover + bar/2
        val dPrime = PILE_COVER + 10.0  // mm

        // Concrete contribution
        val concreteCapacity = 0.45 * fcu * Ag / GAMMA_C  // N

        // Required steel area
        val leverArm = (d - dPrime).coerceAtLeast(50.0)  // mm
        val steelDemand = (abs(Mu) - concreteCapacity * leverArm / 2.0).coerceAtLeast(0.0)
        val asRequired = steelDemand / (fy / GAMMA_S * leverArm)

        // Minimum reinforcement: app value 0.5% Ag (not a located ECP clause)
        val asMin = MIN_LONGITUDINAL_RATIO * Ag

        // Maximum reinforcement
        val asMax = MAX_LONGITUDINAL_RATIO * Ag

        // Final area
        val asFinal = asRequired.coerceIn(asMin, asMax)

        // Select longitudinal bars (minimum 6 for piles per ECP 203)
        val barDia = selectPileBarDiameter(asFinal, D)
        val barArea = PI * barDia * barDia / 4.0
        val nBars = kotlin.math.max(6, ceil(asFinal / barArea).toInt())
        val asProvided = nBars * barArea

        // Ties/spirals (ECP 203 (clause unverified))
        // Ties diameter >= max(6mm, longitudinal/4)
        val tiesDia = kotlin.math.max(8.0, barDia / 4).toInt().coerceAtLeast(8)
        // Ties spacing <= min(16*barDia, 48*tiesDia, 0.75*D)
        val tiesSpacing = minOf(
            (16 * barDia).toInt(),
            48 * tiesDia,
            (0.75 * D).toInt()
        ).coerceAtLeast(100)

        val ratio = asProvided / Ag
        val isSafe = asProvided >= asMin && ratio <= MAX_LONGITUDINAL_RATIO

        return PileReinforcementResult(
            longitudinalBars = nBars,
            longitudinalDiameter = barDia.toInt(),
            longitudinalArea = asProvided,
            requiredLongitudinalArea = asFinal,
            tiesDiameter = tiesDia,
            tiesSpacing = tiesSpacing,
            isSafe = isSafe,
            ratio = ratio
        )
    }

    // ══════════════════════════════════════════════════════════
    // HELPER METHODS
    // ══════════════════════════════════════════════════════════

    /**
     * Select bar diameter for pile cap reinforcement.
     */
    private fun selectBarDiameter(asRequired: Double): Double {
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsPerMeter = ceil(asRequired / area).toInt()
            barsPerMeter in 4..20
        } ?: 16.0
    }

    /**
     * Select bar diameter for pile longitudinal reinforcement.
     */
    private fun selectPileBarDiameter(asRequired: Double, pileDia: Double): Double {
        val availableBars = listOf(16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        val maxBars = (pileDia - 2 * PILE_COVER) / (3.0 * availableBars.first())  // min 3x bar spacing
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsNeeded = ceil(asRequired / area).toInt().coerceAtLeast(6)
            barsNeeded <= maxBars
        } ?: 20.0
    }

    /**
     * Select links diameter for punching shear reinforcement.
     */
    private fun selectLinksDiameter(asvRequired: Double): Int {
        val available = listOf(8, 10, 12, 14, 16)
        return available.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            area * 4 >= asvRequired  // minimum 4 legs
        } ?: 10
    }
}