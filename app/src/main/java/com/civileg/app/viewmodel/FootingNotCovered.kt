package com.civileg.app.viewmodel

/** Heading of the report entry that lists what a footing design does not cover. One string for every footing report. */
internal const val FOOTING_NOT_COVERED_KEY = "What the design does not cover"

/**
 * The report entry for the reasons a footing check could not run: empty when every check ran, otherwise one entry whose value is the reasons
 * themselves (each states the geometry or condition and what to change). The entry heading describes the content; it is not a status word.
 */
internal fun footingNotCoveredEntry(reasons: List<String>): Map<String, String> =
    if (reasons.isEmpty()) emptyMap() else mapOf(FOOTING_NOT_COVERED_KEY to reasons.joinToString("; "))

/**
 * The "Is Safe" report row of a footing. Three states, because a check that did not run is neither safe nor unsafe:
 * NO when a computed check failed, PRELIMINARY plus the reasons when none failed but a check could not run, YES only when every check ran and passed.
 */
internal fun footingSafeRowText(noComputedFailure: Boolean, reasons: List<String>): String = when {
    !noComputedFailure -> "NO"
    reasons.isNotEmpty() -> "PRELIMINARY: " + reasons.joinToString("; ")
    else -> "YES"
}
