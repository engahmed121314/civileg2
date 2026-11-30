package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import com.civileg.app.domain.entities.GenericSafetyCheck

/**
 * One verdict contract for seismic output. Source-supported checks: ECP 201 base shear (Farghal notes)
 * and SBC 301 height limit. Equivalent-SDOF roof displacement is an indicative estimate, not a
 * multi-storey interstorey drift check, and stability/P-delta/structural checks are not assessed.
 * Therefore: never PASS; INCOMPLETE (assessmentPending) unless a known failure exists (FAIL).
 */
internal object SeismicExportStatus {
    /** Known failure only: a source-supported check failed. SDOF estimate alone is not one. */
    @Suppress("UNUSED_PARAMETER")
    fun driftFailed(r: SeismicBaseShearResult): Boolean = false

    /** false = known failure (caller passes SBC height-limit failure); otherwise not a verified pass. */
    @Suppress("UNUSED_PARAMETER")
    fun isSafe(r: SeismicBaseShearResult): Boolean = true

    /** Required checks (interstorey drift, P-delta, member design) are absent: always INCOMPLETE. */
    @Suppress("UNUSED_PARAMETER")
    fun assessmentPending(r: SeismicBaseShearResult): Boolean = true

    /** Archived designs are never stored as a verified pass. */
    @Suppress("UNUSED_PARAMETER")
    fun archivedIsSafe(r: SeismicBaseShearResult): Boolean = false

    @Suppress("UNUSED_PARAMETER")
    fun checks(r: SeismicBaseShearResult): List<GenericSafetyCheck> = emptyList()
}
