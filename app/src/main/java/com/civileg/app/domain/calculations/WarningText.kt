// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

/**
 * Warnings that keep their English side for the exports.
 *
 * The sheets and the PDF report are English-only, but the app's text is composed bilingually through
 * [fsT], which collapses the pair where the pair exists: it returns the Arabic string on an Arabic
 * device, and by the time a warning is a String the English original is gone. An export therefore cannot
 * force English at the boundary - there is nothing left to force. A warning that has an Arabic original
 * has to keep its English twin from the moment it is composed, which is what this file does.
 *
 * One list of pairs, not two lists: the result's `warnings` and `warningsEn` are projections of the same
 * list, so the two are index-parallel by construction and cannot fall out of step. A two-list version
 * would make a missed site a silent mismatch - the English for one warning and not for another - which
 * looks complete and falls back to nothing.
 *
 * Additive by design: a result type gains `warningsEn` with an empty default, so nothing that builds a
 * result changes, and a screen that has not been migrated keeps reading `warnings`.
 *
 * [Warn] is public because [com.civileg.app.domain.calculations.utils.CalculationValidator.ValidationReport]
 * carries a list of them: the validator's findings are shown on the page and printed in the report, so they
 * need the same pair the engine's warnings have. The builders below stay internal - a screen reads the two
 * fields, it does not compose a pair.
 */
data class Warn(
    val display: String,
    val en: String,
    /**
     * The clause this finding rests on, when it rests on one - "SBC 304-CR-2018 10.6.1.1" and nothing else.
     *
     * Null means the finding is the app's own check, and it then says so in its own text. A finding either names
     * its clause or says it is an app assumption; it never wears a citation it cannot point at.
     */
    val basis: String? = null
)

/**
 * A warning with an Arabic original: [ar] is the display text on every locale, [en] is the export twin.
 *
 * The display side is the Arabic original itself, not [fsT] of the pair. The app's text is Arabic, and a
 * warning whose language followed the device would change what the screen shows and what a test reads out
 * of the result for the same inputs. The English side exists only so an export can print it.
 */
internal fun warn(list: MutableList<Warn>, ar: String, en: String, basis: String? = null) {
    list += Warn(ar, en, basis)
}

/** A formatted warning: the same arguments fill the Arabic (screen) and English (export) templates. */
internal fun warnFmt(list: MutableList<Warn>, ar: String, en: String, vararg args: Any?) {
    list += Warn(String.format(fsT(ar, en), *args), String.format(en, *args))
}

/** A warning that is English already: the same string in both projections. */
internal fun warnEn(list: MutableList<Warn>, en: String) {
    list += Warn(en, en)
}

/**
 * The warnings an export prints.
 *
 * - both empty: the page has no warnings (not an unmigrated page), print nothing;
 * - null: the row was saved before the field existed and Gson leaves a missing field null on restore, so
 *   nothing was migrated; print what the page printed before, the same as a size mismatch;
 * - sizes match: the page is migrated, print the English list;
 * - otherwise: the page is not migrated, print what it printed before. A missing warning is worse than an
 *   Arabic one, because the Arabic one is visible and the missing one is not.
 *
 * No not-migrated marker: a marker is noise to the person holding the sheet and would print on every page
 * that has nothing to migrate.
 */
internal fun exportWarnings(warnings: List<String>, warningsEn: List<String>?): List<String> {
    if (warnings.isEmpty() && warningsEn.isNullOrEmpty()) return emptyList()
    return warnings.mapIndexed { i, original ->
        val twin = warningsEn?.getOrNull(i)
        when {
            twin != null -> sheetAscii(twin)
            // A line that is already English needs no twin: most engines write their warnings in English, and
            // replacing those would lose the warning rather than translate it.
            !carriesArabic(original) -> sheetAscii(original)
            // Localized text on an English-only sheet is prose a fabricator cannot read, and the export guard
            // refuses it. The line is not dropped: it says a warning exists, that it is not a pass, and where to read it.
            else -> NO_ENGLISH_WARNING
        }
    }
}

/** True when the text carries Arabic script, the one family the app writes its warnings in. */
internal fun carriesArabic(text: String): Boolean = ARABIC_SCRIPT.containsMatchIn(text)

private val ARABIC_SCRIPT = Regex("[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]")

/**
 * Stands in for a warning that exists only in the app's own language. It never reads as a pass and never pretends to
 * carry the finding: it says a warning was raised, that the sheet cannot state it, and where the reader can.
 */
internal const val NO_ENGLISH_WARNING =
    "WARNING (text unavailable in English): this design raised a warning that this sheet cannot state - it is NOT a pass; read it in the app before using this sheet"

internal fun sheetAscii(text: String): String =
    text.replace("≥", ">=").replace("≤", "<=").replace("–", "-").replace("—", "-").replace("×", "x")
