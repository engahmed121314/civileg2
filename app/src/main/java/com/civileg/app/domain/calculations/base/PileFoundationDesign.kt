// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
    /** One kind per line of [notes], by position, stated where the line is written. Empty on a record saved before it. */
    val warningKinds: List<com.civileg.app.domain.PileWarningKind> = emptyList(),
    /** Punching of the governing pile through the cap (stress and capacity in MPa); capacity 0 when no pile is in compression. */
    val pilePunchingOk: Boolean = true,
    val pilePunchingStress: Double = 0.0,
    val pilePunchingCapacity: Double = 0.0,
    /** Why the pile punching was not assessed: the critical section of a pile has no closed perimeter inside the cap. Stress and
     *  capacity stay 0 and the verdict must not read SAFE while this is set. Null when the check ran. */
    val pilePunchingRefusal: String? = null,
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
) {
    init {
        // PILE-SET-1: a settlement that did not run must carry its reason, because the sheet prints that reason.
        // A blank one would put a check with no explanation in front of a reader; that is a bug in the engine, and
        // it fails here rather than being phrased around at the printer.
        require(computed || !notComputedReason.isNullOrBlank()) {
            "A settlement result with computed = false must carry notComputedReason (see pileSettlementNotComputedReason)"
        }
    }
}

/**
 * PILE-SET-1: why the settlement check did not run. All three code lanes test the same three conditions, so the
 * wording lives here once instead of three times.
 */
fun pileSettlementNotComputedReason(input: PileInput): String = when {
    input.soilType == SoilType.ROCK ->
        "Settlement: not run - the elastic settlement formula on this page is for a friction pile in soil, and a rock socket has no settlement row."
    input.soilModulusEsMpa <= 0.0 ->
        "Settlement: not run - the soil modulus Es is not entered, and the elastic settlement formula divides by it."
    input.allowableSettlementMm <= 0.0 ->
        "Settlement: not run - the allowable settlement is not entered, so there is nothing to compare a computed settlement against."
    // No fallback sentence. A settlement that was not computed is one of the three cases above, and a caller that
    // reaches this line skipped the check without saying why. A wrong sentence printed as the reason is worse than
    // a failure here, so this is an error, not a phrase.
    else -> error(
        "Settlement was not computed and no condition explains why: fix the caller (pileSettlementNotComputedReason), do not phrase around it"
    )
}

/**
 * PILE-SET-1: the one line that names the settlement check as not run, in the engine's own words, and null when the
 * check ran. Every uncomputed settlement is named, not only the rock socket: the missing-Es and missing-allowable
 * cases print an input prompt for the field, and a prompt says which input the page waits for, but no prompt says
 * that the settlement check itself did not run. The reason is never blank (PileSettlementResult refuses to be built
 * without one), so the printer has nothing to phrase around.
 */
fun pileSettlementNotRunLine(settlement: PileSettlementResult): String? =
    if (settlement.computed) null else settlement.notComputedReason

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

/**
 * The pile steel quantity this app issues. The BOQ row is the net pile longitudinal bars plus the cap mesh, and
 * the cap card shows the cap mesh alone. Neither is the bar schedule total: a schedule is issued on this page, and
 * it adds the ties and the 40d anchorage, and it weighs the cap bars at their own diameters while the cap figure
 * uses the largest of them for every cap bar.
 */
object PileSteelBasis {
    /** The group figure the BOQ row prints. */
    val NOTE: String = "net pile longitudinal bars plus the cap mesh weighed at the largest cap bar diameter, not the " +
        "bar schedule total (the schedule adds the ties and 40d anchorage)"
    /**
     * The cap-only figure the cap card prints. It names what is absent as well as what is present: the number is the cap
     * alone, and a reader who takes it for the foundation's steel is short by the pile's own bars.
     */
    val CAP_NOTE: String = "cap mesh weighed at the largest cap bar diameter, not the bar schedule total " +
        "(the schedule adds the ties and 40d anchorage); the pile's own longitudinal bars are NOT in this figure, " +
        "which is the cap alone"
}
