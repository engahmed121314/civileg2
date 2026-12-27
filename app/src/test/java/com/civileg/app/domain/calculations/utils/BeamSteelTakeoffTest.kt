// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The beam from the report that started this: Hinged-Hinged, 250x600, span 5.00 m, cover 50,
 * 5Ø16 bottom, 2Ø12 top, Ø10 @ 200, 2 legs. Its sheet prints 38.7 / 8.7 / 24.8 and a total of 72.2.
 */
class BeamSteelTakeoffTest {
    private val takeoff = BeamSteelTakeoff.of(
        // 50 mm is the SBC design cover and this fixture is an SBC beam: the takeoff is weighed at the design's cover.
        spanMm = 5000.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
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
        // 25 from the station walk (the axis formula gave 27).
        assertEquals(25, takeoff.line("3")!!.count)
        // 25 stations, so 25 x 1.490 m at 0.6165 kg/m = 22.964625 kg. The old 24.8 was 27 stations.
        assertEquals(22.964625, takeoff.line("3")!!.kg, 1e-6)
    }

    @Test fun totalIsTheSumOfTheLines() {
        // The total follows the count, and the two bars are weighed from the cut function rather than from the
        // difference of two runs. One closed Ø10 stirrup on 250 x 600 with 50 cover: Detailing.stirrupCut takes
        // w = 150, h = 500, bend diameter 4db = 40, so rc = 25, perimeter 2(150-10) + 2(500-10) = 1260, corner
        // deduction 4(2rc - pi rc/2) = 42.9204, and two 135 degree hooks of pi rc x 135/180 + max(6db, 75) = 267.8097,
        // giving 1484.8894 ceiled to a 1490 mm cut. At kg = d^2/162.2 x cut: 100/162.2 x 1.49 = 0.9186190 kg a set.
        // The real total was 72.168791 (the old assertion pinned it loosely at 72.2 +/- 0.05), and
        // 72.168791 - 2 x 0.9186190 = 70.331553 - the same two bars the axis formula double-counted.
        assertEquals(70.331553, takeoff.totalKg, 0.05)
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
