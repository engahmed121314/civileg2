// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The inner-tie rule, ACI 318M-14 25.7.2.3(b): no unsupported bar farther than 150 mm clear along the tie from a
 * laterally supported one. The bar count is not the test - a 6-bar 600 mm wide column needs an inner tie and a 10-bar
 * 300 mm column does not.
 */
class ColumnTieLayoutTest {

    private val cover = 40.0
    private val tie = 10.0
    private val bar = 20.0

    private fun ties(w: Double, d: Double, count: Int) =
        ColumnTieLayout.of(ColumnBarPlacement.rectangular(w, d, cover, tie, bar, count).points!!, bar)

    @Test
    fun `a small section with four bars needs no inner tie`() {
        val r = ties(400.0, 400.0, 4)
        assertEquals(0, r.innerTies)
        assertFalse(r.needsInnerTie)
    }

    @Test
    fun `bars within 150 mm clear of a supported bar need none`() {
        // 400 x 400, inset 60: 280 mm across. 8 bars puts one interior bar per face, at the midpoint, so each interior
        // bar is 140 mm centre to centre from a corner = 120 mm clear, inside the 150 mm limit.
        val r = ties(400.0, 400.0, 8)
        assertEquals("120 mm clear is inside the limit", 0, r.innerTies)
    }

    @Test
    fun `a wide face with bars past the limit needs an inner tie`() {
        // 900 x 300, inset 60: 780 mm across the top face. 10 bars puts interior bars on the long faces at 195 mm
        // centres, which is 175 mm clear - past 150 mm - so those bars need a tie corner.
        val r = ties(900.0, 300.0, 10)
        assertTrue("a 780 mm face with 2 interior bars needs an inner tie", r.needsInnerTie)
        assertTrue(r.unsupported.all { it.face == "top" || it.face == "bottom" })
        assertTrue("the clause travels with the count", r.clause.contains("25.7.2.3"))
    }

    @Test
    fun `the count of bars is not the trigger - the clear distance is`() {
        // A 10-bar 300 mm square packs its interior bars well inside the limit; a 6-bar 1200 mm rectangle does not.
        val dense = ties(300.0, 300.0, 10)
        val wide = ties(1200.0, 300.0, 6)
        assertEquals("10 bars on a 180 mm face need nothing", 0, dense.innerTies)
        assertTrue("6 bars across 1080 mm do need an inner tie", wide.needsInnerTie)
    }
}
