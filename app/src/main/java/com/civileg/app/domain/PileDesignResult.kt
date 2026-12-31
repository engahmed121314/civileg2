package com.civileg.app.domain

import com.civileg.app.domain.calculations.base.PileCapacityResult
import com.civileg.app.domain.calculations.base.PileCapResult
import com.civileg.app.domain.calculations.base.PileSettlementResult
import com.civileg.app.domain.calculations.base.PileGroupResult

/**
 * What one line of [PileDesignResult.warnings] is for.
 *
 * The distinction the sheet and the card both need: a BUILDING warning changes how the drawing or the quantities are
 * built - a geometry the cap cannot take, a refusal, a substituted load - and a reader who misses it draws the wrong
 * thing. A NOT_ASSESSED line says a check did not run or an input it needs is missing, and it is the reason the verdict
 * is not SAFE: it is printed unfolded, before the fold, because a reader who cannot see it reads a capacity as a
 * design. An EXPLANATION says what a check that DID run did or did not assess; it belongs in the report, and on the page
 * it can start folded. Nothing here is inferred from the text: the engine states the kind where it emits the line, so a
 * later reader can change a warning's wording without silently moving it between the lists.
 */
enum class PileWarningKind {
    BUILDING,
    NOT_ASSESSED,
    EXPLANATION;

    companion object {
        /** The kind a record saved before this field existed is read as: printed rather than hidden. */
        val LEGACY: PileWarningKind = BUILDING
    }
}

/**
 * Splits [warnings] by [kinds], position by position.
 *
 * A record with no kinds at all is a record saved before the field existed, and every warning in it counts as BUILDING:
 * an unclassified note is printed, never hidden. A record whose kinds are shorter than its warnings treats the extra
 * warnings the same way, for the same reason.
 */
internal fun partitionPileWarnings(
    warnings: List<String>,
    kinds: List<PileWarningKind>
): Triple<List<String>, List<String>, List<String>> {
    if (kinds.isEmpty()) return Triple(warnings, emptyList(), emptyList())
    val building = ArrayList<String>()
    val notAssessed = ArrayList<String>()
    val explanation = ArrayList<String>()
    warnings.forEachIndexed { i, line ->
        when (kinds.getOrNull(i)) {
            PileWarningKind.NOT_ASSESSED -> notAssessed += line
            PileWarningKind.EXPLANATION -> explanation += line
            else -> building += line
        }
    }
    return Triple(building, notAssessed, explanation)
}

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
    /**
     * Centre-to-centre pile spacing, mm, as the design used it. The engines take it as a multiple of the diameter, and
     * the result carries the millimetres so the cap can be checked against the pile layout rather than against the
     * diameter alone: a cap too small for its layout is built, and no other number on the card shows it.
     */
    val pileSpacingMm: Double = 0.0,
    /** The pile pattern the design was made for, as entered ("2x2"). Empty on a record saved before it was carried. */
    val pilePattern: String = "",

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
    /**
     * One kind per line of [warnings], by position, stated by the engine where it emits the line. Empty on a record
     * saved before the field existed, and every warning then reads as BUILDING.
     */
    val warningKinds: List<PileWarningKind> = emptyList(),
    /**
     * The cover the pile cap was designed on, mm, from the cap input the lane handed its engine. 0 = not recorded (a
     * record saved before this field existed).
     *
     * The cap sheet drew its bars at a literal 75 mm whatever the design used, because the result carried no cover at
     * all. 0 is not 75: a sheet that finds 0 must print that the cover is not recorded rather than present the app's
     * cast-against-ground value as the design's own.
     */
    val capCoverMm: Double = 0.0,
    val codeNotes: List<String> = emptyList(),
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList(),
    /** True: the BOQ steel weight is the sum of the designed pile longitudinal bars and designed cap bars, not a ratio estimate. */
    val steelIsDesigned: Boolean = false,
    // MS-1: the pile the elastic distribution governs on - named so the reader can see the edge
    // pile is the one being checked. upliftPileLoadKn is 0 when no pile is in tension.
    val governingPileLabel: String = "",
    val governingPileLoadKn: Double = 0.0,

    val governingPileUtilisation: Double = 0.0,
    val upliftPileLoadKn: Double = 0.0,
    /**
     * The page's verdict, stated by the engine that ran the checks. Null on a result saved before this field existed:
     * the page then keeps the two-state word it always printed rather than relabelling an old record it cannot see
     * inside.
     */
    val verdict: com.civileg.app.domain.calculations.base.PileVerdict? = null
) {
    /** The warnings that change how the drawing or the quantities are built. See [PileWarningKind]. */
    val buildingWarnings: List<String>
        get() = partitionPileWarnings(warnings, warningKinds).first

    /**
     * The warnings that say a check did not run or an input it needs is missing - the reasons the verdict is not SAFE.
     *
     * Printed unfolded, before the fold, and not behind the Notes button: an EXPLANATION describes an assessment that
     * ran and can wait, while a missing input is why there is no assessment to describe. The page used to fold these
     * with the explanations, and a pile printed a capacity with nothing on the face of it saying settlement had never
     * been checked.
     */
    val notAssessedWarnings: List<String>
        get() = partitionPileWarnings(warnings, warningKinds).second

    /** The warnings that say what a check did or did not assess. See [PileWarningKind]. */
    val explanationWarnings: List<String>
        get() = partitionPileWarnings(warnings, warningKinds).third
}
// PILE-02, amended: the blanket PRELIMINARY qualifier stays removed - it fired on everything and carried nothing -
// but the two-state verdict it left behind was wrong in the other direction. Three things are now kept apart, because
// a reader acts differently on each: a check that RAN and failed is NOT SAFE; a check the app declined to assess (a
// model it does not implement, a refusal for want of geometry) is NOT ESTABLISHED; and a missing input is a prompt
// that prints the same middle state only while it is open, naming itself. The rule lives in
// domain/calculations/base/PileAssessment.kt and the engine states it on [PileDesignResult.verdict]; no screen infers
// it from the warning lists.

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
    val steelDemandIncreasePct: Double? = null
) {
    val barString: String
        get() = if (longitudinalBars > 0) {
            "${longitudinalBars}Ø$longitudinalDiameter ties Ø$tiesDiameter @$tiesSpacing"
        } else "N/A"
}