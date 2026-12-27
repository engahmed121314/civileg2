// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/**
 * The two column reactions of a strap footing, written once so the card and the report print the same pair.
 *
 * One decimal on both surfaces: a reaction is checked by hand to 0.01 kN, and truncating the number a reader compares
 * against the arithmetic made the summary disagree with its own steps.
 */
object StrapFootingReactions {

    /** "R1, R2" in kN, one decimal each, from the engine's own pair. */
    fun text(res: CalculatorEngine.StrapFootingResult): String =
        "${"%.1f".format(res.reactions.first)}, ${"%.1f".format(res.reactions.second)} kN"
}
