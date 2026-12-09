package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stair steel figure is the total of the bar schedule rows the sheet prints, on every lane.
 *
 * The 8 Dec device run billed a net-flight number while the same page printed marks 01-03 from the schedule: over the
 * case matrix the figure was 16 percent under the take-off, 38 percent on ECP. The fix makes the billed number the
 * schedule total, and this test is what notices if the two drift apart again - a change to a row formula in
 * BbsGenerator would otherwise move the schedule without moving the figure.
 */
class StairTakeoffMatchesScheduleTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode, type: StairType = StairType.STRAIGHT, landing: Boolean = false) =
        engine.designStaircase(
            type = type, span = 3.0, riser = 150.0, tread = 300.0,
            deadLoad = 6.0, liveLoad = 4.0, fcu = 25.0, fy = 400.0,
            preferredDiameter = 12, code = code, stairWidthMm = 1200.0,
            landingLengthMm = if (landing) 1200.0 else null,
            landingWidthMm = if (landing) 1200.0 else null,
            landingThicknessMm = if (landing) 150.0 else null
        )

    @Test
    fun `the billed steel is the total of the schedule rows the sheet prints`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = design(code)
            val rows = BbsGenerator.generateStairBbs("S1", r, r.stairWidthMm)
            assertTrue("$code: the sheet prints no rows", rows.isNotEmpty())
            assertEquals("$code billed steel vs schedule total", rows.sumOf { it.totalWeightKg }, r.steelWeight, 1e-6)
            assertEquals("$code quantity review final steel", r.steelWeight, r.quantityReview!!.finalSteelKg!!, 1e-6)
        }
    }

    @Test
    fun `the ECP take-off carries the top bars that lane designs`() {
        val r = design(DesignCode.ECP)
        assertTrue("ECP designs support top steel", r.flightTopRebar.isNotBlank())
        val rows = BbsGenerator.generateStairBbs("S1", r, r.stairWidthMm)
        val top = rows.single { it.barMark == "02" }
        assertTrue("the top row carries weight", top.totalWeightKg > 0.0)
        assertTrue("the billed steel is above the net flight bars",
            r.steelWeight > r.quantityReview!!.netFlightSteelKg)
    }

    @Test
    fun `the disclaimer names top steel only where the lane does not design it`() {
        val ecp = design(DesignCode.ECP).quantityReview!!.qualifications.joinToString(" ")
        val aci = design(DesignCode.ACI).quantityReview!!.qualifications.joinToString(" ")
        assertTrue("ECP must not claim its designed top steel is outside the number: $ecp",
            !ecp.contains("Top and landing steel are not designed"))
        assertTrue("ACI designs neither, so its number must say so: $aci",
            aci.contains("Top and landing steel are not designed"))
    }
}
