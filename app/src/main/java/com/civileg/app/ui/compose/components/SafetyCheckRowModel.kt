package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CheckReasonPieces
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
    val basis: String? = null,
    /**
     * The parts the [detail] reason was written from, on a row that did not run. Null means the producer has not been
     * filled in: the card then prints an Arabic sentence saying the reason is not worded yet, with the English beneath.
     */
    val reasonPieces: CheckReasonPieces? = null,
    /**
     * The sentence behind a short [name], printed under the row. Null on a row that has none.
     *
     * Not [detail], which is the reason a row that did not run prints: this one belongs to the row itself and prints
     * whether it ran or not.
     */
    val explanation: String? = null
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
    // Only a check that did not run has a reason to word; a row that ran carries its numbers and nothing else.
    reasonPieces = if (notAssessed) reasonPieces else null,
    // The entity's field is `detail`; the card's is `explanation`, because CheckCardRow already has a `detail` meaning
    // the reason a row that did not run prints. Two fields with one name is how a card starts printing the wrong one.
    explanation = detail
)
