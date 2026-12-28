package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.checkReasonText
import java.util.Locale

/**
 * The model behind the safety card of the results pages: one row per check the engine produced, in the engine's
 * order, including the checks that did not run.
 *
 * Kept apart from the composable so the mapping is testable without a Compose runtime: the pages used to filter
 * `!notAssessed` out of this list, and a check that silently leaves the card makes the page read as if everything
 * that matters was checked.
 */

/** What a listed check did: it ran and passed, it ran and failed, or it did not run. There is no fourth state. */
enum class CheckRowState { PASS, FAIL, DID_NOT_RUN }

/**
 * One row of the safety card.
 *
 * [detail] is the numbers for a check that ran (`value / limit unit`) and, for [CheckRowState.DID_NOT_RUN], the
 * reason the check did not run: what is missing (an input the designer has not entered) or which clause could not
 * be read.
 */
data class CheckCardRow(
    val name: String,
    val detail: String,
    val state: CheckRowState,
    /**
     * The clause and the term behind the row, when the row's limit comes from a clause the reader cannot see from the
     * numbers: the maximum-spacing row prints which term set the ceiling and where it is written. Null on a row whose
     * limit needs no explanation, and the card prints nothing for it.
     */
    val basis: String? = null
)

/** The one place a check becomes a pass, a failure or a check that did not run. */
fun checkRowState(isSafe: Boolean, notAssessed: Boolean): CheckRowState = when {
    notAssessed -> CheckRowState.DID_NOT_RUN
    isSafe -> CheckRowState.PASS
    else -> CheckRowState.FAIL
}

/**
 * `value / limit unit`, with the numbers isolated (U+2066 ... U+2069) so a right-to-left line does not reorder
 * them, and formatted with a fixed locale so an Arabic locale does not swap the digits.
 */
fun checkNumbers(value: Double, limit: Double, unit: String): String =
    // A check that did not run has no ratio to print. A row that reaches here with no number says n/a rather than a zero
    // that reads as a measured result.
    if (value.isNaN() || limit.isNaN()) "\u2066n/a\u2069"
    else "\u2066${String.format(Locale.US, "%.2f", value)} / ${String.format(Locale.US, "%.2f", limit)} $unit\u2069"

fun CalculatorEngine.DesignSafetyCheck.cardRow(): CheckCardRow = CheckCardRow(
    name = name,
    detail = if (notAssessed) {
        // A row that did not run says why. checkReasonText returns the empty string for an empty reason, and a blank
        // detail is worse than a NaN: a NaN at least says "not a number", a blank says "nothing here" and leaves the
        // reader unable to tell a check that was skipped from a card that failed to draw. This is the one place every
        // such row passes through, so the sentence is here rather than in twenty-one engines.
        checkReasonText(reason.orEmpty()).ifBlank {
            "not assessed: this check did not run and the engine gave no reason"
        }
    } else checkNumbers(value, limit, unit),
    state = checkRowState(isSafe, notAssessed)
)

