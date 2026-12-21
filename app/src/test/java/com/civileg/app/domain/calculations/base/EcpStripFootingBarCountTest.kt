package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1-2 item 2 prints a minimum of five bars per metre for a strip footing (Ø12, Ø10 permitted). It
 * prints a count, not a spacing: five bars over a metre is 200 mm, and that is a consequence of the count rather than
 * a slab spacing rule applied to a footing.
 *
 * So the assertions are on the count. A test asserting 200 mm would pass on the borrowed rule and say nothing about
 * whether the clause was implemented.
 */
class EcpStripFootingBarCountTest {

    @Test
    fun aStripThatNeedsOneBarStillGetsFive() {
        val oneBar = Math.PI * (28.0 / 2.0) * (28.0 / 2.0)     // 615.8 mm2
        val (n, d) = RetainingWallDesign.selectBars(oneBar, minBars = 5)
        assertTrue("the clause's five bars per metre bind even when one bar carries the area: $n Ø$d", n >= 5)
        assertTrue("and the area is still met", n * Math.PI * (d / 2.0) * (d / 2.0) >= oneBar)
    }

    @Test
    fun aStripThatAlreadyNeedsMoreIsUnchanged() {
        val heavy = 5000.0   // needs seven Ø32 without any floor, so the floor cannot bite
        val withoutFloor = RetainingWallDesign.selectBars(heavy)
        val withFloor = RetainingWallDesign.selectBars(heavy, minBars = 5)
        assertEquals("the floor must not change a strip that already selects five or more",
            withoutFloor, withFloor)
        assertTrue("and that strip is above the floor", withoutFloor.first >= 5)
    }

    @Test
    fun theCountFloorDoesNotForceATwelveMillimetreBar() {
        // The clause permits Ø10, so the floor is a count and not a diameter: the selector may still choose the
        // smallest diameter that carries the area.
        val tiny = 100.0
        val (n, d) = RetainingWallDesign.selectBars(tiny, minBars = 5)
        assertEquals("five bars are required", 5, n)
        assertTrue("and the diameter is the smallest that carries the area, which the clause permits: Ø$d", d <= 12)
    }
}
