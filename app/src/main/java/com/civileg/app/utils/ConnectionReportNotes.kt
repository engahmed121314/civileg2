// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
     *
     * [gapText] is the same rule for a design that did not run every check: a pass on the checks that ran is not a
     * pass, so the line says which check did not run and the capacity above it cannot be read as a whole verdict.
     * The caller composes the sentence in the page's language; empty means every check ran.
     */
    fun verdict(
        capacity: Double,
        appliedForce: Double,
        isSafe: Boolean,
        safeText: String,
        unsafeText: String,
        safeWithGapText: String = safeText,
        gapText: String = ""
    ): String {
        val verdict = if (isSafe && gapText.isNotBlank()) safeWithGapText else if (isSafe) safeText else unsafeText
        val head = String.format("%.1f", capacity) + " kN / " + String.format("%.1f", appliedForce) + " kN - " + verdict
        return if (gapText.isBlank()) head else head + " - " + gapText
    }

    /** The short label of an unchecked check, from the "label: reason" form the engines write. */
    fun labels(unchecked: List<String>): String = unchecked.joinToString(", ") { it.substringBefore(':').trim() }

    /** [verdict]'s gap sentence in the report's English, the twin of the card's string resource. */
    fun englishGap(unchecked: List<String>): String = when {
        unchecked.isEmpty() -> ""
        unchecked.size == 1 -> "1 check did not run: " + labels(unchecked)
        else -> unchecked.size.toString() + " checks did not run: " + labels(unchecked)
    }
}
