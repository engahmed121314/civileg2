package com.civileg.app.viewmodel

/**
 * The footing report's two "what this design did not do" rows, kept out of the view model so the
 * shape can be tested without a solved footing behind it.
 *
 * The rows are separate on purpose and must never merge into one. "Checks that did not run" is
 * about the assessment: a safety check the engine could not evaluate. "Drawing details not
 * defined" is about the sheet: column starter data the engine never saw. One is a gap in the
 * verdict, the other is a gap in the drawing, and a reader who saw them on one line would take a
 * missing drawing detail for a passing check.
 *
 * Each row is present only when its own list is populated, so the report prints one row, one row,
 * or two - never an empty row with a blank value.
 */
internal fun footingIncompleteRows(
    assessmentIncomplete: List<String>?,
    sheetIncomplete: List<String>?,
): Map<String, String> {
    val rows = LinkedHashMap<String, String>()
    val checks = assessmentIncomplete.orEmpty()
    if (checks.isNotEmpty()) {
        rows["Checks that did not run"] = checks.joinToString("; ")
    }
    val sheet = sheetIncomplete.orEmpty()
    if (sheet.isNotEmpty()) {
        rows["Drawing details not defined"] = sheet.joinToString("; ")
    }
    return rows
}
