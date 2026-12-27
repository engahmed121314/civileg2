package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The column's demand step, pinned to hand numbers rather than to the engine it feeds.
 *
 * Pu and Mu are the input to the eccentricity, the capacity and the slenderness rows above and below them on the card,
 * so a test that reads them back off the engine proves only that the engine agrees with itself. These are worked by
 * hand from the entered load, the section and the clear height.
 *
 * 300 x 400 mm, clear height 3.00 m, Pu entered 1000 kN, Mx 30, My 40, ECP (dead factor 1.40):
 *   self-weight = 25 x 0.30 x 0.40 x 3.00 = 9.00 kN
 *   Pu,design  = 1000 + 1.40 x 9.00 = 1012.6 kN
 *   Mu         = sqrt(30^2 + 40^2) = 50.0 kN.m
 */
class ColumnDemandStepHandNumbersTest {

    private val engine = testCalculatorEngine()

    private fun design(mx: Double, my: Double) = engine.designColumn(
        width = 300.0, depth = 400.0, pu = 1000.0, mx = mx, my = my,
        fcu = 30.0, fy = 400.0, code = DesignCode.ECP, clearHeight = 3000.0,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0
    )

    @Test
    fun `the ultimate load step prints the hand axial and the hand resultant moment`() {
        val step = design(mx = 30.0, my = 40.0).calculationSteps.first { it.stepNumber == 1 }
        // The line has to carry the entered load, the factor, the self-weight it was applied to, and both moments.
        assertEquals(
            "Pu = 1000 + 1.40×9.00 = 1013 kN, Mux = 30.0 kN·m, Muy = 40.0 kN·m",
            step.formulaWithValues
        )
        // 1000 + 1.4 x 9.00 = 1012.6, printed to the nearest kN; sqrt(30^2 + 40^2) = 50.0.
        assertEquals("Pu = 1013 kN, Mu = 50.0 kN·m", step.result)
    }

    @Test
    fun `the resultant is the two entered moments combined, not one of them`() {
        // 6 and 8 are the two legs of a 6-8-10 triangle: the resultant is 10.0, and either moment on its own would
        // print as itself.
        val step = design(mx = 6.0, my = 8.0).calculationSteps.first { it.stepNumber == 1 }
        assertEquals("Pu = 1013 kN, Mu = 10.0 kN·m", step.result)
    }
}
