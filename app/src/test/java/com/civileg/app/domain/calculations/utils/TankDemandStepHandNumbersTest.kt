package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.TankThicknessBasis
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.drawings.tankDrawingSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `the wall thickness step says its rule is an app assumption`() {
        val step = design().calculationSteps.first { it.stepNumber == 3 }
        assertTrue(
            "the ECP rectangular rule is named as an app assumption, in the same words the sheet uses",
            step.formulaWithValues.contains(TankThicknessBasis.WALL_RECT_NOTE)
        )
        assertTrue("no clause is cited for it", !step.formulaWithValues.contains("code crack"))
        assertTrue("and none is implied by a clause number", !step.formulaWithValues.contains("CLAUSE"))
    }

    @Test
    fun `the sheet carries the same sentence as the step`() {
        val sheet = tankDrawingSummary(design())
        assertTrue("the sheet says it too", sheet.codeNotes.contains(TankThicknessBasis.WALL_RECT_NOTE))
    }

    @Test
    fun `a circular tank gets the H over 12 sentence`() {
        val res = engine.designTank(
            type = CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 36.0, heightM = 3.0,
            fcu = 25.0, fy = 360.0, code = DesignCode.ECP
        )
        val step = res.calculationSteps.first { it.stepNumber == 3 }
        assertTrue(step.formulaWithValues.contains(TankThicknessBasis.WALL_SLENDER_NOTE))
    }

    @Test
    fun `the base thickness rule is named as an app assumption too`() {
        val step = design().calculationSteps.first { it.stepNumber == 3 }
        assertTrue(
            "the base rule is named in the same sentence style as the wall",
            step.formulaWithValues.contains(TankThicknessBasis.BASE_RECT_NOTE)
        )
        assertTrue(
            "and it says it is a minimum, not a default",
            step.formulaWithValues.contains("a minimum, not a default")
        )
        val sheet = tankDrawingSummary(design())
        assertTrue("the sheet says it too", sheet.codeNotes.contains(TankThicknessBasis.BASE_RECT_NOTE))
    }

    @Test
    fun `a circular tank gets the base over 10 sentence`() {
        val res = engine.designTank(
            type = CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 36.0, heightM = 3.0,
            fcu = 25.0, fy = 360.0, code = DesignCode.ECP
        )
        val step = res.calculationSteps.first { it.stepNumber == 3 }
        assertTrue(step.formulaWithValues.contains(TankThicknessBasis.BASE_CIRC_NOTE))
    }
}
