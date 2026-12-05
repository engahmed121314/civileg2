package com.civileg.app.utils

/**
 * The VERDICT line of the flat slab DXF sheet.
 *
 * ADR-009 keeps the sheet ASCII-only, so a reason that exists only in Arabic cannot be printed on it. The result
 * carries an English mirror for exactly this surface (FlatSlabResult.notAssessedReasonEn); where it is present the
 * line prints it. Where it is not, the line states the condition the result itself records — a non-null reason means
 * the method did not apply and no known check failed — rather than pointing the reader at another document. A sheet
 * that says "see the PDF report" is a defect in the sheet, not a property of it.
 *
 * Nothing is composed here: the reason is the engine's own sentence, and the failing checks are the engine's own
 * names. This is a line builder so the wording is testable without an engine run.
 */
object FlatSlabSheetVerdict {

    /**
     * @param reasonEn English mirror of the page's reason, null when the page has no reason.
     * @param reason the page's reason in the device language, used only when it is printable ASCII.
     * @param isSafe the engine's verdict for the panel.
     * @param failing names of the checks that failed, in the engine's own words.
     */
    fun line(reasonEn: String?, reason: String?, isSafe: Boolean, failing: List<String>): String {
        if (reasonEn != null) return "VERDICT: " + reasonEn
        if (reason != null) {
            return if (reason.all { it.code < 128 }) "VERDICT: " + reason
            else "VERDICT: THE METHOD DOES NOT APPLY TO THIS PANEL"
        }
        if (isSafe) return "VERDICT: SAFE"
        return if (failing.isEmpty()) "VERDICT: FAIL" else "VERDICT: FAIL - " + failing.joinToString(", ")
    }
}
