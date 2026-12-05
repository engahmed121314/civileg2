package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.GenericSafetyCheck
import java.io.File

/**
 * Status rules for the steel weld and bolt PDF exports.
 *
 * A capacity on its own is not a verdict. The old code printed SAFE for any capacity above zero and
 * checked it against a demand of 0.0. A verdict exists only when a full design run supplied a real
 * applied force, which shows up as a utilization ratio and a design pass flag.
 */
internal object ConnectionExportStatus {
    fun isAssessed(utilizationRatio: Double?, designIsSafe: Boolean?): Boolean =
        utilizationRatio != null && designIsSafe != null && utilizationRatio.isFinite() && utilizationRatio > 0.0

    fun isSafe(utilizationRatio: Double?, designIsSafe: Boolean?): Boolean =
        isAssessed(utilizationRatio, designIsSafe) && designIsSafe == true

    fun statusText(utilizationRatio: Double?, designIsSafe: Boolean?): String = when {
        !isAssessed(utilizationRatio, designIsSafe) -> "Capacity only. No demand was supplied, so the connection is not assessed."
        designIsSafe == true -> "Capacity check passed for the entered force (utilization ${"%.2f".format(utilizationRatio)}). Other connection checks are not part of this report."
        else -> "Capacity check failed (utilization ${"%.2f".format(utilizationRatio)})"
    }

    fun checks(name: String, capacity: Double, utilizationRatio: Double?, designIsSafe: Boolean?): List<GenericSafetyCheck> =
        if (!isAssessed(utilizationRatio, designIsSafe)) emptyList()
        else listOf(GenericSafetyCheck(name, utilizationRatio!! * capacity, capacity, "kN", designIsSafe == true))
}

/**
 * Outcome handling for the weld and bolt report exports. The report writer returns null when it fails and
 * logs the reason; a caller that ignores the null leaves the user with a button that does nothing. Exactly one
 * of [onFile] and [onError] runs.
 */
internal object ConnectionPdfExport {
    const val GENERATION = "generation"
    const val FILE_WRITE = "file write"

    /** [step] says which stage failed: [GENERATION] (the report writer returned nothing or threw) or [FILE_WRITE] (it returned a file that is missing or empty). */
    fun failureMessage(label: String, step: String, cause: Throwable?): String =
        if (cause == null) "$label PDF export failed at $step: no file was produced. The reason is in the app log (EnglishPdfReporter, ExportManager)."
        else "$label PDF export failed at $step: ${cause.message?.takeIf { it.isNotBlank() } ?: cause.javaClass.simpleName}"

    fun run(label: String, generate: () -> File?, onFile: (File) -> Unit, onError: (String) -> Unit) {
        val file = try {
            generate()
        } catch (t: Throwable) {
            onError(failureMessage(label, GENERATION, t))
            return
        }
        when {
            file == null -> onError(failureMessage(label, GENERATION, null))
            !file.exists() || file.length() == 0L -> onError("$label PDF export failed at $FILE_WRITE: ${file.name} is missing or empty after generation.")
            else -> onFile(file)
        }
    }
}
