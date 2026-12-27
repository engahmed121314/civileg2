package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The tank's demand step, pinned to a hand number rather than to the engine it feeds.
 *
 * The water pressure is the input to the wall thickness, both reinforcement rows and the moments behind them, so
 * reading it back off the engine proves only that the engine agrees with itself.
 *
 * 3.00 m high, 36 m3, ECP: the design uses the depth below the 300 mm freeboard,
 *   hw = 3.00 - 0.30 = 2.70 m
 *   p  = 9.81 x 2.70 = 26.487 kN/m2, printed to one decimal as 26.5
 */
class TankDemandStepHandNumbersTest {

    private val engine = testCalculatorEngine()

    private fun design() = engine.designTank(
        type = CalculatorEngine.TankType.UNDERGROUND, capacity = 36.0, heightM = 3.0,
        fcu = 25.0, fy = 360.0, code = DesignCode.ECP
    )

    @Test
    fun `the water pressure step prints the hand pressure at the designed depth`() {
        val step = design().calculationSteps.first { it.stepNumber == 2 }
        assertEquals("p = γw·hw", step.formula)
        // The line carries the depth it used and the pressure it computed: 9.81 x 2.70 = 26.487.
        assertEquals("p = 9.81 × 2.70 = 26.5 kN/m²", step.formulaWithValues)
        assertEquals("26.5 kN/m²", step.result)
    }
}
