package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.base.SeismicBaseShearResult
import com.civileg.app.domain.entities.GenericSafetyCheck
import java.util.Locale

/**
 * What a seismic export may say. The engines compute base shear and an equivalent-SDOF drift ESTIMATE
 * (ECPSeismic, SBCSeismic, ACISeismic). That estimate and its 0.005h reference are not a verified code
 * drift model, so the export never claims a drift pass or a drift failure. The report is always
 * PRELIMINARY, and the archived flag is never a pass.
 */
internal object SeismicExportStatus {
    /**
     * The seismic code label printed on screen and in the report. One source of truth: the page and
     * the export cannot drift apart. ASCE 7 and ECP 201 editions are not verified in this app (the
     * ACI engine cites both ASCE 7-16 and 7-22), so no edition is printed for ASCE.
     */
    fun codeLabel(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
        com.civileg.app.domain.entities.DesignCode.ECP -> "ECP 201 - Egyptian Code"
        com.civileg.app.domain.entities.DesignCode.ACI -> "ASCE 7 / ACI 318 - adopted basis, edition not verified"
        com.civileg.app.domain.entities.DesignCode.SBC -> "SBC 301 - Saudi Code"
    }

    /** Never a verified failure: the drift limit is not a verified code check. */
    @Suppress("UNUSED_PARAMETER")
    fun driftFailed(r: SeismicBaseShearResult): Boolean = false

    /**
     * The only assessed verdict this page has is the SBC height limit. When there is no SBC ELF
     * result (ECP, ACI) nothing has been assessed, so the export is never flagged safe: a null
     * height limit means "not assessed", not "passes".
     */
    fun isSafe(r: SeismicBaseShearResult, heightLimitOk: Boolean?): Boolean = heightLimitOk == true

    @Suppress("UNUSED_PARAMETER")
    fun assessmentPending(r: SeismicBaseShearResult): Boolean = true

    /** An archived design is never stored as a verified pass. */
    @Suppress("UNUSED_PARAMETER")
    fun archivedIsSafe(r: SeismicBaseShearResult): Boolean = false

    /**
     * Results section of the report. Base shear, period and the drift estimate are printed when the
     * engine produced them; the drift row is a number, never a verdict.
     */
    fun results(r: SeismicBaseShearResult, spectralAccel: Double? = null): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        out["Base shear V"] = String.format(Locale.US, "%.2f kN", r.baseShear)
        if (r.fundamentalPeriod > 0.0) {
            out["Fundamental period T"] = String.format(Locale.US, "%.3f s", r.fundamentalPeriod)
        }
        if (spectralAccel != null && spectralAccel > 0.0) {
            out["Spectral acceleration Sa"] = String.format(Locale.US, "%.4f g", spectralAccel)
        }
        out["Zone / soil / importance / R"] = String.format(
            Locale.US, "Z=%.2f  S=%.2f  I=%.2f  R=%.2f",
            r.zoneFactor, r.soilFactor, r.importanceFactor, r.responseModification
        )
        if (r.driftAssessed) {
            out["Story drift estimate (average per storey)"] =
                String.format(Locale.US, "%.2f mm", r.maxStoryDrift)
            out["Drift reference limit"] = String.format(Locale.US, "%.2f mm", r.allowableDrift)
            out["Drift ratio"] = String.format(Locale.US, "%.5f", r.driftRatio)
            out["Roof displacement (design)"] =
                String.format(Locale.US, "%.2f mm", r.roofDisplacement)
        }
        if (r.warnings.isNotEmpty()) {
            out["Engine warnings"] = r.warnings.joinToString("; ")
        }
        return out
    }

    /**
     * Checks section of the report. The drift estimate is shown as a PRELIMINARY row (notAssessed),
     * never as a pass or a failure: the 0.005h reference is not a verified code drift check, and the
     * engine's drift number is an SDOF estimate, not the elastic deflection SBC 301 12.8.6 requires.
     */
    fun checks(r: SeismicBaseShearResult): List<GenericSafetyCheck> =
        if (!r.driftAssessed) {
            emptyList()
        } else {
            listOf(
                GenericSafetyCheck(
                    name = "Story drift estimate vs reference",
                    calculated = r.maxStoryDrift,
                    limit = r.allowableDrift,
                    unit = "mm",
                    passed = false,
                    reference = "Equivalent-SDOF estimate, not a verified drift model: " +
                        "SBC 301 12.8.6 drift needs elastic deflections from a structural analysis",
                    notAssessed = true
                )
            )
        }
}
