package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A saved stair bills the schedule its own sheet prints, step bars and cage included.
 *
 * The saved figure used to come from the engine's schedule, which cannot see the step bars or the cage because
 * they are user inputs rather than design output. So a stair with those bars entered weighed less in the project
 * BOQ than on its sheet, and nothing caught it: the fixture has to carry the bars, because a stair without them
 * is exactly the case where the two figures already agreed.
 */
class StairSavedSteelTest {

    // Same isolation as StairContractTest: the stair path does not read SettingsManager, and Android's
    // unit-test bootclasspath hides sun.misc, so the engine is allocated without its constructor.
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun design() = engine().designStaircase(
        CalculatorEngine.StairType.SINGLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 360.0, 12,
        DesignCode.ECP, 1400.0, StairSupportCondition.SIMPLY_SUPPORTED
    )

    private val barsEntered = StairExtraBars(
        stepBarDiaMm = 10.0, stepBarSpacingMm = 250.0,
        cageDiaMm = 8.0, cageSpacingMm = 200.0, cageHeightMm = 300.0, cageLengthMm = 200.0
    )

    @Test
    fun aSavedStairBillsTheScheduleItsSheetPrintsBarsIncluded() {
        val result = design()
        assertTrue("fixture: the schedule has to be issued for this test to mean anything",
            result.quantityReview?.fabricationScheduleAvailable == true)

        val sheetKg = StairSchedule.rows(result, barsEntered).sumOf { it.totalWeightKg }
        val engineKg = StairSchedule.rows(result, StairExtraBars.NONE).sumOf { it.totalWeightKg }
        assertTrue("fixture: the entered bars must move the total, or this test proves nothing",
            sheetKg > engineKg + 1e-6)

        val saved = StairSchedule.withBilledSteel(result, barsEntered)
        assertEquals("the saved steel is the schedule the sheet prints for the same bars",
            sheetKg, saved.steelWeight, 1e-8)
        assertEquals("the saved review carries that same number as its final steel",
            sheetKg, saved.quantityReview!!.finalSteelKg!!, 1e-8)
        assertEquals("the stored scope word describes the figure stored beside it",
            StairSchedule.SCHEDULE_TOTAL, StairSchedule.quantityScope(saved))
    }

    @Test
    fun aWithheldScheduleKeepsTheNetFigureAndTheScopeSaysSo() {
        val withheld = design().let { r ->
            r.copy(quantityReview = r.quantityReview!!.copy(fabricationScheduleAvailable = false))
        }
        val saved = StairSchedule.withBilledSteel(withheld, barsEntered)
        assertEquals("a withheld schedule changes no figure", withheld.steelWeight, saved.steelWeight, 0.0)
        assertNull("and states no final steel", saved.quantityReview!!.finalSteelKg)
        assertEquals("so the stored scope says net flight, not schedule",
            StairSchedule.NET_FLIGHT_ONLY, StairSchedule.quantityScope(saved))
    }
}
