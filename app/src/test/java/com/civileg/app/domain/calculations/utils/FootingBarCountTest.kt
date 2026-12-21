package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bar count deducts the cover the design states, across the dimension the bars are spaced over.
 *
 * The numbers are the case the footing page run caught: 2050 x 3150 at 111 mm spacing on a 25 mm cover, where the
 * drawing printed 19 and 28 and the engine stored 18 and 28 - one bar short on the 2050 direction because it deducted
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
        // A run of exactly two pitches carries three bars: both ends get one and the pitch is a maximum. This is the
        // case that separates floor(run/s) + 1 from ceil(run/s), and a test on a real footing cannot see it.
        assertEquals(3, FootingBarCount.of(222.0, 0.0, 111.0))
        assertEquals(2, kotlin.math.ceil(222.0 / 111.0).toInt())
        // And a run that is not a multiple gives the same answer under both conventions.
        assertEquals(18, FootingBarCount.of(1950.0, 0.0, 111.0))
    }

    @Test
    fun `a narrow pad keeps the five-bar floor`() {
        assertEquals(5, FootingBarCount.of(300.0, 25.0, 111.0))
    }
}
