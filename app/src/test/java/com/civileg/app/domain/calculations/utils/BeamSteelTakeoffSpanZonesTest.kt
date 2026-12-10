package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup count the schedule prints is the count the elevation draws.
 *
 * The three lengths are the ones the shear zones produce for a 5.00 m, 250 x 542 beam at fcu 25, fy 360, 2D10 with
 * the adopted spacing at 117.6 mm: 1745.13 mm, 1509.74 mm and 1744.87 mm. The elevation steps from the start of each
 * length while the step is inside it, which is 15 + 8 + 15 = 38 stirrups. A takeoff that still counted the adopted
 * spacing across the whole span would print 44, so the two counts differ and this test can fail.
 */
class BeamSteelTakeoffSpanZonesTest {

    private val zoneLengths = listOf(
        BeamSteelTakeoff.ZoneLength(1745.13, 117.6),
        BeamSteelTakeoff.ZoneLength(1509.74, 200.0),
        BeamSteelTakeoff.ZoneLength(1744.87, 117.6)
    )

    private fun takeoff(
        zones: List<BeamSteelTakeoff.ZoneLength>,
        legs: Int = 2
    ) = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 542.0,
        bottomDiaMm = 16.0, bottomCount = 4,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = legs,
        supportSpacingMm = 117.6, midSpacingMm = null, supportZoneMm = 0.0,
        zoneLengths = zones
    )

    @Test
    fun `the three lengths are counted as the elevation draws them`() {
        // ceil(1745.13 / 117.6) = 15, ceil(1509.74 / 200) = 8, ceil(1744.87 / 117.6) = 15.
        assertEquals(38, takeoff(zoneLengths).line("3")!!.count)
    }

    @Test
    fun `the same beam with no zones still counts one spacing, so the test can fail`() {
        // 2 x ceil(1250 / 117.6) + ceil(2500 / 117.6) = 22 + 22.
        assertEquals(44, takeoff(emptyList()).line("3")!!.count)
    }

    @Test
    fun `the internal legs of a four-leg stirrup follow the zoned count`() {
        // (4 - 2) x 38 legs, one line for the stirrup and one for the legs.
        assertEquals(76, takeoff(zoneLengths, legs = 4).line("4")!!.count)
    }

    @Test
    fun `the zoned schedule weighs less than the uniform one, because the middle length carries fewer stirrups`() {
        assertTrue(takeoff(zoneLengths).totalKg < takeoff(emptyList()).totalKg)
    }
}
