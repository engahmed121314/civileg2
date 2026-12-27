// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * The tank verdict as a saved row, a report and a sheet print it.
 *
 * A real failed check outranks an incomplete assessment. The incomplete token says the assessment is incomplete and
 * never that nothing was assessed: there is no such state on a page, and a Status row that says it tells an engineer
 * the design was not assessed on a document he may hand to a client.
 *
 * The token and the report row are deliberately different lengths. The token is what a saved row carries. The report
 * row is the wording the footing sheet already uses for this state (R.string.footing_incomplete_review), which tells
 * the reader what they need - this is not a pass, look at it - without printing the engine's internal reason on a
 * document the engineer may hand over. The reason itself stays on the screen, where each check that did not run is
 * listed with it, and in the report's own check table.
 */
object TankVerdict {

    const val UNSAFE = "UNSAFE"
    const val SAFE = "SAFE"
    const val INCOMPLETE = "ASSESSMENT INCOMPLETE"

    /** The token a saved row carries, with no reason attached. */
    fun token(isSafe: Boolean, codeAcceptanceComplete: Boolean): String = when {
        !isSafe -> UNSAFE
        codeAcceptanceComplete -> SAFE
        else -> INCOMPLETE
    }

    /**
     * The Status row a report or a sheet prints: the same token, with the app's own review sentence for an incomplete
     * assessment and no engine reason.
     */
    fun report(isSafe: Boolean, codeAcceptanceComplete: Boolean): String = when {
        !isSafe -> UNSAFE
        codeAcceptanceComplete -> SAFE
        else -> "$INCOMPLETE - a check was not performed, review design"
    }
}
