package com.civileg.app.domain.calculations.slab

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The solid slab's two demand steps, pinned to hand numbers rather than to the engine they feed.
 *
 * wu and Mx are the input to the steel, the minimum thickness and the shear check below them on the card, so reading
 * them back off the engine proves only that the engine agrees with itself. These are worked by hand from the entered
 * loads.
 *
 * One-way panel 4.00 m x 10.00 m (10.00 > 2 x 4.00, so the short direction carries the load), 150 mm, dead 6.00 kN/m2,
 * live 3.00 kN/m2, ECP (1.4 and 1.6):
 *   wu = 1.4 x 6.00 + 1.6 x 3.00 = 8.40 + 4.80 = 13.20 kN/m2
 *   Mx = 13.20 x 4.00^2 / 8 = 26.40 kN.m/m, and no moment is designed in the long direction.
 *
 * The two-way coefficient path is not pinned here: its alpha comes from the code's own table, so a hand number for it
 * would be the table copied into the test. The one-way demand is the one this engine computes from arithmetic alone.
 */
class SlabDemandStepHandNumbersTest {

    private val engine = testCalculatorEngine()

    private fun design() = engine.designSlab(
        lxM = 4.0, lyM = 10.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = 25.0, fy = 360.0, ts = 150.0, preferredDiameter = 12, code = DesignCode.ECP
    )

    @Test
    fun `the factored load step prints the hand load and the pair it used`() {
        val step = design().calculationSteps.first { it.stepNumber == 1 }
        assertEquals("wu = 13.20 kN/m²", step.result)
        // The pair beside the number has to be the pair that produced it.
        assertEquals("wu = 1.4DL + 1.6LL", step.formula)
    }

    @Test
    fun `the design moment step prints the hand moment for the short direction`() {
        val step = design().calculationSteps.first { it.stepNumber == 2 }
        // 13.20 x 4.00^2 / 8 = 26.40 kN.m/m; the long direction is designed on minimum steel, so its moment is zero.
        assertEquals("Mx = 26.40 kN·m/m, My = 0.00 kN·m/m", step.formulaWithValues)
        assertEquals("Mx = 26.40 kN·m/m", step.result)
    }
}
