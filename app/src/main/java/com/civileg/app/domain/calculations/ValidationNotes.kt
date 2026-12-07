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

    data class Notes(val errors: List<Warn>, val warnings: List<Warn>) {
        val isEmpty: Boolean get() = errors.isEmpty() && warnings.isEmpty()

        /** The English sides, for a PDF or DXF that is English-only. Same order as the page. */
        fun english(): List<String> = errors.map { it.en } + warnings.map { it.en }
    }

    /** An item with its basis appended: the check is the app's, not the code's. */
    private fun appCheck(item: Warn) = Warn(
        item.display + " — " + APP_CHECK_AR,
        item.en + " — " + APP_CHECK_EN
    )

    fun of(report: CalculationValidator.ValidationReport?): Notes {
        if (report == null) return Notes(emptyList(), emptyList())
        return Notes(report.errors.map { appCheck(it) }, report.warnings.map { appCheck(it) })
    }
}
