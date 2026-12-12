package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The beam from the report that started this: Hinged-Hinged, 250x600, span 5.00 m, cover 50,
 * 5Ø16 bottom, 2Ø12 top, Ø10 @ 200, 2 legs. Its sheet prints 38.7 / 8.7 / 23.0 and a total of 70.3.
 *
 * 25 stirrups, one per 200 mm space: the design gives this beam one zone, because the spacing it needs at the face is
 * the cap itself, so the takeoff schedules ceil(5000 / 200) and the sheet draws one stirrup at each of those stations.
 * The 27 this file used to assert came from the L/4 support zone the takeoff invented when it was handed no zone:
 * 2 x ceil(1250 / 200) + ceil(2500 / 200) = 14 + 13, which counts the boundary at each face twice. With a zone of zero
 * meaning zero, the one-spacing beam is one zone and 25 stirrups.
 */
class BeamSteelTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
        bottomDiaMm = 16.0, bottomCount = 5,
        topDiaMm = 12.0, topCount = 2,
        stirrupDiaMm = 10.0, stirrupLegs = 2,
        supportSpacingMm = 200.0, midSpacingMm = 200.0, supportZoneMm = 0.0,
        code = "SBC", fyMpa = 400.0, fcuMpa = 30.0
    )

    @Test fun everyLineFollowsItsOwnCutLengthAndDiameter() {
        assertEquals(4900.0, takeoff.line("1")!!.cutMm, 1e-9)
        assertEquals(5, takeoff.line("1")!!.count)
        assertEquals(38.7, takeoff.line("1")!!.kg, 0.05)
        assertEquals(8.7, takeoff.line("2")!!.kg, 0.05)
        assertEquals(1490.0, takeoff.line("3")!!.cutMm, 1e-9)
        assertEquals(25, takeoff.line("3")!!.count)
        assertEquals(23.0, takeoff.line("3")!!.kg, 0.05)
    }

    @Test fun totalIsTheSumOfTheLines() {
        assertEquals(70.3, takeoff.totalKg, 0.05)
        assertEquals(takeoff.lines.fold(0.0) { a, l -> a + l.kg }, takeoff.totalKg, 1e-9)
    }

    @Test fun boqSteelIsTheTakeoffTotal() {
        val result = CalculatorEngine.BeamResult(
            width = 250.0, depth = 600.0, span = 5.0,
            steelWeight = takeoff.totalKg, isSafe = true, code = DesignCode.SBC
        )
        val steel = BoqEstimator.beamRows(result, "B1").first { it.unit == "kg" }
        assertEquals(takeoff.totalKg, steel.quantity, 1e-9)
    }
}
