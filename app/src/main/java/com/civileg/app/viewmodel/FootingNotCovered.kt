package com.civileg.app.viewmodel

/** Heading of the report entry that lists what a footing design does not cover. One string for every footing report. */
internal const val FOOTING_NOT_COVERED_KEY = "What the design does not cover"

/**
 * The report entry for the reasons a footing check could not run: empty when every check ran, otherwise one entry whose value is the reasons
 * themselves (each states the geometry or condition and what to change). The entry heading describes the content; it is not a status word.
 */
internal fun footingNotCoveredEntry(reasons: List<String>): Map<String, String> =
    if (reasons.isEmpty()) emptyMap() else mapOf(FOOTING_NOT_COVERED_KEY to reasons.joinToString("; "))
