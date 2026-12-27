// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bar count of a run, checked where the post-tensioned report now takes it from.
 *
 * The report billed `(spanMm / spacing).toInt() + 1`, which truncates the spaces before it adds the closing bar:
 * 3.0 m at 160 mm came out as 19 bars for a run that needs 20.
 */
class BarRunTest {

    @Test
    fun `a span that does not divide by its spacing gets the space that closes the run`() {
        // 3000 / 160 = 18.75 spaces -> 19 spaces -> 20 bars. The truncated expression billed 19.
        assertEquals(20, BarRun.count(3000.0, 160.0))
        // 4.00 m at 300 mm: 13.33 spaces -> 14 -> 15 bars.
        assertEquals(15, BarRun.count(4000.0, 300.0))
    }

    @Test
    fun `a span that divides exactly keeps the count it always had`() {
        // 3200 / 160 = 20 spaces -> 21 bars, which is what (3200/160).toInt() + 1 gave as well.
        assertEquals(21, BarRun.count(3200.0, 160.0))
        assertEquals(2, BarRun.count(160.0, 160.0))
    }

    @Test
    fun `a run shorter than its spacing still carries a bar at each end`() {
        assertEquals(2, BarRun.count(100.0, 160.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a spacing of zero has no count and is refused`() {
        BarRun.count(3000.0, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a length of zero has no count and is refused`() {
        BarRun.count(0.0, 160.0)
    }

    @Test
    fun `the truncated expression the report used bills one bar short`() {
        // Pinned so a revert to (length / spacing).toInt() + 1 fails here: 3000 mm at 160 mm is 19 by that
        // expression and 20 by the rule.
        val truncated = (3000.0 / 160.0).toInt() + 1
        assertEquals(19, truncated)
        assertEquals(truncated + 1, BarRun.count(3000.0, 160.0))
    }
}
