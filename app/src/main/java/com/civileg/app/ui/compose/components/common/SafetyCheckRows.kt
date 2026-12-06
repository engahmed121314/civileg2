package com.civileg.app.ui.compose.components.common

import java.util.Locale

/**
 * The facts one safety-check row needs, built from whichever check type a page's engine returns, so the rule
 * below is decided once instead of once per screen.
 */
internal data class SafetyCheckFacts(
    val name: String,
    val isSafe: Boolean,
    val notAssessed: Boolean,
    val value: Double,
    val limit: Double,
    val unit: String,
    /** The engine's own sentence for a check it could not assess; empty on the check types that carry none. */
    val reason: String = ""
)

internal enum class SafetyCheckMark { PASS, FAIL, NOT_RUN }

internal data class SafetyCheckRowView(val name: String, val mark: SafetyCheckMark, val detail: String)

/**
 * One row per check, in the order the engine produced them. A check the engine marked not assessed is a row and
 * is never dropped: dropping it made a page read as fully checked while a check had never been made.
 *
 * A not-assessed row prints the engine's own reason and never a value/limit pair, because a number beside a
 * check that was not assessed is read as a result and there is none. Where the check type carries no reason the
 * detail is empty, and the row's name, which the engine wrote, is what says the check was not done.
 */
internal fun safetyCheckRows(checks: List<SafetyCheckFacts>): List<SafetyCheckRowView> = checks.map { check ->
    SafetyCheckRowView(
        name = check.name,
        mark = when {
            check.notAssessed -> SafetyCheckMark.NOT_RUN
            check.isSafe -> SafetyCheckMark.PASS
            else -> SafetyCheckMark.FAIL
        },
        detail = if (check.notAssessed) check.reason else checkValueAndLimit(check.value, check.limit, check.unit)
    )
}

/** "value / limit unit", isolated so a right-to-left layout cannot reorder the numbers around the slash. */
internal fun checkValueAndLimit(value: Double, limit: Double, unit: String): String =
    "\u2066${"%.2f".format(Locale.US, value)} / ${"%.2f".format(Locale.US, limit)} ${unit}\u2069"

/** The mark a check row leads with: a pass, a failure, or a check that was not run. */
internal fun SafetyCheckMark.markText(): String = when (this) {
    SafetyCheckMark.PASS -> "✓"
    SafetyCheckMark.FAIL -> "✗"
    SafetyCheckMark.NOT_RUN -> "?"
}
