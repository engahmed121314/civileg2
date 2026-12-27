// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode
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

    /**
     * Listed check for the report. A failure is a FAIL row (passed=false, notAssessed=false). The third state - an
     * SBC design whose SDC has no Table 12-1 height-limit column - is a NOT ASSESSED row that carries the clause
     * statement and the reason, never a verdict word: nothing was compared, so nothing was passed or failed.
     */
    fun checks(
        heightM: Double,
        heightLimitM: Double?,
        heightLimitOk: Boolean?,
        /** True when this result came from the SBC path, so a null state means SDC A rather than no seismic result. */
        sbcDesign: Boolean = false
    ): List<GenericSafetyCheck> =
        if (sbcDesign && heightLimitOk == null) listOf(
            GenericSafetyCheck(
                name = "Structural height limit for the structural system in this seismic design category",
                calculated = heightM, limit = 0.0, unit = "m", passed = false,
                reference = SBC_TABLE_12_1, notAssessed = true,
                reason = "Table 12-1 prints a height-limit column for SDC B to F only, and this structure is in SDC A, " +
                    "which has none; 11.7.1 puts an SDC A structure under Section 1.5. No height limit applies here, " +
                    "so nothing was compared and no verdict is given."
            )
        ) else if (heightLimitOk == false && heightLimitM != null) listOf(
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

    /** SBC 301-CR Table 12-1, "Structural system limitations including structural height hn (m)" columns B..F. */
    const val SBC_TABLE_12_1 = "SBC 301-CR Table 12-1 (height limits by SDC, printed; section 12.2.1)"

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

    /** The code name a seismic sheet and report subtitle print: the name only, never an edition year. */
    fun codeName(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "ECP 201"
        DesignCode.ACI -> "ASCE 7 / IBC"
        DesignCode.SBC -> "SBC 301"
    }

    /**
     * The value the saved design's storyDrift column receives. Every code but ECP stores the result's own
     * maxStoryDrift, as before. ECP stores 0.0, which is what its lane always wrote: its engine returned no
     * drift before the interstorey comparison existed, and that comparison has no stored fields of its own yet,
     * so the column must not start carrying its millimetre value.
     */
    fun archivedStoryDrift(r: SeismicBaseShearResult, code: DesignCode): Double =
        if (code == DesignCode.ECP) 0.0 else r.maxStoryDrift

    @Suppress("UNUSED_PARAMETER")
    fun checks(r: SeismicBaseShearResult): List<GenericSafetyCheck> = emptyList()
}
