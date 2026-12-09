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
     * The engine's statement of which requirement set the row's limit, on a check that ran. Carried apart from
     * [detail] so the card can put it through the note rules and show it in the page's language; the numbers stay in
     * [detail].
     */
    val note: String = ""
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
    "\u2066${String.format(Locale.US, "%.2f", value)} / ${String.format(Locale.US, "%.2f", limit)} $unit\u2069"

fun CalculatorEngine.DesignSafetyCheck.cardRow(): CheckCardRow = CheckCardRow(
    name = name,
    detail = if (notAssessed) checkReasonText(reason.orEmpty()) else checkNumbers(value, limit, unit),
    state = checkRowState(isSafe, notAssessed),
    // A check with more than one requirement says beside its numbers which one set the limit, so a margin is read
    // against the limit that produced it rather than the smaller of two.
    note = if (notAssessed) "" else note.orEmpty()
)
