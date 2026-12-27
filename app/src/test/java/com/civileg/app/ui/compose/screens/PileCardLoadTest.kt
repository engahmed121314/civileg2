// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The pile results card prints the load the design was checked against, not the group average.
 *
 * The card used to print axial load divided by the number of piles. On a 2000 kN group of four with a 50 kN.m moment
 * that is 500.0 kN, while the sheet checks the governing pile at 500 + 50 x 0.90 / 3.24 = 513.889 kN - so the card
 * showed the engineer a number 2.8 per cent below the one the design was verified against.
 */
class PileCardLoadTest {

    @Test
    fun `the governing pile stands in place of the average`() {
        assertEquals(513.889, pileCardLoadPerPile(513.889, 2000.0, 4), 1e-3)
    }

    @Test
    fun `a result without a distribution still prints the average`() {
        assertEquals(500.0, pileCardLoadPerPile(0.0, 2000.0, 4), 1e-9)
        assertEquals(0.0, pileCardLoadPerPile(0.0, 2000.0, 0), 0.0)
    }
}
