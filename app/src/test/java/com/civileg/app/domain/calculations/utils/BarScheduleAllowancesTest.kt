package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The two allowances a bar schedule cuts with, held to their arguments.
 *
 * The point of the object is that nothing in it has a cover of its own: the schedule passes the cover the design ran
 * on, and a missing cover reads zero so the caller can withhold the row instead of cutting at a number it made up.
 */
class BarScheduleAllowancesTest {

    @Test
    fun `a straight bar is the span less two covers`() {
        assertEquals(1900.0, BarScheduleAllowances.straightBarMm(2000.0, 50.0), 1e-9)
        assertEquals(1850.0, BarScheduleAllowances.straightBarMm(2000.0, 75.0), 1e-9)
    }

    @Test
    fun `no cover means no length, not a default cover`() {
        assertEquals(0.0, BarScheduleAllowances.straightBarMm(2000.0, 0.0), 1e-9)
        assertEquals(0.0, BarScheduleAllowances.straightBarMm(2000.0, -5.0), 1e-9)
    }

    @Test
    fun `a cover that leaves no bar reads zero`() {
        assertEquals(0.0, BarScheduleAllowances.straightBarMm(100.0, 50.0), 1e-9)
    }

    @Test
    fun `a closed tie is the perimeter between the cover lines plus two hook tails`() {
        // 2 x ((400 - 2x50) + (400 - 2x50)) + 2 x 12 x 10 = 1200 + 240
        assertEquals(1440.0, BarScheduleAllowances.closedTieMm(400.0, 400.0, 50.0, 10.0, 12.0), 1e-9)
    }

    @Test
    fun `the tie follows the cover it is given, and the two covers differ by eight covers`() {
        val at50 = BarScheduleAllowances.closedTieMm(400.0, 400.0, 50.0, 10.0, 12.0)
        val at40 = BarScheduleAllowances.closedTieMm(400.0, 400.0, 40.0, 10.0, 12.0)
        // Each side loses 2 x the cover difference, and the perimeter has four sides.
        assertEquals(80.0, at40 - at50, 1e-9)
    }

    @Test
    fun `a tie with no cover, no diameter or no hook factor reads zero`() {
        assertEquals(0.0, BarScheduleAllowances.closedTieMm(400.0, 400.0, 0.0, 10.0, 12.0), 1e-9)
        assertEquals(0.0, BarScheduleAllowances.closedTieMm(400.0, 400.0, 50.0, 0.0, 12.0), 1e-9)
        assertEquals(0.0, BarScheduleAllowances.closedTieMm(400.0, 400.0, 50.0, 10.0, 0.0), 1e-9)
    }
}
