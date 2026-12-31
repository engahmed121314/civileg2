package com.civileg.app.domain.entities

/**
 * The edition qualifier for a sheet's calculation steps, printed once above the step table.
 *
 * The engine implements ECP 203, ACI 318 and SBC 304, and no edition of any of them has been verified against the
 * printed code. That is one fact about the whole sheet. Written onto every row it is a forty-line suffix a reader
 * learns to skip, and then the row that genuinely has no basis is invisible; written once, above the table it
 * qualifies, it is a statement the reader meets exactly where they start reading the numbers.
 *
 * The text names no edition year on purpose: the point of the sentence is that the edition is unknown, and a year
 * printed beside it would be the app claiming the thing the sentence denies.
 */
object StepsBasisNotice {

    /** The code family the notice names, from the label the sheet already prints. Family only, never an edition. */
    fun familyOf(codeLabel: String): String =
        DesignCode.entries.firstOrNull { codeLabel.contains(it.name, ignoreCase = true) }?.shortLabel ?: codeLabel.trim()

    /**
     * The sentence printed above the calculation steps. [codeLabel] is the design-basis text the sheet carries; only
     * the family survives it, so a caller cannot reintroduce an edition claim through this argument.
     */
    /**
     * The same fact for a drawing sheet, which has no step table to print it above. It sits in the title block beside
     * the code reference, once per sheet: the sheet leaves the office naming a code, and this is the line that says
     * which part of that name the office has actually checked.
     */
    fun sheetLine(codeLabel: String): String =
        "NOTE: the edition of ${familyOf(codeLabel)} the engine implements has not been verified against the printed code"

    fun english(codeLabel: String): String =
        "Basis of the calculation steps: the clause references below are quoted from ${familyOf(codeLabel)}. The " +
            "edition the engine implements has not yet been verified against the printed code, so a reference names " +
            "the code and the clause, not a verified edition."
}
