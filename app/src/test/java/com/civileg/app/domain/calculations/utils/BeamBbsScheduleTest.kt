package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar
import com.civileg.app.domain.calculations.utils.CalculatorEngine.StirrupReinforcement
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam schedule against a hand takeoff.
 *
 * The case is the beam the beam sheet itself documents (BeamSteelTakeoff): 5.00 m span, 250 x 600, 5Ø16 bottom,
 * 2Ø12 top, Ø10@200, the sheet's 50 mm cover, ECP at fcu 25 / fy 360. Every number below is worked out by hand from the
 * drawing rules, not read back from the code:
 *
 *   cut of a longitudinal bar = 5000 - 2 x 50 = 4900 mm
 *   support zone = 5000 / 4 = 1250 mm; stirrups in the two zones = 2 x ceil(1250/200) = 14
 *   stirrups at midspan = ceil((5000 - 2500)/200) = 13, so 27 stirrups
 *   stirrup cut, dia 10: bend diameter 4 x 10 = 40, rc = 40/2 + 10/2 = 25
 *     perimeter 2 x (150 - 10) + 2 x (500 - 10) = 1260
 *     less four 90 degree corners 4 x (2rc - (pi/2) rc) = 42.92
 *     plus two 135 degree hooks with a max(6 db, 75) = 75 mm tail: 2 x (0.75 pi rc + 75) = 267.81
 *     = 1484.89, rounded up to the next 10 mm = 1490 mm
 *   weights at 0.006165 d^2 kg/m: 5 x 4.900 x 1.578240 = 38.666880
 *                                  2 x 4.900 x 0.887760 =  8.700048
 *                                 27 x 1.490 x 0.616500 = 24.801795
 *                                 total = 72.168723 kg
 */
class BeamBbsScheduleTest {

    private fun beam(
        spanM: Double = 5.0,
        width: Double = 250.0,
        depth: Double = 600.0,
        bottomBars: Int = 5,
        bottomDia: Int = 16,
        topBars: Int = 2,
        topDia: Int = 12,
        stirrupDia: Int = 10,
        stirrupSpacing: Double = 200.0
    ) = BeamResult(
        width = width,
        depth = depth,
        span = spanM,
        code = DesignCode.ECP,
        reinforcementBottom = ReinforcementBar(numBars = bottomBars, diameter = bottomDia),
        reinforcementTop = ReinforcementBar(numBars = topBars, diameter = topDia),
        stirrups = StirrupReinforcement(diameter = stirrupDia, spacing = stirrupSpacing, numLegs = 2)
    )

    @Test
    fun `beam schedule matches the hand takeoff for the documented beam`() {
        val rows = BbsGenerator.generateBeamBbs("B1", beam(), fcuMpa = 25.0, fyMpa = 360.0)

        assertEquals(3, rows.size)
        val bottom = rows.single { it.barMark == "1" }
        assertEquals(5, bottom.count)
        assertEquals(16, bottom.diameter)
        assertEquals(4900.0, bottom.lengthA, 1e-9)
        assertEquals(38.666880, bottom.totalWeightKg, 1e-6)

        val top = rows.single { it.barMark == "2" }
        assertEquals(2, top.count)
        assertEquals(12, top.diameter)
        assertEquals(4900.0, top.lengthA, 1e-9)
        assertEquals(8.700048, top.totalWeightKg, 1e-6)

        val stirrup = rows.single { it.barMark == "3" }
        assertEquals(27, stirrup.count)
        assertEquals(51, stirrup.shapeCode)
        assertEquals(1490.0, stirrup.totalLengthPerBar, 1e-9)
        assertEquals(24.801795, stirrup.totalWeightKg, 1e-6)

        assertEquals(72.168723, rows.sumOf { it.totalWeightKg }, 1e-6)
    }

    @Test
    fun `the rows add up to the takeoff total, which is the number the result card prints`() {
        val result = beam()
        val takeoff = BbsGenerator.beamTakeoff(result, fcuMpa = 25.0, fyMpa = 360.0)
        val rows = BbsGenerator.generateBeamBbs("B1", result, fcuMpa = 25.0, fyMpa = 360.0)

        // One arithmetic: the rows are the takeoff lines, so their sum is the takeoff total by construction. The engine
        // stores that same total as BeamResult.steelWeight, so the card and the schedule cannot show two numbers.
        assertEquals(takeoff.totalKg, rows.sumOf { it.totalWeightKg }, 1e-9)
        assertEquals(72.168723, takeoff.totalKg, 1e-6)
    }

    @Test
    fun `a beam with no stirrup spacing refuses instead of scheduling default stirrups`() {
        val noSpacing = beam(stirrupSpacing = 0.0)
        try {
            BbsGenerator.generateBeamBbs("B1", noSpacing, fcuMpa = 25.0, fyMpa = 360.0)
            throw AssertionError("expected the takeoff to refuse a missing stirrup spacing")
        } catch (e: BeamSteelTakeoff.TakeoffInputException) {
            assertEquals(BeamSteelTakeoff.Reason.STIRRUP_SPACING, e.reason)
        }
    }

    @Test
    fun `the allowances sentence names the lap clause and the stock length`() {
        val text = BbsGenerator.BEAM_BBS_ALLOWANCES
        assertTrue(text.contains("ECP 203-2025 4-2-5-4-1 item (c)"))
        assertTrue(text.contains("12 m"))
        assertTrue(text.contains("not a code value"))
    }
}
