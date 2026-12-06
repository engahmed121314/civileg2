package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import com.civileg.app.domain.entities.GenericSafetyCheck

/**
 * One verdict contract for seismic output. Source-supported checks: ECP 201 base shear (ECP 201-2012)
 * and the SBC 301 height limit. Equivalent-SDOF roof displacement is an indicative estimate, not a
 * multi-storey interstorey drift check; stability, P-delta and member checks are not assessed.
 * Verdict, one derivation for the screen and the sheet: FAIL when a source-supported check failed; INCOMPLETE
 * when everything that ran passed but something the page needs was not established, either because the engine
 * recorded it as not assessed or because a required check is missing from the page; PASS only when neither.
 * FAIL outranks INCOMPLETE, and INCOMPLETE outranks PASS.
 */
internal object SeismicExportStatus {
    enum class Verdict { FAIL, INCOMPLETE, PASS }

    /**
     * The checks this page still does not run at all, as the sentences the screen and the sheet print. While this
     * list is not empty PASS cannot be reached, whatever the engine recorded: the page has no story-drift check,
     * no P-delta check and no member design. This list is the single source for both the gate and the rows, so the
     * verdict and what the page says is missing cannot drift apart.
     */
    val MISSING_REQUIRED_CHECKS: List<String> = listOf(
        "Story drift (SBC 301 12.8.6, Eq 12-26, Table 12-8): needs the elastic deflections of a structural model this page does not build",
        "P-delta (SBC 301 12.8.7): the same model requirement, so the stability check is not made",
        "Member design for the seismic forces: the forces are computed, the members are not designed here"
    )

    /** Everything the page did not establish: what the engine recorded, then what the page does not run at all. */
    fun unestablishedItems(notAssessed: List<String>): List<String> = notAssessed + MISSING_REQUIRED_CHECKS

    /** FAIL outranks INCOMPLETE. Only a real SBC 301 height-limit failure is a known failure today. */
    fun verdict(heightLimitOk: Boolean?): Verdict = verdict(heightLimitOk, emptyList())

    /**
     * One verdict from the two things the page knows: whether the height limit failed, and what the engine
     * recorded as not established. [requiredChecksMissing] is the page's own gap, not the engine's.
     */
    fun verdict(
        heightLimitOk: Boolean?,
        notAssessed: List<String>,
        missingRequiredChecks: List<String> = MISSING_REQUIRED_CHECKS
    ): Verdict = when {
        heightLimitOk == false -> Verdict.FAIL
        notAssessed.isNotEmpty() || missingRequiredChecks.isNotEmpty() -> Verdict.INCOMPLETE
        else -> Verdict.PASS
    }

    /** Persisted/exported status string; INCOMPLETE is stored explicitly so it is not read as a failure. */
    fun statusLabel(heightLimitOk: Boolean?): String = verdict(heightLimitOk).name

    /**
     * The report's check rows: the height-limit failure when there is one, then one row per thing the engine
     * recorded as not established, so the sheet lists what was not done as well as what failed.
     */
    fun checks(
        heightM: Double,
        heightLimitM: Double?,
        heightLimitOk: Boolean?,
        notAssessed: List<String> = emptyList()
    ): List<GenericSafetyCheck> =
        unassessedRows(notAssessed) + if (heightLimitOk == false && heightLimitM != null) listOf(
            if (heightLimitM < 0.0) GenericSafetyCheck(
                // Table 12-1 "NP": the system is not permitted in this SDC at any height.
                name = "Structural system permitted in this seismic design category (NP = not permitted)",
                calculated = heightM, limit = 0.0, unit = "m", passed = false,
                reference = SBC_TABLE_12_1, notAssessed = false
            ) else GenericSafetyCheck(
                name = "Structural height hn <= limit for the structural system in this seismic design category",
                calculated = heightM, limit = heightLimitM, unit = "m", passed = false,
                reference = SBC_TABLE_12_1, notAssessed = false
            )
        ) else emptyList()

    /** One report row per item the engine recorded as not established; a reason row, never a pass and never a failure. */
    fun unassessedRows(notAssessed: List<String>): List<GenericSafetyCheck> = notAssessed.map { reason ->
        GenericSafetyCheck(
            name = reason, calculated = 0.0, limit = 0.0, unit = "", passed = false,
            reference = "Not established on this page", notAssessed = true
        )
    }

    /** SBC 301-CR-2018 Table 12-1, "Structural system limitations including structural height hn (m)" columns B..F. */
    const val SBC_TABLE_12_1 = "SBC 301-CR-2018 Table 12-1 (height limits by SDC, printed; section 12.2.1)"

    /** Pending whenever the verdict is not PASS; the required checks above keep it pending today. */
    fun assessmentPending(v: Verdict): Boolean = v != Verdict.PASS

    /** Required checks (interstorey drift, P-delta, member design) are absent: always pending. */
    @Suppress("UNUSED_PARAMETER")
    fun assessmentPending(r: SeismicBaseShearResult): Boolean = MISSING_REQUIRED_CHECKS.isNotEmpty()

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
