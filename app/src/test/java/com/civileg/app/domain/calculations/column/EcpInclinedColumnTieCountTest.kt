// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The tie count inside an ECP inclined column's confined length, pinned where no test reached before: the inclined
 * path runs the same detailing function with ECP's own L0 in place of a supplied lo, so a change to the counting rule
 * moved this number with nothing to catch it.
 *
 * Hand figures, clear height 2400 mm along the axis, section 300 x 200 mm, Dia 16 bars, Dia 10 ties, fy 420:
 *   L0 = greatest of 2400/6 = 400, the larger side 300, and 500 = 500 mm          ECP 6-8-1-3 (و)
 *   so = least of 8 x 16 = 128, 24 x 10 = 240, half the smaller side = 100, 150 = 100 mm   ECP 6-8-2-2-3 (أ)
 *   ties = ceil(500 / 100) = 5, counted from the first tie at so/2 = 50 mm up to L0
 * The count the old rule gave here was floor(500/100) + 1 = 6, one more, because it started at the section face.
 * The two differ on this fixture and agree on the square 300 one, which is why this section is the pin.
 */
class EcpInclinedColumnTieCountTest {

    private fun detailing(seismic: Boolean) = InclinedColumnDetailing.design(
        clearHeightAlongAxisMm = 2400.0,
        largerSectionMm = 300.0,
        smallerSectionMm = 200.0,
        smallestBarMm = 16.0,
        tieDiameterMm = 10.0,
        fyMpa = 420.0,
        inclined = true,
        seismic = seismic
    )

    @Test
    fun `an inclined ECP seismic column counts its ties from so over 2 to L0`() {
        val z = detailing(true).seismicConfinement
        assertNotNull("an inclined column with a seismic case gets the confined length", z)
        assertEquals("L0 = max(400, 300, 500)", 500.0, z!!.confinementZoneLengthMm, 1e-9)
        assertEquals("so = min(128, 240, 100, 150)", 100.0, z.tieSpacingInZoneMm, 1e-9)
        assertEquals("floor((500 - 50)/100) + 1 = 5: ties at 50, 150, 250, 350, 450", 5, z.tiesInConfinementZone)
        assertEquals("the first tie sits at so/2", 50.0, detailing(true).firstTieFromFaceMm, 1e-9)
        assertEquals("beyond the zone, 2 so capped at 200", 200.0, z.spacingOutsideZoneMm, 1e-9)
    }

    @Test
    fun `an inclined column with no seismic case still gets no zone`() {
        assertNull("the confined length is the seismic chapter's", detailing(false).seismicConfinement)
    }
}
