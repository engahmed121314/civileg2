// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * One placement rule for a column section, on every path.
 *
 * The screen used to lay bars out with its own aspect heuristic while the DXF sheet and the moment capacity read
 * [ColumnBarPlacement], so the same design could show bars on different faces on screen and on the sheet. The screen now
 * maps this rule and adds nothing, so what has to be pinned is the rule itself: that it places every count it is given,
 * that the bars sit on the perimeter at the documented inset, that the pairs go to the face the rule says, and that the
 * circular ring is the one the sheet draws. If a second rule ever comes back into the screen, these are the numbers it
 * will disagree with.
 */
class ColumnBarPlacementOneRuleTest {

    private val cover = 40.0
    private val tie = 10.0
    private val bar = 20.0
    private val inset = cover + tie + bar / 2.0 // 60 mm

    private fun rect(w: Double, d: Double, count: Int) =
        ColumnBarPlacement.rectangular(w, d, cover, tie, bar, count)

    @Test
    fun `every count from 4 to 20 is placed, on both parities and both section shapes`() {
        for ((w, d) in listOf(400.0 to 400.0, 300.0 to 700.0)) {
            for (count in 4..20) {
                val p = rect(w, d, count)
                assertTrue("$count bars on ${w.toInt()} x ${d.toInt()}: ${p.reason}", p.placed)
                assertEquals("$count bars on ${w.toInt()} x ${d.toInt()}", count, p.points!!.size)
                assertEquals("no duplicates for $count bars", count, p.points!!.distinct().size)
            }
        }
    }

    @Test
    fun `the bars sit on the perimeter at the documented inset`() {
        val p = rect(400.0, 700.0, 12)
        val xs = listOf(inset, 400.0 - inset)
        val ys = listOf(inset, 700.0 - inset)
        p.points!!.forEach { (x, y) ->
            assertTrue("bar at ($x, $y) is on a face", xs.any { kotlin.math.abs(it - x) < 1e-9 } || ys.any { kotlin.math.abs(it - y) < 1e-9 })
            assertTrue("bar at ($x, $y) is inside the perimeter", x >= inset - 1e-9 && x <= 400.0 - inset + 1e-9)
            assertTrue("bar at ($x, $y) is inside the perimeter", y >= inset - 1e-9 && y <= 700.0 - inset + 1e-9)
        }
        // The four corners are the first four points, which is what the screen's mapping relies on to mark them.
        assertEquals(setOf(inset to inset, 400.0 - inset to inset, inset to 700.0 - inset, 400.0 - inset to 700.0 - inset),
            p.points!!.take(4).toSet())
    }

    @Test
    fun `the remainder goes to the face the rule names, and the odd bar goes to the bottom`() {
        // 400 x 400, inset 60: x0 = y0 = 60, x1 = y1 = 340, so both pitches are 280 and the horizontal face wins the tie.
        // 6 bars: one extra pair -> a = 1 on the top face, and the bottom face gets a + 0 = 1. 8 bars: the second pair
        // goes to the vertical faces, a = 1 and b = 1.
        val six = rect(400.0, 400.0, 6)
        assertEquals(1, six.perHorizontalFace)
        assertEquals(0, six.perVerticalFace)
        // Interior bars only: the two corners are on the face too, and counting them would hide the arrangement.
        assertEquals("one interior bar on the top face", 1,
            six.points!!.count { kotlin.math.abs(it.second - 340.0) < 1e-9 && it.first > 60.0 && it.first < 340.0 })
        assertEquals("one bar on the bottom face", 1, six.points!!.count { kotlin.math.abs(it.second - 60.0) < 1e-9 && it.first > 60.0 && it.first < 340.0 })

        val eight = rect(400.0, 400.0, 8)
        assertEquals(1, eight.perHorizontalFace)
        assertEquals(1, eight.perVerticalFace)

        // An odd count puts its extra bar on the bottom face: 7 bars = 4 corners + 3, a = 1 on top, 2 on the bottom.
        val seven = rect(400.0, 400.0, 7)
        assertEquals(7, seven.points!!.size)
        assertEquals("two bars on the bottom face", 2, seven.points!!.count { kotlin.math.abs(it.second - 60.0) < 1e-9 && it.first > 60.0 && it.first < 340.0 })
    }

    @Test
    fun `a deep rectangle puts its bars on the long faces`() {
        // 300 x 700, inset 60: x0 = 60, x1 = 240 (180 across), y0 = 60, y1 = 640 (580 down). The vertical pitch is the
        // larger one, so the pairs go to the vertical (long) faces - the arrangement the reference sheet shows.
        val p = rect(300.0, 700.0, 10)
        assertEquals(0, p.perHorizontalFace)
        assertTrue("bars on the long faces", p.perVerticalFace > 0)
        assertEquals(10, p.points!!.size)
    }

    @Test
    fun `a circular ring is the one the sheet draws`() {
        // D 400, cover 40, tie 10, bar 20 -> bar centre radius = 200 - 40 - 10 - 10 = 140 mm, first bar at pi/2 (the top).
        val ring = ColumnBarPlacement.circular(400.0, cover, tie, bar, 8)
        assertTrue(ring.placed)
        val pts = ring.points!!
        assertEquals(8, pts.size)
        pts.forEach { (x, y) ->
            val dx = x - 200.0
            val dy = y - 200.0
            assertEquals("bar on the 140 mm ring", 140.0, kotlin.math.sqrt(dx * dx + dy * dy), 1e-9)
        }
        assertEquals("the first bar is at the top of the circle", 200.0 to 340.0, pts.first())
        // Eight bars on a ring are the four compass points plus the four diagonals, all at 45 degrees.
        val expected = (0 until 8).map { i ->
            val a = Math.PI / 2.0 + 2.0 * Math.PI * i / 8
            (200.0 + 140.0 * cos(a)) to (200.0 + 140.0 * sin(a))
        }
        expected.forEachIndexed { i, (ex, ey) ->
            assertEquals(ex, pts[i].first, 1e-9)
            assertEquals(ey, pts[i].second, 1e-9)
        }
    }

    @Test
    fun `a ring that does not fit says so instead of drawing`() {
        val ring = ColumnBarPlacement.circular(120.0, cover, tie, bar, 8)
        assertFalse(ring.placed)
        assertNotNull(ring.reason)
        assertTrue(ring.reason!!.contains("radius"))
    }

    @Test
    fun `too few bars says so`() {
        assertFalse(rect(400.0, 400.0, 3).placed)
        assertFalse(ColumnBarPlacement.circular(400.0, cover, tie, bar, 3).placed)
    }
}
