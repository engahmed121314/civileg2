package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WallOpeningDesign

/**
 * The verdict text of the wall opening page: the drawing's single line, and the PDF report's Safety Status row.
 *
 * Neither surface may print a label where a reason belongs, and neither may send the reader to another document, so
 * the reason is the engine's own sentence ([WallOpeningDesign.Result.warningsEn]) printed verbatim. The drawing draws
 * one 16 pt line inside a band two lines deep, so it carries the status only; the sentence is printed in the report's
 * status row, on the same page as the drawing. Nothing is composed here beyond the status word.
 */
object WallOpeningVerdict {

    /** The drawing's line. Short enough for the one line the sheet draws, and no pointer. */
    fun drawingVerdict(status: WallOpeningDesign.Status): String = when (status) {
        WallOpeningDesign.Status.PASS -> "Result: PASS"
        WallOpeningDesign.Status.FAIL -> "Result: FAIL"
        WallOpeningDesign.Status.NOT_ASSESSED -> "Result: NOT CONFIRMED"
    }

    /**
     * The report's Safety Status row. Where the engine withheld a verdict, the row says so and prints the engine's own
     * warnings that withheld it, verbatim and in order, so the page states what it did not assess and why.
     */
    fun statusRow(status: WallOpeningDesign.Status, warningsEn: List<String>): String = when (status) {
        WallOpeningDesign.Status.PASS -> "SAFE (PASS)"
        WallOpeningDesign.Status.FAIL -> "UNSAFE (FAIL)"
        WallOpeningDesign.Status.NOT_ASSESSED -> {
            val reason = warningsEn.filter { it.isNotBlank() }.joinToString(" ")
            if (reason.isEmpty()) "NOT CONFIRMED" else "NOT CONFIRMED - $reason"
        }
    }
}
