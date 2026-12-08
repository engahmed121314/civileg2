package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand cases for the SBC 304-CR-18 confinement zone.
 *
 * Case 1, a 400 x 600 column with a 3000 mm clear span and Dia 20 bars:
 *   lo, 18.7.5.1: the greatest of the depth 600, one-sixth of 3000 = 500, and 450 -> 600 mm.
 *   spacing, 18.7.5.3: the least of 400/4 = 100, 6 x 20 = 120, and so.
 *   hx is not recorded, so so sits at its 100 mm floor, and the least of the three is 100 mm.
 *
 * Case 2, an 800 x 800 column with a 6000 mm clear span and Dia 16 bars:
 *   lo: the greatest of 800, 6000/6 = 1000, and 450 -> 1000 mm.
 *   spacing: the least of 800/4 = 200, 6 x 16 = 96, and 100 -> 96 mm, so the bar limit governs here.
 *
 * Case 3, the same 800 column with hx recorded as 200 mm:
 *   so = 100 + (350 - 200)/3 = 150 mm, so the least of 200, 96 and 150 is still 96 mm. hx cannot lift a spacing that
 *   the bar limit already holds down, which is the point of taking the least.
 */
class SeismicColumnConfinementTest {

    @Test
    fun zone_400x600_span3000_bar20_depthGoverns() {
        val z = SeismicColumnConfinement.sbc(
            depthMm = 600.0, minimumDimensionMm = 400.0, clearSpanMm = 3000.0, smallestLongitudinalBarMm = 20.0
        )
        assertEquals(600.0, z.confinedLengthMm, 1e-9)
        assertEquals(100.0, z.tieSpacingMm, 1e-9)
        assertTrue(z.holds)
    }

    @Test
    fun zone_800x800_span6000_bar16_sixBarLimitGoverns() {
        val z = SeismicColumnConfinement.sbc(
            depthMm = 800.0, minimumDimensionMm = 800.0, clearSpanMm = 6000.0, smallestLongitudinalBarMm = 16.0
        )
        assertEquals(1000.0, z.confinedLengthMm, 1e-9)
        assertEquals(96.0, z.tieSpacingMm, 1e-9)
    }

    @Test
    fun zone_withHx200_soRisesToItsCapAndTheBarLimitStillGoverns() {
        val z = SeismicColumnConfinement.sbc(
            depthMm = 800.0, minimumDimensionMm = 800.0, clearSpanMm = 6000.0, smallestLongitudinalBarMm = 16.0,
            hxMm = 200.0
        )
        assertEquals(96.0, z.tieSpacingMm, 1e-9)
    }

    @Test
    fun zone_withNoInputsHoldsNothing() {
        val z = SeismicColumnConfinement.sbc(0.0, 0.0, 0.0, 0.0)
        assertFalse(z.holds)
        assertEquals(0.0, z.confinedLengthMm, 1e-9)
    }

    /**
     * The tie layout the drawing, the schedule and the quantities read.
     *
     * No zone, 3000 mm at 200 mm: one zone over the height, and the schedule's own rule
     * (length / spacing + 1) gives 16 ties, where an empty list gave it one.
     *
     * SBC zone lo 600 mm at 100 mm over 3000 mm: 0-600 at 100 gives 7, 600-2400 at 200 gives 10, 2400-3000 at 100
     * gives 7, so 24 ties, which is what a reader sees drawn as two bands and a plain run between them.
     *
     * A confined length longer than half the height is capped there, so the two confined zones meet in the middle
     * instead of overlapping and counting the same tie twice.
     */
    @Test
    fun zones_noZone_oneRunOverTheHeight() {
        val z = SeismicColumnConfinement.zones(3000.0, 200.0, SeismicColumnConfinement.Zone(0.0, 0.0))
        assertEquals(1, z.size)
        assertEquals(0.0, z[0].startLocation, 1e-9)
        assertEquals(3000.0, z[0].endLocation, 1e-9)
        assertEquals(200.0, z[0].spacing, 1e-9)
        assertEquals(16, ties(z))
    }

    @Test
    fun zones_sbcZone_threeZonesAndTwentyFourTies() {
        val z = SeismicColumnConfinement.zones(3000.0, 200.0, SeismicColumnConfinement.Zone(600.0, 100.0))
        assertEquals(3, z.size)
        assertEquals(100.0, z[0].spacing, 1e-9)
        assertEquals(200.0, z[1].spacing, 1e-9)
        assertEquals(100.0, z[2].spacing, 1e-9)
        assertEquals(3000.0, z[2].endLocation, 1e-9)
        assertEquals(24, ties(z))
    }

    @Test
    fun zones_confinedLengthCappedAtHalfTheHeight() {
        val z = SeismicColumnConfinement.zones(3000.0, 200.0, SeismicColumnConfinement.Zone(2000.0, 100.0))
        assertEquals(2, z.size)
        assertEquals(1500.0, z[0].endLocation, 1e-9)
        assertEquals(1500.0, z[1].startLocation, 1e-9)
    }

    @Test
    fun zones_noHeight_noZones() {
        assertTrue(SeismicColumnConfinement.zones(0.0, 200.0, SeismicColumnConfinement.Zone(600.0, 100.0)).isEmpty())
    }

    /** The schedule's own tie count: length over spacing plus one, per zone, which is what BbsGenerator does. */
    private fun ties(zones: List<com.civileg.app.domain.entities.StirrupZone>): Int =
        zones.sumOf { z ->
            val len = z.endLocation - z.startLocation
            if (len > 0.0 && z.spacing > 0.0) (len / z.spacing).toInt() + 1 else 0
        }
}
