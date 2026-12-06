package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.PileCapInput
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.PileGroupInput
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType

/**
 * Unified interface for pile foundation design per any structural code.
 * Covers: single pile capacity, pile cap design, settlement,
 * group efficiency, lateral load, and negative skin friction.
 */
interface PileFoundationDesign {

    /**
     * Complete pile foundation design — runs all sub-calculations
     * and returns an aggregated [PileDesignResult].
     */
    fun designPile(input: PileInput): PileDesignResult

    /**
     * Single pile geotechnical capacity:
     * shaft friction + end bearing (ultimate & allowable).
     */
    fun calculatePileCapacity(input: PileInput): PileCapacityResult

    /**
     * Pile cap structural design:
     * punching shear, beam shear, flexural reinforcement.
     */
    fun designPileCap(input: PileCapInput): PileCapResult

    /**
     * Pile settlement: immediate settlement of one pile from the service load
     * (open foundation text Eq 6.92 + Fig 6.66), group settlement factor Eq 6.96.
     */
    fun calculateSettlement(input: PileInput): PileSettlementResult

    /**
     * Pile group efficiency (FHWA GEC-12 section 7.2.2) and group capacity,
     * including the block-failure check (GEC-12 Eq 7-36/7-37) for clay groups.
     */
    fun checkGroupEfficiency(input: PileGroupInput): PileGroupResult

    /**
     * Lateral load capacity: short-pile free-head limit-equilibrium method
     * (FHWA GEC-9 section 6.5). No row for rock sockets (computed = false).
     * @return ultimate lateral capacity of one pile in kN
     */
    fun calculateLateralCapacity(input: PileInput): LateralLoadResult

    /**
     * Negative skin friction calculation for compressible soil layers.
     * @return negative skin friction force in kN
     */
    fun calculateNegativeSkinFriction(input: PileInput): Double

    /**
     * Structural design of the pile itself (reinforcement for axial + lateral).
     */
    fun designPileReinforcement(input: PileInput, axialLoad: Double, moment: Double): com.civileg.app.domain.PileReinforcementResult
}

// ══════════════════════════════════════════════════════════════
// RESULT DATA CLASSES
// ══════════════════════════════════════════════════════════════

data class PileCapacityResult(
    val ultimateCapacity: Double,       // kN
    val allowableCapacity: Double,       // kN
    val shaftResistance: Double,         // kN
    val endBearingResistance: Double,    // kN
    val fs: Double,                      // factor of safety
    val utilizationRatio: Double
)

data class PileCapResult(
    val capWidth: Double,                // mm
    val capLength: Double,               // mm
    val capThickness: Double,            // mm
    val punchingShearOk: Boolean,
    val punchingShearStress: Double,     // MPa
    val punchingShearCapacity: Double,   // MPa
    val beamShearOk: Boolean,
    val beamShearStress: Double,         // MPa
    val beamShearCapacity: Double,       // MPa
    val flexuralReinforcement: RebarDetail,
    val punchingReinforcement: RebarDetail?,
    val concreteVolume: Double,          // m3
    val steelWeight: Double,             // kg
    /** Bars along x (cap width direction), spread over the cap length. flexuralReinforcement is the governing one. */
    val reinforcementAlongX: RebarDetail? = null,
    /** Bars along y (cap length direction), spread over the cap width. */
    val reinforcementAlongY: RebarDetail? = null,
    /** Plain notes on what the cap design did and did not check. */
    val notes: List<String> = emptyList(),
    /** Punching of the governing pile through the cap (stress and capacity in MPa); capacity 0 when no pile is in compression. */
    val pilePunchingOk: Boolean = true,
    val pilePunchingStress: Double = 0.0,
    val pilePunchingCapacity: Double = 0.0,
    /** True when the cap is still over-reinforced at the 2500 mm page limit: no cap flexure steel is issued and the verdict must not read SAFE. */
    val flexureOverReinforced: Boolean = false,
    /** Top shrinkage/temperature mat along x: ECP 203-2025 6-7-2-2-6 requires it and points to 6-7-4 for the amount (0.15% of the actual concrete section for high-strength steel, 0.25% for ordinary steel, five 10 mm bars per metre each way); null on engines that do not issue one. */
    val topReinforcementAlongX: RebarDetail? = null,
    /** Top shrinkage/temperature mat along y. */
    val topReinforcementAlongY: RebarDetail? = null
)

data class RebarDetail(
    val bars: Int,
    val diameter: Int,                   // mm
    val spacing: Int,                    // mm
    val area: Double,                    // mm2
    val requiredArea: Double,            // mm2
    val ratio: Double
) {
    val barString: String
        get() = if (bars > 0) "${bars}Ø$diameter @$spacing" else "N/A"
}

data class PileSettlementResult(
    val immediateSettlement: Double,     // mm (single pile, at the average per-pile service load)
    val consolidationSettlement: Double, // mm (not computed separately; kept 0)
    val totalSettlement: Double,         // mm (group settlement = Rs x single)
    val allowableSettlement: Double,     // mm (user input)
    val isOk: Boolean,
    /** PILE-02: false when an input the method needs is missing (Es, allowable settlement) or the soil
     *  has no settlement row (rock): the page shows a plain input prompt or no row, never a fake number. */
    val computed: Boolean = true,
    /** PILE-SET-1: why the settlement check did not run; null when [computed]. The sheet names the check as not
     *  run once, with this reason, so a reader can tell "checked and passed" from "never ran". */
    val notComputedReason: String? = null
)

/**
 * PILE-SET-1: why the settlement check did not run. All three code lanes test the same three conditions, so the
 * wording lives here once instead of three times.
 */
fun pileSettlementNotComputedReason(input: PileInput): String = when {
    input.soilType == SoilType.ROCK ->
        "Settlement: not run - the elastic settlement formula on this page is for a friction pile in soil, and a rock socket has no settlement row."
    input.soilModulusEsMpa <= 0.0 ->
        "Settlement: not run - the soil modulus Es is not entered, and the elastic settlement formula divides by it."
    else ->
        "Settlement: not run - the allowable settlement is not entered, so there is nothing to compare a computed settlement against."
}

/**
 * PILE-SET-1: the one line that names the settlement check as not run. Null when the check ran, and null when a
 * missing-input prompt already names it (pileInputPrompts says which input the check waits for). The rock socket is
 * the case that was otherwise silent: the page read SAFE with no settlement row and no note at all.
 */
fun pileSettlementNotRunLine(input: PileInput, settlement: PileSettlementResult): String? {
    if (settlement.computed) return null
    if (input.soilType != SoilType.ROCK) return null
    return settlement.notComputedReason
}

data class PileGroupResult(
    val efficiencyFactor: Double,
    val groupCapacity: Double,           // kN
    val individualCapacity: Double,      // kN
    val spacing: Double,                 // mm
    val numberOfPiles: Int,
    val pattern: String                  // "2x2", "3x3", etc.
)

/**
 * Result for the lateral load analysis of ONE pile (FHWA GEC-9 section 6.5).
 */
data class LateralLoadResult(
    val ultimateLateralCapacity: Double,  // kN
    val allowableLateralCapacity: Double, // kN (ultimate / effective safety factor of the load case)
    val maxBendingMoment: Double,         // kN.m
    val depthToFixity: Double,            // m (0: the short-pile limit-equilibrium method has no fixity depth)
    val deflectionAtHead: Double,         // mm (0: the method gives no deflection)
    /** PILE-02: false for rock sockets, which have no lateral row. */
    val computed: Boolean = true
)
