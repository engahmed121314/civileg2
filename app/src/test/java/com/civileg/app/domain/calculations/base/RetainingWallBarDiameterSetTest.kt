// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The selector may only answer a bar the app supplies.
 *
 * Run 51228279593 printed "RW1 02 %%c13" on the retaining wall's bar schedule: 13 mm, which is not a metric bar size
 * and is in no other engine's list. The selector carried it in its own diameter array, so a required area that fell
 * between one 12 mm bar and one 13 mm bar came back as a bar nobody can order.
 *
 * The set below is the app's: the sizes the schedule checker accepts, which are the sizes every other engine offers.
 */
class RetainingWallBarDiameterSetTest {

    private val offered = setOf(6, 8, 10, 12, 14, 16, 18, 20, 22, 25, 28, 32, 36, 40)

    @Test
    fun everyBarTheSelectorCanAnswerIsABarTheAppSupplies() {
        val seen = LinkedHashSet<Int>()
        for (area in 1..6000) {
            for (spacing in listOf(200.0, 250.0, 450.0, 1000.0)) {
                val (_, dia) = RetainingWallDesign.selectBars(area.toDouble(), spacing)
                seen += dia
                assertTrue("area $area at $spacing mm came back as $dia mm, which the app does not supply", dia in offered)
            }
        }
        assertTrue("the sweep has to have exercised the selector: $seen", seen.size >= 6)
    }

    @Test
    fun theSweepCoversTheBandWhereThirteenWasChosen() {
        // One 12 mm bar carries 113.1 mm2 and one 13 mm bar 132.7: the band that produced the 13 is 113 < As <= 133.
        val (_, dia) = RetainingWallDesign.selectBars(120.0, 1000.0)
        assertTrue("120 mm2 at 1 m centres is one bar of the smallest size that covers it: $dia", dia in offered)
        assertTrue("and it is not a 13", dia != 13)
    }
}
