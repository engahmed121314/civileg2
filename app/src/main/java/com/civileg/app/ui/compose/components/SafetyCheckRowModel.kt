package com.civileg.app.ui.compose.components

import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.ShearWallSafetyCheck
import com.civileg.app.domain.calculations.deepbeam.DeepBeamCheck
import com.civileg.app.domain.calculations.pilegroup.PileGroupCheck
import com.civileg.app.domain.calculations.settlement.SettlementCheck
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.checkReasonText
import java.util.Locale

/**
 * The model behind the safety card of the results pages: one row per check the engine produced, in the engine's
 * order, including the checks that did not run.
 *
 * The type is sealed, so the rule is enforced by the compiler rather than by each page:
 *
 *  - a check that did not run has nowhere to put a number ([CheckCardRow.DidNotRun] carries a reason and nothing
 *    else), so a row can never print a value pair while its own text says it was not calculated;
 *  - a row that carries numbers is a row that ran ([CheckCardRow.Ran]);
 *  - a row that did not run must name the missing input or the clause it could not read, and if it can name neither
 *    the row is deleted rather than printed.
 *
 * The numbers are formatted here and nowhere else: a page renders [CheckCardRow] and asks the model for the text
 * (`numbersText()`), and `tools/guards/no_check_numbers_in_screens.py` fails the build if a screen formats a
 * check's value and limit itself or builds a row by hand.
 *
 * Kept apart from the composable so the mapping is testable without a Compose runtime: the pages used to filter
 * `!notAssessed` out of this list, and a check that silently leaves the card makes the page read as if everything
 * that matters was checked.
 */

/** What a listed check did: it ran and passed, it ran and failed, or it did not run. There is no fourth state. */
enum class CheckRowState { PASS, FAIL, DID_NOT_RUN }

sealed interface CheckCardRow {
    /** The engine's name for the check; [localizedCheckName] turns it into the words the page shows. */
    val name: String

    /**
     * A check that ran. [value] and [limit] are the numbers it produced, and this is the only case that has any.
     *
     * [informational] marks a comparison the design rescues: it is listed, and it never reads as a pass or a
     * failure. [percent] prints the pair as percentages, which is how a unitless ratio check reads on the pages
     * that carry one.
     */
    data class Ran(
        override val name: String,
        val value: Double,
        val limit: Double,
        val unit: String,
        val isSafe: Boolean,
        val informational: Boolean = false,
        val percent: Boolean = false,
        /** Decimals for the pair when [percent] is false. A row whose quantity is known to fewer decimals than the
         *  card's two passes its own count, so one formatter does not print precision the engine does not have. */
        val decimals: Int = 2
    ) : CheckCardRow

    /**
     * A check that ran and reports a word rather than a pair of numbers: a state the page reads off the result
     * (the declared material class of a ribbed slab, the acceptance line of a hollo-block slab). It ran, so it
     * carries no reason for not running.
     */
    data class RanVerdict(override val name: String, val verdict: String, val isSafe: Boolean) : CheckCardRow

    /**
     * A check that did not run. No numbers at all: [reason] is what the engine says is missing or which clause it
     * could not read, and it is the only thing this row can print. A reason may name a clause limit; that is a
     * citation, not this check's result.
     */
    data class DidNotRun(override val name: String, val reason: String) : CheckCardRow
}

/** The one place a check becomes a pass, a failure or a check that did not run. */
fun checkRowState(isSafe: Boolean, notAssessed: Boolean): CheckRowState = when {
    notAssessed -> CheckRowState.DID_NOT_RUN
    isSafe -> CheckRowState.PASS
    else -> CheckRowState.FAIL
}

/**
 * A row the page states from the result rather than from a number: the state word when the check ran, the engine's
 * reason when it did not. Whatever the page passes as [verdict], this can never become a pair of numbers.
 */
fun verdictRow(name: String, verdict: String, state: CheckRowState): CheckCardRow = when (state) {
    CheckRowState.DID_NOT_RUN -> CheckCardRow.DidNotRun(name, verdict)
    CheckRowState.PASS -> CheckCardRow.RanVerdict(name, verdict, isSafe = true)
    CheckRowState.FAIL -> CheckCardRow.RanVerdict(name, verdict, isSafe = false)
}

/**
 * `value / limit unit`, with the numbers isolated (U+2066 ... U+2069) so a right-to-left line does not reorder
 * them, and formatted with a fixed locale so an Arabic locale does not swap the digits. A unitless ratio prints as
 * a percentage pair.
 */
