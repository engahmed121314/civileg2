package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.BeamShearZones
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup lengths the design computes are the stirrups the sheet draws and the stirrups the schedule counts.
 *
 * Worked case: 250 x 600, d 542 mm, fcu 25 MPa, fy 360 MPa, 5 m span, wu 117.25 kN/m, vu 293.125 kN, D10 two-leg,
 * adopted spacing 117.6 mm, ECP. The demand crosses the concrete-only level at 1745.1 and 3254.9 mm from the face,
 * so the span is three lengths: 1745.1 at 117.6, 1509.7 at the 200 mm minimum, 1745.1 at 117.6. Each length divided
 * by its own spacing and rounded up gives 15 + 8 + 15 = 38 stirrups, where the one-spacing rule drew 44.
 */
class BeamSheetStirrupZonesTest {

    private val zones = BeamShearZones.alongSpan(
        BeamShearZones.Input(
            code = DesignCode.ECP, fcu = 25.0, fy = 360.0, bMm = 250.0, dMm = 542.0, spanM = 5.0,
            wuKnPerM = 117.25, vuKn = 293.125, stirrupDiaMm = 10.0, legs = 2, adoptedSpacingMm = 117.6
        )
    )

    private fun lengths() = zones.zones.map { BeamSteelTakeoff.ZoneLength(it.endMm - it.startMm, it.spacingMm) }

    private fun sheet(zoneLengths: List<BeamSteelTakeoff.ZoneLength>, part: BeamSheetPart) =
        ElementDxfDrawings.beamSheet(
            title = "BEAM", widthMm = 250.0, depthMm = 600.0, spanMm = 5000.0,
            coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
            bottomDiaMm = 20.0, bottomCount = 3, topDiaMm = 16.0, topCount = 2,
            stirrupDiaMm = 10.0, supportSpacingMm = 117.6, midSpacingMm = 117.6, supportZoneMm = 0.0,
            zoneLengths = zoneLengths, fyMpa = 360.0, fcuMpa = 25.0,
            part = part, code = "ECP"
        )

    /** The three lengths the calculation gives, and the count each one is drawn with. */
    @Test
    fun theWorkedCaseIsThreeLengthsOf15_8_15() {
        assertEquals(3, zones.zones.size)
        assertEquals(listOf(15, 8, 15), BeamSteelTakeoff.zoneCounts(lengths()))
        assertEquals(38, BeamSteelTakeoff.zoneCounts(lengths()).sum())
        // The one-spacing rule the sheet drew before: 2 x ceil(1250 / 117.6) + ceil(2500 / 117.6) = 22 + 22.
        assertEquals(44, 2 * kotlin.math.ceil(1250.0 / 117.6).toInt() + kotlin.math.ceil(2500.0 / 117.6).toInt())
    }

    /** Every stirrup the elevation draws is one the schedule row counts, and none is drawn twice. */
    @Test
    fun theElevationDrawsAsManyStirrupsAsTheRowCounts() {
        val l = lengths()
        val rowCount = BeamSteelTakeoff.of(
            spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
            bottomDiaMm = 20.0, bottomCount = 3, topDiaMm = 16.0, topCount = 2,
            stirrupDiaMm = 10.0, stirrupLegs = 2, supportSpacingMm = 117.6, midSpacingMm = 117.6,
            zoneLengths = l, code = "ECP", fyMpa = 360.0, fcuMpa = 25.0
        ).line("3")!!.count
        assertEquals(38, rowCount)
        val s = DxfExporter().renderToString(sheet(l, BeamSheetPart.ELEVATION))
        // The elevation part draws nothing but stirrups on the stirrup layer; the layer table above ENTITIES is not a stirrup.
        assertEquals(rowCount, s.substringAfter("\nENTITIES\n").split("SD-Stirrups").size - 1)
    }

    /** One "@" per length on the mark 3 line, each with its own count and the length it covers. */
    @Test
    fun theMark3LineCarriesOneSpacingPerLength() {
        val s = DxfExporter().renderToString(sheet(lengths(), BeamSheetPart.ELEVATION))
        listOf(
            "@ 117.6 (15 OFF, 0-1745.1 mm)",
            "@ 200 MIN (8 OFF, 1745.1-3254.9 mm)",
            "@ 117.6 (15 OFF, 3254.9-5000 mm)"
        ).forEach { assertTrue(it, s.contains(it)) }
    }

    /** Each boundary carries its own length at the tick, so it cannot be read as the tail of a mark callout. */
    @Test
    fun eachBoundaryIsLabelledWithItsOwnLengthAtTheTick() {
        val s = DxfExporter().renderToString(sheet(lengths(), BeamSheetPart.ELEVATION))
        assertEquals(1, s.split("\n").count { it == "1745.1" })
        assertEquals(1, s.split("\n").count { it == "3254.9" })
    }

    /** The schedule row for one mark cannot print one spacing when its stirrups use two. */
    @Test
    fun theScheduleRowPrintsEverySpacingItsStirrupsUse() {
        val s = DxfExporter().renderToString(sheet(lengths(), BeamSheetPart.ALL))
        assertTrue(s.contains("117.6/200"))
    }
}
