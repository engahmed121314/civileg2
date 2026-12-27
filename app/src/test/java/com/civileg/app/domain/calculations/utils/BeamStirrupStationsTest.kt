// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One station walk for the elevation and the takeoff.
 *
 * The takeoff used to count `2 ceil(zone / sSup) + ceil((span - 2 zone) / sMid)` from the axis while the drawing
 * walked from the cover, and the two disagreed on ordinary spans. The numbers below are what the walk gives for the
 * three geometries the row names, and they are the schedule's count because the schedule now reads the walk.
 */
class BeamStirrupStationsTest {

    private fun count(span: Double, cover: Double, zone: Double, sSup: Double, sMid: Double) =
        BeamStirrupStations.stations(span, cover, zone, sSup, sMid).size

    @Test
    fun `the reported beam walks to 37 stirrups, not the axis formula's 39`() {
        // span 5000, cover 25, zone 1250, 100 at the supports and 200 at midspan. The axis formula gives
        // 2 * ceil(1250/100) + ceil(2500/200) = 26 + 13 = 39; the walk starts at the cover and gives 37.
        assertEquals(37, count(5000.0, 25.0, 1250.0, 100.0, 200.0))
    }

    @Test
    fun `the two geometries the axis formula over-counted`() {
        // 2 * ceil(1000/75) + ceil(2000/150) = 28 + 14 = 42 by the axis formula; the walk gives 39.
        assertEquals(39, count(4000.0, 25.0, 1000.0, 75.0, 150.0))
        // 2 * ceil(1125/100) + ceil(2250/200) = 24 + 12 = 36 by the axis formula; the walk gives 33.
        assertEquals(33, count(4500.0, 30.0, 1125.0, 100.0, 200.0))
    }

    @Test
    fun `the walk starts one cover in and stops one cover short`() {
        val st = BeamStirrupStations.stations(5000.0, 25.0, 1250.0, 100.0, 200.0)
        assertEquals("first station at the cover", 25.0, st.first(), 1e-9)
        assertTrue("last station at the far cover or before it: ${st.last()}", st.last() <= 5000.0 - 25.0 + 1e-9)
        assertTrue("no station past the far cover", st.none { it > 5000.0 - 25.0 + 1e-9 })
    }

    @Test
    fun `the zone and midspan terms add up to the count the sheet prints`() {
        val st = BeamStirrupStations.stations(5000.0, 25.0, 1250.0, 100.0, 200.0)
        val inZones = BeamStirrupStations.inSupportZone(st, 5000.0, 1250.0)
        assertEquals("zones 24 plus midspan 13 is the 37 stations", 37, inZones + (st.size - inZones))
        assertEquals(24, inZones)
    }

    @Test
    fun `no spacing and no span give no stations rather than a division by zero`() {
        assertEquals(0, count(5000.0, 25.0, 1250.0, 0.0, 200.0))
        assertEquals(0, count(0.0, 25.0, 0.0, 100.0, 200.0))
    }
}
