package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.CalculationStepRows

/**
 * The guard an English export needs: no Arabic reaches the English PDF reporter.
 *
 * The reporter takes two kinds of calculation content and prints both verbatim, with no localisation of its own:
 * `notes`, a list of text lines, and `steps`, a list of CalculationStep. A page that hands it an Arabic list prints
 * Arabic on an English sheet; the soil and steel member pages both did.
 *
 * There is one entry point per shape, and each takes exactly what the reporter reads, so a green here is a statement
 * about the sheet rather than about a list the sheet never sees:
 *  - [assertEnglish] for the text-line path (`notes`): the strings go straight to the page.
 *  - [assertEnglishSteps] for the step path (`steps`): the reporter prints each step's title and then the rows
 *    [CalculationStepRows.rows] builds for it, so this renders each step through that same function and guards those
 *    strings. A guard that read the step's fields directly would miss a row the reporter derives, and one that took a
 *    List<String> could not see a step page at all.
 */
object EnglishExportGuard {

    /** Arabic, Arabic Supplement, Arabic Extended-A, the presentation forms, and the bidi marks the code uses. */
    fun hasArabic(text: String): Boolean = text.any { ch ->
        val c = ch.code
        (c in 0x0600..0x06FF) || (c in 0x0750..0x077F) || (c in 0x08A0..0x08FF) ||
            (c in 0xFB50..0xFDFF) || (c in 0xFE70..0xFEFF) ||
            c == 0x200E || c == 0x200F || c == 0x2066 || c == 0x2067 || c == 0x2068 || c == 0x2069
    }

    /** Fails when [rows] holds Arabic, naming the page and the offending rows. The reporter's `notes` path. */
    fun assertEnglish(page: String, rows: List<String>) {
        val arabic = rows.filter { hasArabic(it) }
        if (arabic.isNotEmpty()) {
            throw AssertionError("$page: the English report would print Arabic in ${arabic.size} of ${rows.size} rows: $arabic")
        }
    }

    /**
     * Fails when any row of any step prints Arabic. The reporter's `steps` path, rendered through the reporter's own
     * row builder so the guard sees the same strings the sheet does.
     */
    fun assertEnglishSteps(page: String, steps: List<CalculationStep>) {
        val printed = steps.flatMap { step ->
            buildList {
                add(step.title)
                add(step.subtitle)
                add(step.codeReference)
                CalculationStepRows.rows(step).forEach { add(it.text) }
            }
        }.filter { it.isNotBlank() }
        val arabic = printed.filter { hasArabic(it) }
        if (arabic.isNotEmpty()) {
            throw AssertionError(
                "$page: the English report would print Arabic in ${arabic.size} of ${printed.size} rows: $arabic"
            )
        }
    }
}
