package com.civileg.app.utils

/**
 * The connection's notes as one page shows them, from the engine's Arabic list and its English twin.
 *
 * One rule for the screen and for the PDF, so the paper that leaves the building cannot say less than the screen it
 * came from: the Arabic page prints [warnings], the English page prints the twin, and only when the twin covers the
 * whole list. A result whose twin is missing prints no note on the English page rather than Arabic notes over English
 * ones, which is the convention the rest of the steel pages follow. The PDF is English-only, so it asks for the
 * English page.
 *
 * A null [warningsEn] is a result restored from JSON written before that field existed.
 */
object ConnectionReportNotes {

    fun forPage(warnings: List<String>, warningsEn: List<String>?, isArabic: Boolean): List<String> = when {
        isArabic -> warnings
        warningsEn != null && warningsEn.size == warnings.size -> warningsEn
        else -> emptyList()
    }

    /**
     * The verdict line the member card prints above those notes: capacity against demand, then the verdict.
     *
     * [safeText] and [unsafeText] come from the caller so the screen keeps its string resources and the PDF keeps its
     * English, while both print the same numbers in the same order.
     */
    fun verdict(capacity: Double, appliedForce: Double, isSafe: Boolean, safeText: String, unsafeText: String): String =
        String.format("%.1f", capacity) + " kN / " + String.format("%.1f", appliedForce) + " kN - " +
            (if (isSafe) safeText else unsafeText)
}
