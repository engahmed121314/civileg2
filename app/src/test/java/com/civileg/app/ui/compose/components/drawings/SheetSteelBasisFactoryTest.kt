package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.base.BeamSteelBasis
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What each element's factory puts on the summary, so the sheet and the BOQ describe one figure one way.
 *
 * The basis sentences are asserted against the basis objects themselves, never against a copy of their text.
 */
class SheetSteelBasisFactoryTest {

    @Test
    fun `the tank's schedule figure is issued as a quantity`() {
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            length = 4.0, width = 3.0, height = 2.5,
            wallThickness = 0.25, baseThickness = 0.30,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 1200.0, cost = 0.0,
            code = DesignCode.ECP, steelFromSchedule = true
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.SCHEDULE_NOTE, summary.steelBasis)
        assertTrue(summary.steelIsQuantity)
        assertEquals(1200.0, summary.steelWeight, 0.0)
    }

    @Test
    fun `a tank with no schedule carries no steel figure and says so`() {
        // The circular tank issues no schedule today. The sheet must print no weight rather than a ratio standing in
        // for a take-off, and the basis line has to say which of the two it is.
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.CIRCULAR_GROUND,
            length = 4.0, width = 4.0, height = 2.5,
            wallThickness = 0.25, baseThickness = 0.30,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 0.0, cost = 0.0,
            code = DesignCode.ECP, steelFromSchedule = false
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.NO_SCHEDULE_NOTE, summary.steelBasis)
        assertFalse(summary.steelIsQuantity)
        assertEquals(0.0, summary.steelWeight, 0.0)
    }

    @Test
    fun `a beam's designed bars are issued with the beam basis sentence`() {
        val result = CalculatorEngine.BeamResult(
            isSafe = true, concreteVolume = 1.2, steelWeight = 180.0, code = DesignCode.ECP
        )
        val summary = beamDrawingSummary(result)
        assertEquals(BeamSteelBasis.NOTE, summary.steelBasis)
        assertTrue(summary.steelIsQuantity)
        assertEquals("STEEL: 180.0 kg", summary.steelLine)
    }
}
