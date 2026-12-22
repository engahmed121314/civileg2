package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One thickness, one volume.
 *
 * The app adopts the stair's waist from the span/thickness table and prints it as the result's thickness; the volume
 * is that same number times the inclined length and the width. Two facts, one variable - and the way this goes wrong
 * in a year is somebody computing the volume from a thickness of their own, after which the sheet prints one waist and
 * the quantity is for another. These assertions are about the relation between the published numbers, so they hold for
 * any geometry and fail the moment a second thickness enters the volume.
 *
 * The engine is built with a relaxed SettingsManager, the way EngineeringDetailExpansionTest builds it: the stair path
 * reads no setting, and the alternative - a hand-built StairResult - would assert the arithmetic of this test rather
 * than the engine's.
 */
class StairConcreteThicknessTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun design(code: DesignCode, type: CalculatorEngine.StairType, fy: Double = 360.0) =
        engine.designStaircase(
            type = type, span = 5.0, riser = 150.0, tread = 300.0,
            deadLoad = 5.0, liveLoad = 4.0, fcu = 25.0, fy = fy,
            preferredDiameter = 12, code = code,
            stairWidthMm = 1200.0,
            supportCondition = StairSupportCondition.SIMPLY_SUPPORTED,
            landingLengthMm = 3000.0, landingWidthMm = 1200.0, landingThicknessMm = 150.0
        )

    /** The total the card prints is exactly the sum of the terms its basis line prints. */
    @Test
    fun `the concrete total is its flights and its landings`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            for (type in listOf(
                CalculatorEngine.StairType.SINGLE_FLIGHT,
                CalculatorEngine.StairType.DOUBLE_FLIGHT,
                CalculatorEngine.StairType.TRIPLE_FLIGHT
            )) {
                val r = design(code, type)
                assertEquals(
                    "$code $type: the total is not its flights plus its landings",
                    r.concreteVolume,
                    r.perFlightConcreteVolume * r.flightCount + r.landingConcreteVolume,
                    1e-9
                )
            }
        }
    }

    /**
     * The volume per unit of the thickness the result publishes is a property of the geometry alone.
     *
     * fy changes the adopted waist and nothing else in the geometry, so the inclined length and the width are the same
     * in both runs. If the volume were ever computed from a thickness other than the published one, the two ratios
     * would not agree - which is exactly the failure this pins.
     */
    @Test
    fun `the volume scales with the thickness the result publishes`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val thin = design(code, CalculatorEngine.StairType.SINGLE_FLIGHT, fy = 280.0)
            val thick = design(code, CalculatorEngine.StairType.SINGLE_FLIGHT, fy = 500.0)
            assertTrue("$code: the fixture must produce two different waists", thick.thickness > thin.thickness)
            val thinPerMm = thin.perFlightConcreteVolume / (thin.thickness / 1000.0)
            val thickPerMm = thick.perFlightConcreteVolume / (thick.thickness / 1000.0)
            assertEquals("$code: the volume was not computed from the published thickness", thinPerMm, thickPerMm, 1e-9)
        }
    }
}
