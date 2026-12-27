// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bar count deducts the cover the design states, across the dimension the bars are spaced over.
 *
 * The numbers are the case the footing page run caught: 2050 x 3150 at 111 mm spacing on a 25 mm cover, where the
 * drawing shows 19 and 28 and the engine stored 18 and 28 - one bar short on the 2050 direction because it deducted
 * a flat 100 mm instead of twice the stated cover.
 *
 * The second case moves the cover, because a test at one cover cannot tell a constant from a parameter.
 */
class FootingBarCountTest {

    @Test
    fun `the page case gives 19 and 28 on a 25 mm cover`() {
        assertEquals(19, FootingBarCount.of(perpendicularDimensionMm = 2050.0, coverMm = 25.0, spacingMm = 111.0))
        assertEquals(28, FootingBarCount.of(perpendicularDimensionMm = 3150.0, coverMm = 25.0, spacingMm = 111.0))
    }

    @Test
    fun `the count moves with the cover`() {
        assertEquals(19, FootingBarCount.of(2050.0, 25.0, 111.0))
        // The old constant was the 50 mm cover's answer applied to every cover, which is why it was wrong at 25.
        assertEquals(18, FootingBarCount.of(2050.0, 50.0, 111.0))
    }

    @Test
    fun `an exact multiple of the spacing carries one more bar than ceil would give`() {
        // A run of exactly twenty pitches carries twenty-one bars: both ends get one and the pitch is a maximum, where
        // ceil would give twenty. This is the case that separates floor(run/s) + 1 from ceil(run/s), and a test on a
        // real footing cannot see it. The run is 2220 and not 222 because at 222 the five-bar floor lifts the count of
        // three to five, and the test would then be asserting the floor rather than the convention.
        assertEquals(21, FootingBarCount.of(2220.0, 0.0, 111.0))
        // A run that is not a multiple gives the same answer under both conventions.
        assertEquals(18, FootingBarCount.of(1950.0, 0.0, 111.0))
    }

    @Test
    fun `the five-bar floor lifts a short run to five`() {
        // 222 at 111 is exactly two pitches, so the convention gives three bars and the floor lifts it to five. Five is
        // the engine's own minimum - the same floor the sheet's runCount applies - and it is a literal here because
        // nothing in 222 and 111 derives it.
        assertEquals(5, FootingBarCount.of(222.0, 0.0, 111.0))
    }

    @Test
    fun `a narrow pad keeps the five-bar floor`() {
        assertEquals(5, FootingBarCount.of(300.0, 25.0, 111.0))
    }
}
