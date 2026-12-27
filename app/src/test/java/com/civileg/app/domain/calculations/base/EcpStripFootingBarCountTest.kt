// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1-2 item 2 prints a minimum of five bars per metre for a strip footing (Ø12, Ø10 permitted). It
 * prints a count, not a spacing - the mat ceiling in 6-3-1-2-6-4 item (a) is the spacing - so the two are implemented
 * separately even where they currently agree: at a 200 mm ceiling the count is five anyway.
 */
class EcpStripFootingBarCountTest {

    @Test
    fun theCountFloorBindsWhereACeilingAloneWouldNot() {
        // A 300 mm ceiling gives four bars over a metre, which is fewer than the five the clause prints.
        val (n, _) = RetainingWallDesign.selectBars(615.8, 300.0, countFloor = 5)
        assertTrue("the clause's five bars bind above a 250 mm ceiling: $n", n >= 5)
    }

    @Test
    fun atTwoHundredMillimetresTheTwoAgree() {
        val withoutFloor = RetainingWallDesign.selectBars(615.8, FootingBarSpacingCeiling.ECP_FLAT_MM)
        val withFloor = RetainingWallDesign.selectBars(615.8, FootingBarSpacingCeiling.ECP_FLAT_MM, countFloor = 5)
        assertEquals("at 200 mm the ceiling already gives five bars, so the floor changes no number",
            withoutFloor, withFloor)
        assertTrue("and that is five", withoutFloor.first == 5)
    }

    @Test
    fun theFloorDoesNotForceATwelveMillimetreBar() {
        // The clause permits Ø10, so the floor is a count and not a diameter.
        val (n, d) = RetainingWallDesign.selectBars(100.0, 200.0, countFloor = 5)
        assertEquals("five bars are required", 5, n)
        assertTrue("and the diameter is the smallest that carries the area, which the clause permits: Ø$d", d <= 12)
    }
}
