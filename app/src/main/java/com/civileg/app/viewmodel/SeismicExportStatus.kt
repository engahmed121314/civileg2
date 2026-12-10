package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import com.civileg.app.domain.entities.GenericSafetyCheck

/**
 * One verdict contract for seismic output. Source-supported checks: ECP 201 base shear (ECP 201-2012)
 * and the SBC 301 height limit. Equivalent-SDOF roof displacement is an indicative estimate, not a
 * multi-storey interstorey drift check; stability, P-delta and member checks are not assessed.
 * Verdict: FAIL when a source-supported check failed, otherwise INCOMPLETE. Never PASS.
 */
internal object SeismicExportStatus {
    enum class Verdict { FAIL, INCOMPLETE }

    /**
     * The height limit has three outcomes, not two. SDC A carries no Table 12-1 limit at all - the table's limits
     * begin at SDC B - so SBC301SeismicElf sets the nullable to null there as a decision, not as a missing answer.
     * [heightLimitState] is the only place that null is read; every when over the state is exhaustive with no
     * else, so a fourth state breaks the build instead of falling through to a default.
     */
    enum class HeightLimitState { PASS, FAIL, NOT_APPLICABLE }

    fun heightLimitState(heightLimitOk: Boolean?): HeightLimitState = when (heightLimitOk) {
        true -> HeightLimitState.PASS
        false -> HeightLimitState.FAIL
        null -> HeightLimitState.NOT_APPLICABLE
    }

    /** FAIL outranks INCOMPLETE. Only a real SBC 301 height-limit failure is a known failure today. */
    fun verdict(heightLimitOk: Boolean?): Verdict = verdict(heightLimitState(heightLimitOk))

    fun verdict(state: HeightLimitState): Verdict = when (state) {
        HeightLimitState.FAIL -> Verdict.FAIL
        HeightLimitState.PASS, HeightLimitState.NOT_APPLICABLE -> Verdict.INCOMPLETE
    }

    /**
     * The drawing knows one flag: PdfDrawingGenerator prints PRELIMINARY for true and REVIEW for false, which is
     * its standing posture word and the honest one. A limit that does not apply is not a failure, so it keeps
     * PRELIMINARY; the check row is what explains why nothing was compared.
     */
    fun drawingIsSafe(state: HeightLimitState): Boolean = when (state) {
        HeightLimitState.FAIL -> false
        HeightLimitState.PASS, HeightLimitState.NOT_APPLICABLE -> true
    }

    /** The report's overall flag. Assessment is pending on this page whatever the limit says, so the banner
     *  reads PRELIMINARY for PASS and for NOT_APPLICABLE, and FAIL only for a listed failed row. */
    fun reportIsSafe(state: HeightLimitState): Boolean = when (state) {
        HeightLimitState.PASS -> true
        HeightLimitState.FAIL, HeightLimitState.NOT_APPLICABLE -> false
    }

    /** Persisted/exported status string; INCOMPLETE is stored explicitly so it is not read as a failure. */
    fun statusLabel(heightLimitOk: Boolean?): String = verdict(heightLimitOk).name

    /**
     * The height-limit rows the report prints, one per state. FAIL lists the assessed failure; NOT_APPLICABLE
     * lists the clause statement with no number and no verdict, because a limit that does not exist in SDC A
     * cannot be compared and must not be reported as a pass, a failure, or an absence.
     */
    fun checks(heightM: Double, heightLimitM: Double?, heightLimitOk: Boolean?): List<GenericSafetyCheck> =
        when (heightLimitState(heightLimitOk)) {
            HeightLimitState.NOT_APPLICABLE -> listOf(GenericSafetyCheck(
                name = "Structural height hn: Table 12-1 sets no height limit in SDC A",
                calculated = heightM,
                limit = Double.NaN,
                unit = "m",
                passed = false,
                reference = SBC_TABLE_12_1,
                notAssessed = true,
                reason = SDC_A_NO_HEIGHT_LIMIT
            ))
            HeightLimitState.PASS -> emptyList()
            HeightLimitState.FAIL -> when {
                // A failure with no limit row to print would be a verdict with nothing behind it.
                heightLimitM == null -> emptyList()
                // Table 12-1 "NP": the system is not permitted in this SDC at any height.
                heightLimitM < 0.0 -> listOf(GenericSafetyCheck(
                    name = "Structural system permitted in this seismic design category (NP = not permitted)",
                    calculated = heightM, limit = 0.0, unit = "m", passed = false,
                    reference = SBC_TABLE_12_1, notAssessed = false
                ))
                else -> listOf(GenericSafetyCheck(
                    name = "Structural height hn <= limit for the structural system in this seismic design category",
                    calculated = heightM, limit = heightLimitM, unit = "m", passed = false,
                    reference = SBC_TABLE_12_1, notAssessed = false
                ))
            }
        }

    /** SBC 301-CR-2018 Table 12-1, "Structural system limitations including structural height hn (m)" columns B..F. */
    const val SBC_TABLE_12_1 = "SBC 301-CR-2018 Table 12-1 (height limits by SDC, printed; section 12.2.1)"

    /**
     * SDC A in the table's own terms: the columns start at B, so there is no limit to compare against. Stated as
     * a fact about the table, with no verdict word and no claim that a limit was checked.
     */
    const val SDC_A_NO_HEIGHT_LIMIT =
        "SDC A: Table 12-1's height limits begin at SDC B, so no height limit applies to this structure and this row compares nothing."

    /** Required checks (interstorey drift, P-delta, member design) are absent: always pending. */
    @Suppress("UNUSED_PARAMETER")
    fun assessmentPending(r: SeismicBaseShearResult): Boolean = true

    @Suppress("UNUSED_PARAMETER")
    fun driftFailed(r: SeismicBaseShearResult): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    fun isSafe(r: SeismicBaseShearResult): Boolean = true

    /** Archived flag is never a pass. It is not a failure either: read [statusLabel]. */
    @Suppress("UNUSED_PARAMETER")
    fun archivedIsSafe(r: SeismicBaseShearResult): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    fun checks(r: SeismicBaseShearResult): List<GenericSafetyCheck> = emptyList()
}
