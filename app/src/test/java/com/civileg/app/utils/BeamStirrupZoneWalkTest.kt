package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam elevation's stirrup walk must land on a zone boundary rather than stepping past it, and the number of
 * stirrups it draws must be the number the takeoff schedules for the same beam.
 *
 * The geometry is the one the defect was reported on: a 5000 mm span, 250x600 section, 100 mm at the supports and
 * 200 mm at midspan, with the support zone at L/4 = 1250 mm and the cover line 25 mm in from each end.
 */
class BeamStirrupZoneWalkTest {

    private val span = 5000.0
    private val cover = 25.0
    private val zone = 1250.0
    private val sSup = 100.0
    private val sMid = 200.0

    private fun stations() = ElementDxfDrawings.stirrupStations(span, cover, sSup, sMid, zone)

    @Test
    fun theWalkLandsOnBothZoneBoundaries() {
        val xs = stations()
        assertTrue("no stirrup at the left boundary $zone: $xs", xs.any { kotlin.math.abs(it - zone) < 1e-6 })
        assertTrue(
            "no stirrup at the right boundary ${span - zone}: $xs",
            xs.any { kotlin.math.abs(it - (span - zone)) < 1e-6 }
        )
    }

    @Test
    fun noGapInsideAZoneIsWiderThanThatZonesSpacing() {
        val xs = stations()
        for (i in 1 until xs.size) {
            val a = xs[i - 1]
            val b = xs[i]
            val allowed = if (a < zone || a >= span - zone) sSup else sMid
            assertTrue(
                "the gap from $a to $b is ${b - a} mm inside a zone that requires $allowed mm",
                b - a <= allowed + 1e-6
            )
        }
    }

    @Test
    fun theDrawingCountsTheStirrupsTheTakeoffSchedules() {
        val drawn = stations().size
        val scheduled = BeamSteelTakeoff.of(
            spanMm = span,
            widthMm = 250.0,
            depthMm = 600.0,
            coverMm = cover,
            bottomDiaMm = 16.0,
            bottomCount = 4,
            topDiaMm = 12.0,
            topCount = 2,
            stirrupDiaMm = 8.0,
            supportSpacingMm = sSup,
            midSpacingMm = sMid,
            supportZoneMm = zone
        ).line("3")!!.count
        assertEquals("the elevation draws $drawn stirrups and the schedule counts $scheduled", scheduled, drawn)
    }
}
