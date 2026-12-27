// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

/**
 * The load per pile the results card prints.
 *
 * The card used to print the group average, axial load divided by the number of piles, which is the smallest pile in
 * the group. The sheet checks the elastic governing pile, so the card printed a number below the one the design was
 * verified against, on the same design. The governing value is the design basis and stands in its place; the average is
 * only used when the result carries no distribution at all, which is the case for a result assembled without one.
 *
 * The card does not name the pile beside the number yet. The engine's governingPileLabel is an English string built in
 * the calculation ("pile 3 of 4 at (0.90, 0.00) m"), so printing it would put English inside an Arabic card - the same
 * defect as a label matched by its English text. Naming the pile needs a format string in both strings files, and both
 * are files the cover stack is editing; it is a follow-up, not part of this change.
 */
internal fun pileCardLoadPerPile(governingPileLoadKn: Double, axialLoadKn: Double, numberOfPiles: Int): Double =
    if (governingPileLoadKn > 0.0) governingPileLoadKn
    else if (numberOfPiles > 0) axialLoadKn / numberOfPiles
    else 0.0
