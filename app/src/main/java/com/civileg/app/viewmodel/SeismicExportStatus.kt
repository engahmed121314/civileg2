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

    /** FAIL outranks INCOMPLETE. Only a real SBC 301 height-limit failure is a known failure today. */
    fun verdict(heightLimitOk: Boolean?): Verdict =
        if (heightLimitOk == false) Verdict.FAIL else Verdict.INCOMPLETE

    /** Persisted/exported status string; INCOMPLETE is stored explicitly so it is not read as a failure. */
    fun statusLabel(heightLimitOk: Boolean?): String = verdict(heightLimitOk).name

    /** Listed assessed check for the report: shown as a FAIL row (passed=false, notAssessed=false). */
    fun checks(heightM: Double, heightLimitM: Double?, heightLimitOk: Boolean?): List<GenericSafetyCheck> =
        if (heightLimitOk == false && heightLimitM != null) listOf(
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

    /**
     * Which authority the numbers were checked against, printed on the report and on the drawing.
     *
     * ECP 201-2012 is not in the reference set. The engine's seismic tables were transcribed from the seismic
     * lateral loads lecture (file 56 of the RC design series), so the sheet says that in its own words rather than
     * carrying a seismic number that reads as if the code had been checked.
     */
    fun authorityNote(designCode: String): String = when (designCode) {
        "ECP" -> "ECP 201-2012 loads code is not in the reference set: zone factors, soil parameters, Sd and lambda " +
            "were checked against the seismic lateral loads lecture tables (file 56 of the RC design series), " +
            "not against the printed code."
        "SBC" -> "Checked against SBC 301-CR-2018: Tables 11-1 to 11-4 and 12-1, Eq. 12-12 to 12-17."
        else -> "Checked against the ASCE 7 equivalent lateral force provisions this page implements."
    }

    /** SBC 301-CR-2018 Table 12-1, "Structural system limitations including structural height hn (m)" columns B..F. */
    const val SBC_TABLE_12_1 = "SBC 301-CR-2018 Table 12-1 (height limits by SDC, printed; section 12.2.1)"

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
