package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam's demand steps, pinned to hand numbers rather than to the engine they feed.
 *
 * wu, Mu and Vu are the input to every check below them on the card. A test that pins them to the engine's own
 * moments proves only that the engine agrees with itself: if the coefficient or the load pair were wrong, the step and
 * the check would be wrong together and the test would still be green. These numbers are worked by hand from the
 * entered loads and the declared support.
 *
 * Section 300 x 500 mm over 5.00 m, dead 15.00 kN/m, live 9.00 kN/m, ECP (1.4 and 1.6):
 *   self-weight = 25 x 0.30 x 0.50 = 3.75 kN/m
 *   wu = 1.4 x (15.00 + 3.75) + 1.6 x 9.00 = 26.25 + 14.40 = 40.65 kN/m
 *   simply supported:  M = 40.65 x 5.00^2 / 8 = 127.03125 kN.m,  V = 40.65 x 5.00 / 2 = 101.625 kN
 *   fixed both ends:   M support = 40.65 x 5.00^2 / 12 = 84.6875 kN.m,  M midspan = 42.34375 kN.m
 */
class BeamDemandStepHandNumbersTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(support: CalculatorEngine.SupportType) = engine.designBeam(
        width = 300.0, height = 500.0, span = 5.0, fcu = 25.0, fy = 360.0,
        deadLoad = 15.0, liveLoad = 9.0, preferredDiameter = 16, code = DesignCode.ECP,
        supportType = support
    )

    private fun step(r: CalculatorEngine.BeamResult, number: Int) =
        r.calculationSteps.first { it.stepNumber == number }

    @Test
    fun `the factored load step prints the hand load, self-weight included`() {
        val load = step(design(CalculatorEngine.SupportType.HINGED_HINGED), 1)
        assertEquals("wu = 40.65 kN/m", load.result)
        assertTrue("the step has to say what the self-weight was: ${load.formulaWithValues}",
            load.formulaWithValues.contains("self-weight 3.75 kN/m"))
    }

    @Test
    fun `the simply supported moment step prints the hand moment`() {
        val moment = step(design(CalculatorEngine.SupportType.HINGED_HINGED), 2)
        // 40.65 x 25 / 8 = 127.03125; the card prints two decimals in the pair and one in the result.
        assertEquals("Mtop = 0.00 kN·m, Mbottom = 127.03 kN·m", moment.formulaWithValues)
        assertEquals("Mu = 127.0 kN·m", moment.result)
    }

    @Test
    fun `the shear step prints the hand shear`() {
        val shear = step(design(CalculatorEngine.SupportType.HINGED_HINGED), 3)
        // 40.65 x 5.00 / 2 = 101.625
        assertEquals("Vu = 101.6 kN", shear.result)
        assertTrue("the line has to carry the load and the span it multiplied: ${shear.formulaWithValues}",
            shear.formulaWithValues.contains("Vu = 40.65") && shear.formulaWithValues.contains("5.00"))
    }

    @Test
    fun `the fixed-ended moment step prints the hand coefficients, not the simply supported one`() {
        val moment = step(design(CalculatorEngine.SupportType.FIXED_FIXED), 2)
        // 40.65 x 25 / 12 = 84.6875 at the support, / 24 = 42.34375 at midspan. The design takes the larger.
        assertEquals("Mtop = 84.69 kN·m, Mbottom = 42.34 kN·m", moment.formulaWithValues)
        assertEquals("Mu = 84.7 kN·m", moment.result)
    }
}
