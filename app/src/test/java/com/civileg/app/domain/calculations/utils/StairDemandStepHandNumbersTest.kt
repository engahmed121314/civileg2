package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The stair's two demand steps, pinned to hand numbers rather than to the engine they feed.
 *
 * The factored load and the design moment are the input to the steel and the shear rows below them on the card, so
 * reading them back off the engine proves only that the engine agrees with itself. Worse, the moment step's own
 * formula line prints the coefficient as maxMoment / (wu x L^2), which is the engine divided by the engine: it reads
 * 0.1250 whatever the moment is. The hand number is what fixes it.
 *
 * Single flight 3.00 m span, 170 mm riser, 300 mm tread, dead 8.00 kN/m2, live 3.00 kN/m2, ECP (1.4 and 1.6):
 *   wu = 1.4 x 8.00 + 1.6 x 3.00 = 11.20 + 4.80 = 16.00 kN/m2
 *   Mu = 16.00 x 3.00^2 / 8 = 18.00 kN.m/m, the coefficient being the simply supported 1/8
 */
class StairDemandStepHandNumbersTest {

    private val engine = testCalculatorEngine()

    private fun design() = engine.designStaircase(
        type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 3.0, riser = 0.17, tread = 0.30,
        deadLoad = 8.0, liveLoad = 3.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP
    )

    @Test
    fun `the factored load step prints the hand load and the pair it used`() {
        val step = design().calculationSteps.first { it.stepNumber == 2 }
        assertEquals("wu = 1.4*DL + 1.6*LL", step.formula)
        assertEquals("16.00", step.result)
        assertEquals("kN/m2", step.unit)
        assertEquals("wu = 16.00 kN/m2", step.formulaWithValues)
    }

    @Test
    fun `the design moment step prints the hand moment`() {
        val step = design().calculationSteps.first { it.stepNumber == 3 }
        // 16.00 x 3.00^2 / 8 = 18.00 kN.m/m
        assertEquals("Mu = 18.0 kN·m/m", step.formulaWithValues)
        assertEquals("18.0", step.result)
        // The coefficient the card names is the simply supported one, not whatever the division produced.
        assertEquals(
            "Mu = wu*L^2*coefficient; coefficient = 0.1250",
            step.formula
        )
    }
}
