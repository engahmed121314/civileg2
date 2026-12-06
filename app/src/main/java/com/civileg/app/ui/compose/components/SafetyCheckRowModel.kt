package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.utils.CalculatorEngine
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
    val state: CheckRowState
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

/**
 * The reason a check did not run, from the engine's own description.
 *
 * The engines still open some of these descriptions with the old verdict wording ("NOT ASSESSED: ...",
 * "NOT ASSESSED as a tank: ..."). The card states the state itself, in the row's mark and in the "did not run"
 * label, so the verdict phrase is dropped here and what remains is the reason. Rewording an engine string to drop
 * the phrase makes this a no-op for that string.
 */
fun checkReasonText(description: String): String {
    val text = description.trim()
    if (!text.startsWith("NOT ASSESSED")) return text
    var rest = text.removePrefix("NOT ASSESSED").trimStart()
    rest = rest.removePrefix("as a tank").trimStart()
    rest = rest.removePrefix(":").trimStart()
    return rest.ifBlank { text }
}

fun CalculatorEngine.DesignSafetyCheck.cardRow(): CheckCardRow = CheckCardRow(
    name = name,
    detail = if (notAssessed) checkReasonText(reason.orEmpty()) else checkNumbers(value, limit, unit),
    state = checkRowState(isSafe, notAssessed)
)
