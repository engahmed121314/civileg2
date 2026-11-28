package com.civileg.app.domain.calculations.sbc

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
 *  - Load factors 1.4DL + 1.6LL (SBC clause not verified here)
 *  - Material safety factors (SBC clause not verified here) (γc = 1.5, γs = 1.15)
 *
 * Key SBC differences from ACI 318:
 *  - Geotechnical: uses fcu directly (cube strength) for bearing capacity
 *  - Structural: uses f'c = 0.8×fcu for reinforcement design (ACI-compatible)
 *  - Material partial safety factors: γc = 1.5, γs = 1.15
 *  - Strength reduction factors: φ_flexure = 0.9, φ_shear = 0.75
 *  - Load factors: 1.4DL + 1.6LL
 *
 * Geotechnical capacity:
 *  - Clay: Alpha method (α varies with cu and pile type)
 *  - Sand: Beta method (K × tan φ)
 *  - Rock: Socket capacity (5 × cu × tip area)
 *
 * Structural design:
 *  - Pile as short column under axial + lateral loads
 *  - φ = 0.9 for compression, φ = 0.75 for shear
 *  - Minimum reinforcement: 1% of gross area
 */
class SBCPileFoundation : PileFoundationDesign {

    companion object {
        // SBC 304 material safety factors

        // SBC 304 strength reduction factors
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val PHI_COMPRESSION = 0.65

        // Load factors
        private const val LF_DL = 1.4
        private const val LF_LL = 1.6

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
        val codeNotes = mutableListOf<String>()

        codeNotes.add(CodeReference.SBC.PILE_CAPACITY)
        codeNotes.add("Pile foundation design: geotechnical rows are estimates (no SBC 304 geotechnical clause supplied)")
        codeNotes.add("Pile Type: ${input.pileType.displayName}, Soil: ${input.soilType.displayName}")
        codeNotes.add("SBC 304 Table 21.2.1 (printed pp.167-168): φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_tied = $PHI_COMPRESSION - SBC 304 has no γc/γs material factors")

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
            pileType = input.pileType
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
        val netCapacity = capacity.allowableCapacity - negSkinFriction
        val axialOk = netCapacity >= input.axialLoad
        val lateralUtilRatio = if (lateralResult.allowableLateralCapacity > 0) {
            input.lateralLoad / lateralResult.allowableLateralCapacity
        } else 0.0
        val maxUtil = maxOf(
            if (netCapacity > 0) input.axialLoad / netCapacity else 2.0,
            lateralUtilRatio,
            capacity.utilizationRatio
        )
        val overallSafe = axialOk && lateralOk && settlement.isOk && pileReinf.isSafe

        if (!axialOk) warnings.add(String.format(
            "Pile capacity %.0f kN < axial load %.0f kN", netCapacity, input.axialLoad
        ))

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
            utilizationRatio = min(maxUtil, 2.0),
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
        val fs = input.safetyFactor

        var Qs = 0.0  // shaft resistance (kN)
        var Qb = 0.0  // end bearing (kN)

        when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY -> {
                // Alpha method — geotechnical method, no SBC 304 clause supplied
                val alpha = calculateAlphaFactor(input.cu, input.pileType)
                Qs = alpha * input.cu * PI * D * L
                Qb = 9.0 * input.cu * PI * D * D / 4.0  // Nc = 9
            }
            com.civileg.app.domain.SoilType.SAND -> {
                // Beta method — geotechnical method, no SBC 304 clause supplied
                val K = calculateKFactor(input.pileType)
                val beta = K * tan(input.phi * PI / 180.0)
                val avgEffStress = input.gammaSoil * L / 2.0
                Qs = beta * avgEffStress * PI * D * L
                // End bearing: Nq from Berezantzev
                val Nq = exp(PI * tan(input.phi * PI / 180.0)) *
                         tan(PI / 4 + input.phi * PI / 360.0).pow(2)
                Qb = Nq * input.gammaSoil * L * PI * D * D / 4.0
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

        // Water table correction — geotechnical method, no SBC 304 clause supplied
        if (input.waterTableDepth < L) {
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
        // No gamma_c/gamma_s in SBC: design strength uses phi factors (Table 21.2.1, printed pp.167-168).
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
        val steelWeight = (AsProvided * capWidth / 1e6 + AsProvided * capLength / 1e6) * STEEL_UNIT_WEIGHT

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

        val Q = input.axialLoad          // kN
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

        // Individual pile capacity estimate (uses average soil parameters)
        val singleCapacity = 500.0  // kN (conservative default)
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
        val K = 0.5  // at-rest coefficient
        val delta = input.phi * 2.0 / 3.0 * PI / 180.0  // δ ≈ 0.67φ
        val qf = K * tan(delta) * avgStress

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

        // Factored loads
        val Pu = axialLoad * LF_DL       // kN (use DL factor as conservative)
        val Mu = moment * LF_DL          // kN.m

        // SBC 304 = ACI 318-14 format: no gamma_c/gamma_s. Eq 22.4.2.2 (printed pp.172-173):
        // Po = 0.85.f'c.(Ag - As) + fy.As with cylinder f'c = 0.8.fcu; steel at fy under phi.
        val fcDesign = 0.85 * 0.8 * input.fcu  // MPa - Whitney block stress 0.85.f'c
        val fsDesign = input.fy                // MPa

        // ── Axial capacity check ──────────────────────────────────
        // φPn = φ[0.67×fcu/γc × (Ag - As) + fy/γs × As]
        val minAs = MIN_REIN_RATIO * Ag
        val maxAs = 0.08 * Ag

        // Required As from combined axial + moment
        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val leverArm = d * 0.7  // conservative

        var AsRequired = 0.0
        if (MuNmm > 0 && leverArm > 0) {
            AsRequired = max(0.0, (MuNmm - PuN * (d - D / 2.0)) / (PHI_FLEXURE * fsDesign * leverArm))
        }

        // Minimum from axial: As_min from φPn ≥ Pu
        val AsMinAxial = if (fcDesign > 0) {
            max(0.0, (PuN / PHI_COMPRESSION - fcDesign * Ag) / (fsDesign - fcDesign))
        } else minAs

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
        val Pn = PHI_COMPRESSION * (
            fcDesign * (Ag - AsTotal) + fsDesign * AsTotal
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