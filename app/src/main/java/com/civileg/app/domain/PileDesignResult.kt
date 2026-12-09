package com.civileg.app.domain

import com.civileg.app.domain.calculations.base.PileCapacityResult
import com.civileg.app.domain.calculations.base.PileCapResult
import com.civileg.app.domain.calculations.base.PileSettlementResult
import com.civileg.app.domain.calculations.base.PileGroupResult

/**
 * Comprehensive result for the complete pile foundation design.
 * Aggregates capacity, settlement, group efficiency, pile cap,
 * lateral capacity, and structural pile design.
 */
data class PileDesignResult(
    // ── Input summary ──
    val pileType: String,
    val soilType: String,
    val pileDiameterMm: Double,
    val pileLengthM: Double,
    val numberOfPiles: Int,
    val fcu: Double,
    val fy: Double,
    val axialLoad: Double = 0.0,
    val lateralLoad: Double = 0.0,
    val columnWidth: Double = 400.0,
    val columnLength: Double = 400.0,

    // ── Single pile capacity ──
    val capacityResult: PileCapacityResult,

    // ── Pile group efficiency ──
    val groupResult: PileGroupResult,

    // ── Settlement ──
    val settlementResult: PileSettlementResult,

    // ── Pile cap design ──
    val capResult: PileCapResult,

    // ── Lateral load capacity (FHWA GEC-9 6.5, free head) ──
    val lateralCapacity: Double,          // kN
    val lateralUtilizationRatio: Double,

    // ── Negative skin friction ──
    val negativeSkinFriction: Double,     // kN

    // ── Pile structural design ──
    val pileReinforcement: PileReinforcementResult,

    // ── Overall safety ──
    val isSafe: Boolean,
    val utilizationRatio: Double,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList(),
    /** True: the BOQ steel weight is the sum of the designed pile longitudinal bars and designed cap bars, not a ratio estimate. */
    val steelIsDesigned: Boolean = false,
    // MS-1: the pile the elastic distribution governs on - named so the reader can see the edge
    // pile is the one being checked. upliftPileLoadKn is 0 when no pile is in tension.
    val governingPileLabel: String = "",
    val governingPileLoadKn: Double = 0.0,
    val governingPileUtilisation: Double = 0.0,
    val upliftPileLoadKn: Double = 0.0
)
// PILE-02: the PRELIMINARY/NOT ASSESSED qualification model is removed. Every listed check has a cited
// method (concrete code, the design reference, FHWA GEC-9/10/12, the open foundation text); a missing
// input is a plain prompt in [warnings] and keeps isSafe false; the verdict is SAFE or NOT SAFE only.

/**
 * Reinforcement design result for a single pile.
 */
data class PileReinforcementResult(
    val longitudinalBars: Int,
    val longitudinalDiameter: Int,        // mm
    val longitudinalArea: Double,         // mm2
    val requiredLongitudinalArea: Double, // mm2
    val tiesDiameter: Int,                // mm
    val tiesSpacing: Int,                 // mm
    val isSafe: Boolean,
    val ratio: Double,                    // As/Ac ratio
    /** True when the ECP 0.5% floor governed the design: an app value, not a code clause; the page says so in its notes. */
    val minRatioApplied: Boolean = false,
    /** ECP 203-2025 3-2-1-2 case (ب) eccentricity brace on the material factors (gamma_c = 1.5 x brace, gamma_s = 1.15 x brace). 1.0 on the other codes, at Pu = 0 and at e/t >= 0.5. */
    val gammaBrace: Double = 1.0,
    /** How much the case-(ب) brace raised the shaft steel demand versus the flat factors, in per cent; null when the brace is 1.0 or the flat demand was zero (no meaningful percentage). */
    val steelDemandIncreasePct: Double? = null,
    /** The clear cover this shaft design ran on, mm, stamped by the lane that designed it. It is the value the
     *  effective depth was formed from, which is not always the cap's cover: a lane whose shaft carries its own
     *  constant reports that constant here, so the two results state their own numbers instead of agreeing by
     *  construction. */
    val coverMm: Double
) {
    val barString: String
        get() = if (longitudinalBars > 0) {
            "${longitudinalBars}Ø$longitudinalDiameter ties Ø$tiesDiameter @$tiesSpacing"
        } else "N/A"
}