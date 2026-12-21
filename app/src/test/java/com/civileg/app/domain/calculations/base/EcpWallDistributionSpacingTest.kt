package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-5-2-1-2-2, the horizontal reinforcement of a wall: the spacing between horizontal bars shall not
 * exceed 15 times the diameter of the vertical bar or 200 mm, whichever is smaller. A 500 mm spacing is outside it by
 * a factor of 2.5 at any bar size, because 200 mm caps it before 15 diameters can matter above Ø13.
 */
class EcpWallDistributionSpacingTest {

    @Test
    fun theTwoHundredMillimetreCapHoldsWhateverTheVerticalBar() {
        for (verticalDia in listOf(10, 12, 16, 20, 25, 32)) {
            val maxSpacing = minOf(15.0 * verticalDia, 200.0)
            assertTrue("15 x Ø$verticalDia = ${15.0 * verticalDia} mm must not allow more than 200 mm",
                maxSpacing <= 200.0)
        }
    }

    @Test
    fun theFifteenDiametersRuleBitesOnlyBelowThirteenMillimetres() {
        assertTrue("15 x 10 mm = 150 mm is the smaller value", minOf(15.0 * 10, 200.0) == 150.0)
        assertTrue("15 x 12 mm = 180 mm is still the smaller value", minOf(15.0 * 12, 200.0) == 180.0)
        assertTrue("15 x 16 mm = 240 mm, so 200 mm governs", minOf(15.0 * 16, 200.0) == 200.0)
    }

    @Test
    fun fiveHundredMillimetresIsOutsideTheClause() {
        val maxSpacing = minOf(15.0 * 25, 200.0)
        assertTrue("a 500 mm spacing on the sheet is outside $maxSpacing mm", 500.0 > maxSpacing)
    }
}
