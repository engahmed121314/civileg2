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
}
