// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A 1 m design strip whose required area is met by one bar used to return one bar over the whole metre, which bills
 * at 1000 mm centres and cannot be built. The area was satisfied and the detail was not, and nothing said so.
 *
 * The clause maxima are ACI 318M-14 11.7.2.1 for a cast-in-place wall and 7.7.2.3 for a slab or footing strip: in
 * both, spacing shall not exceed the lesser of 3h and 450 mm. Selection applies them, so the count cannot fall below
 * what the spacing allows whatever the area asks for.
 */
class RetainingWallBarSpacingTest {

    private val oneBarArea = Math.PI * (28.0 / 2.0) * (28.0 / 2.0)   // 615.8 mm2, one Ø28

    @Test
    fun oneBarOverAMetreIsNotADetail() {
        val gated = RetainingWallDesign.selectBars(oneBarArea, maxSpacingMm = minOf(3.0 * 400.0, 450.0))
        assertTrue("a 450 mm maximum over 1 m needs at least three bars: $gated", gated.first >= 3)
        assertTrue("and the spacing it produces is within the clause: ${1000.0 / gated.first}",
            1000.0 / gated.first <= 450.0 + 1e-9)
    }

    @Test
    fun theSameAreaWithoutAClauseStillPicksOneBar() {
        // The gate is the clause, not a preference: with no maximum stated the old behaviour stands, so this test
        // fails if someone makes the gate unconditional. "No maximum stated" is the sentinel the selector now takes
        // for it - CEILING_NOT_READ is Double.MAX_VALUE, so ceil(1000 / it) is 1 and the count is left to the area.
        assertEquals(Pair(1, 28), RetainingWallDesign.selectBars(oneBarArea, FootingBarSpacingCeiling.CEILING_NOT_READ))
    }

    @Test
    fun aThinMemberGetsItsOwnMaximumFromThreeH() {
        // 3h governs when the member is thin: h = 100 mm gives 300 mm, which needs four bars over the metre.
        val gated = RetainingWallDesign.selectBars(oneBarArea, maxSpacingMm = minOf(3.0 * 100.0, 450.0))
        assertTrue("300 mm over 1 m needs four bars: $gated", gated.first >= 4)
    }

    @Test
    fun theAreaIsStillSatisfied() {
        val required = 2400.0
        val (n, d) = RetainingWallDesign.selectBars(required, maxSpacingMm = 450.0)
        val area = n * Math.PI * (d / 2.0) * (d / 2.0)
        assertTrue("the bars still carry the area: $n Ø$d = $area", area >= required)
        assertTrue("and the spacing is still within the clause", 1000.0 / n <= 450.0 + 1e-9)
    }
}
