// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculationValidator

/**
 * The one list a page shows and its report prints, built from the validator's report.
 *
 * Before this, ten view models computed a [CalculationValidator.ValidationReport] and only one screen read it:
 * the report's findings were computed on every design and shown nowhere, so an engineer who entered
 * superimposed dead load only was given an under-designed member with no warning on three pages.
 *
 * Two lists, not one, because the two read differently to an engineer and must not be confused: [Notes.errors]
 * is a result that contradicts itself (the page says safe while a check it ran says otherwise), and
 * [Notes.warnings] is a result that stands but deserves a second look. The card draws them differently, and
 * only the errors block says the result is inconsistent.
 *
 * Every item carries its basis. The validator is an internal consistency checker, not a code checker: "marked
 * safe but Mu > Mn" is not a clause and never will be, so an item never borrows a clause number to look
 * authoritative. The rule for the app's notes is that an item names its clause with its code, or says it is an
 * app assumption and not a code requirement - the validator's items are the second kind, and they say so on
 * every line, in the app's language. Clause codes stay where they already are, in the engine's own warnings.
 */
object ValidationNotes {

    private const val APP_CHECK_AR = "افتراض تطبيقي، ليس مطلب كود"
    private const val APP_CHECK_EN = "app assumption, not a code requirement"

    data class Notes(
        val errors: List<Warn>,
        val warnings: List<Warn>,
        /**
         * A result no check was run on, in the report's own words. Not a warning: a warning says something about a
         * result that was checked, and this says the result was not. The page draws it under its own header so a
         * reader can tell "checked and fine" from "never checked" - which is the whole point of the card.
         */
        val unvalidated: List<Warn>,
        val inconsistent: Boolean
    ) {
        val isEmpty: Boolean get() = errors.isEmpty() && warnings.isEmpty() && unvalidated.isEmpty()

        /** The English sides, for a PDF or DXF that is English-only. Same order as the page. */
        fun english(): List<String> = errors.map { it.en } + unvalidated.map { it.en } + warnings.map { it.en }
    }

    /** An item with its basis appended: the check is the app's, not the code's. */
    private fun appCheck(item: Warn) = Warn(
        item.display + " — " + APP_CHECK_AR,
        item.en + " — " + APP_CHECK_EN
    )

    /**
     * A finding names its clause or says it is an app assumption, never both and never neither: an item that
     * carries a [Warn.basis] already names its clause in its own text and is left alone.
     */
    private fun labelled(item: Warn) = if (item.basis != null) item else appCheck(item)

    fun of(report: CalculationValidator.ValidationReport?): Notes {
        if (report == null) return Notes(emptyList(), emptyList(), emptyList(), false)
        // A report that never ran is unvalidated, not inconsistent: "no check exists for this result" is not the
        // result contradicting itself, and the page must not draw it as one. Its own lines are the state of the
        // result rather than findings about it, so they are carried apart and are not labelled as app checks.
        val items = report.warnings.map { labelled(it) }
        return Notes(
            errors = report.errors.map { labelled(it) },
            warnings = if (report.validated) items else emptyList(),
            unvalidated = if (report.validated) emptyList() else report.warnings,
            inconsistent = report.validated && !report.isConsistent
        )
    }
}