fun checkNumbers(value: Double, limit: Double, unit: String, percent: Boolean = false, decimals: Int = 2): String =
    if (percent) {
        "\u2066${String.format(Locale.US, "%.1f", value * 100.0)}% / " +
            "${String.format(Locale.US, "%.0f", limit * 100.0)}%\u2069"
    } else {
        val digits = decimals.coerceAtLeast(0)
        "\u2066${String.format(Locale.US, "%.${digits}f", value)} / " +
            "${String.format(Locale.US, "%.${digits}f", limit)} $unit\u2069"
    }

/**
 * The row's own text: the numbers for a check that ran, the page's word for a verdict row, and nothing for a check
 * that did not run (the card prints the reason instead, and a row with no numbers has no text to put beside them).
 */
fun CheckCardRow.numbersText(): String = when (this) {
    is CheckCardRow.Ran -> checkNumbers(value, limit, unit, percent, decimals)
    is CheckCardRow.RanVerdict -> verdict
    is CheckCardRow.DidNotRun -> ""
}

/**
 * The row for one check the calculation engines produce, and the only way a check becomes a row: a not-assessed
 * check is a [CheckCardRow.DidNotRun] and cannot carry the numbers the engine left behind on it.
 */
fun CalculatorEngine.DesignSafetyCheck.cardRow(): CheckCardRow =
    when (checkRowState(isSafe, notAssessed)) {
        CheckRowState.DID_NOT_RUN -> CheckCardRow.DidNotRun(name, checkReasonText(reason.orEmpty()))
        CheckRowState.PASS -> CheckCardRow.Ran(name, value, limit, unit, isSafe = true)
        CheckRowState.FAIL -> CheckCardRow.Ran(name, value, limit, unit, isSafe = false)
    }

/**
 * The same rule for the check lists the flat-slab, waffle-slab, beam and quality-engineer results carry. A check the
 * engine marked as one it could not form is a row that did not run, with the engine's reason and no numbers.
 */
fun SafetyCheckItem.cardRow(): CheckCardRow =
    if (notAssessed) {
        CheckCardRow.DidNotRun(name, checkReasonText(reason.orEmpty()))
    } else {
        CheckCardRow.Ran(
            name = name,
            value = calculated,
            limit = limit,
            unit = unit,
            isSafe = passed,
            informational = informational,
            percent = unit.isBlank()
        )
    }

/**
 * The shear wall's own check type. It carries the third state, and the engine fills the reason from the sentence it
 * already put on the wall's unassessed list - the page composes nothing.
 */
fun ShearWallSafetyCheck.cardRow(): CheckCardRow =
    if (notAssessed) {
        CheckCardRow.DidNotRun(name, checkReasonText(reason.orEmpty()))
    } else {
        CheckCardRow.Ran(
            name = name,
            value = value,
            limit = limit,
            unit = unit,
            isSafe = isSafe,
            percent = unit.isBlank()
        )
    }

/**
 * The quality engineer's shared check type. It carries the third state and the reason the engine wrote, so the row is
 * built from it exactly as the flat slab's is.
 */
fun GenericSafetyCheck.cardRow(): CheckCardRow =
    if (notAssessed) {
        CheckCardRow.DidNotRun(name, checkReasonText(reason.orEmpty()))
    } else {
        CheckCardRow.Ran(
            name = name,
            value = calculated,
            limit = limit,
            unit = unit,
            isSafe = passed,
            informational = informational,
            percent = unit.isBlank()
        )
    }

/*
 * The advanced-design pages' three check types. None of these engines has a check it cannot form: each builds its
 * list from comparisons it has already computed, so the type has no third state to carry and nothing here invents
 * one. The rows are still built here rather than on the page, so the pair is formatted once and the day one of those
 * engines grows an unassessed check, the field belongs on the type rather than in a screen.
 */

fun DeepBeamCheck.cardRow(): CheckCardRow =
    CheckCardRow.Ran(name, calculated, limit, unit, passed, percent = unit.isBlank())

fun PileGroupCheck.cardRow(): CheckCardRow =
    CheckCardRow.Ran(name, calculated, limit, unit, passed, percent = unit.isBlank())

fun SettlementCheck.cardRow(): CheckCardRow =
    CheckCardRow.Ran(name, calculated, limit, unit, passed, percent = unit.isBlank())
