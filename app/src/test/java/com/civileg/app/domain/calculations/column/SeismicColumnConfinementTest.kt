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

    // ── ECP 203-2025: the length from 6-8-1-3 (و), the spacing from 6-8-2-2-6 (أ) ──

    // Case A, a 400 x 400 column of 6000 mm clear height, Dia 16 bars, T8 ties, 420 grade:
    //   lo: the greatest of 6000/6 = 1000, 400 and 500 -> 1000 mm, so the clear-height term governs.
    //   so: the least of 8 x 16 = 128, 24 x 8 = 192, 400/2 = 200 and 150 -> 128 mm, the bar term.
    @Test
    fun ecp_clearHeightTermGoverns() {
        val z = SeismicColumnConfinement.ecp(
            clearHeightMm = 6000.0, largerSectionMm = 400.0, smallerSectionMm = 400.0,
            smallestLongitudinalBarMm = 16.0, tieDiameterMm = 8.0, fyMpa = 420.0
        )
        assertEquals(1000.0, z.confinedLengthMm, 1e-9)
        assertEquals(128.0, z.tieSpacingMm, 1e-9)
        assertTrue(z.holds)
    }

    // Case B, the same column at 1800 mm clear height in a 600 x 500 section:
    //   lo is the greatest of 300, 600 and 500 -> 600 mm, the section dimension.
    @Test
    fun ecp_sectionDimensionGoverns() {
        val z = SeismicColumnConfinement.ecp(
            clearHeightMm = 1800.0, largerSectionMm = 600.0, smallerSectionMm = 500.0,
            smallestLongitudinalBarMm = 16.0, tieDiameterMm = 8.0, fyMpa = 420.0
        )
        assertEquals(600.0, z.confinedLengthMm, 1e-9)
        assertEquals(128.0, z.tieSpacingMm, 1e-9)
    }

    // Case C, 2400 mm clear height in a 450 x 400 section: the greatest of 400, 450 and 500 -> 500 mm.
    @Test
    fun ecp_fiveHundredGoverns() {
        val z = SeismicColumnConfinement.ecp(
            clearHeightMm = 2400.0, largerSectionMm = 450.0, smallerSectionMm = 400.0,
            smallestLongitudinalBarMm = 16.0, tieDiameterMm = 8.0, fyMpa = 420.0
        )
        assertEquals(500.0, z.confinedLengthMm, 1e-9)
        assertEquals(128.0, z.tieSpacingMm, 1e-9)
    }

    // Case D, a 500 grade takes 6 db where a 420 grade takes 8 db. 3000 mm clear height, 400 x 400, Dia 20, T10:
    //   lo is the greatest of 500, 400 and 500 -> 500 mm.
    //   500 grade: the least of 6 x 20 = 120, 24 x 10 = 240, 200 and 150 -> 120 mm, the 6 db term.
    //   420 grade: 8 x 20 = 160, so the least is 150 mm. The grade changes the answer, which is the point.
    @Test
    fun ecp_grade500_sixBarTermGoverns() {
        val at500 = SeismicColumnConfinement.ecp(
            clearHeightMm = 3000.0, largerSectionMm = 400.0, smallerSectionMm = 400.0,
            smallestLongitudinalBarMm = 20.0, tieDiameterMm = 10.0, fyMpa = 500.0
        )
        assertEquals(500.0, at500.confinedLengthMm, 1e-9)
        assertEquals(120.0, at500.tieSpacingMm, 1e-9)

        val at420 = SeismicColumnConfinement.ecp(
            clearHeightMm = 3000.0, largerSectionMm = 400.0, smallerSectionMm = 400.0,
            smallestLongitudinalBarMm = 20.0, tieDiameterMm = 10.0, fyMpa = 420.0
        )
        assertEquals(150.0, at420.tieSpacingMm, 1e-9)
    }

    // A vertical column and an inclined one read one rule: the same inputs give the same pair, and neither path can
    // drift from the other without this failing.
    @Test
    fun ecp_verticalAndInclinedReadOneRule() {
        val z = SeismicColumnConfinement.ecp(
            clearHeightMm = 4200.0, largerSectionMm = 700.0, smallerSectionMm = 500.0,
            smallestLongitudinalBarMm = 20.0, tieDiameterMm = 10.0, fyMpa = 500.0
        )
        val d = InclinedColumnDetailing.design(
            clearHeightAlongAxisMm = 4200.0, largerSectionMm = 700.0, smallerSectionMm = 500.0,
            smallestBarMm = 20.0, tieDiameterMm = 10.0, fyMpa = 500.0, inclined = true
        )
        assertEquals(d.criticalLengthMm, z.confinedLengthMm, 1e-9)
        assertEquals(d.tieSpacingCriticalMm, z.tieSpacingMm, 1e-9)
        assertEquals(d.tieSpacingElsewhereMm, minOf(2.0 * z.tieSpacingMm, 200.0), 1e-9)
    }

    // The count the column schedule, the quantities and the DXF sheet all read. 400 x 600 over 3000 mm at 200 mm: one
    // zone over the height gives 16 ties; with the SBC zone, lo = 600 at 100 mm gives 7 + 10 + 7 = 24.
    @Test
    fun tieCount_isTheScheduleCountOverBothLayouts() {
        val plain = SeismicColumnConfinement.zones(3000.0, 200.0, SeismicColumnConfinement.Zone(0.0, 0.0))
        assertEquals(16, SeismicColumnConfinement.tieCount(plain))

        val zoned = SeismicColumnConfinement.zones(
            3000.0, 200.0, SeismicColumnConfinement.sbc(600.0, 400.0, 3000.0, 20.0)
        )
        assertEquals(24, SeismicColumnConfinement.tieCount(zoned))
    }
}
