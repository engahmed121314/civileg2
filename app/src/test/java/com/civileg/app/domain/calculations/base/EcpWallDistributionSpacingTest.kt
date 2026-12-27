// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-5-2-1-2-2, «التسليح الأفقي» for a wall: the spacing between horizontal bars shall not exceed fifteen
 * times the diameter of the vertical bar or 200 mm, whichever is smaller. The 200 mm is what binds above Ø13; fifteen
 * diameters binds below it.
 */
class EcpWallDistributionSpacingTest {

    private fun ceiling(verticalDia: Int) = minOf(15.0 * verticalDia, FootingBarSpacingCeiling.ECP_WALL_DISTRIBUTION_FLAT_MM)

    @Test
    fun fifteenDiametersBindsBelowThirteenMillimetres() {
        assertTrue("Ø10 gives 150 mm", ceiling(10) == 150.0)
        assertTrue("Ø12 gives 180 mm", ceiling(12) == 180.0)
    }

    @Test
    fun theFlatTwoHundredBindsFromThirteenUpwards() {
        for (d in listOf(16, 20, 25, 32)) {
            assertTrue("Ø$d gives ${ceiling(d)} mm, which must be the flat 200", ceiling(d) == 200.0)
        }
    }

    @Test
    fun fiveHundredMillimetresIsOutsideTheClause() {
        assertTrue("a 500 mm spacing is outside the 200 mm ceiling", 500.0 > ceiling(25))
    }
}
