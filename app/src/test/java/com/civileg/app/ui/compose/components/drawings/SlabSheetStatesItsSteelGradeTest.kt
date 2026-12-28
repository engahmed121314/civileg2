package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A slab sheet states the steel grade the design was formed at, and prints nothing when the result states none.
 *
 * The slab result carried no grade at all, so the sheet had nothing to print and a reader holding a slab drawing could
 * not tell a 400 grade from a 360 one - while the flat-slab sheet, whose result does carry it, printed it. The grade is
 * now on the result and the summary passes it through.
 *
 * The second assertion is the one that keeps this from becoming the defect it fixes: a result built without a grade
 * carries 0.0, and a summary that passed 0.0 through would print "fy 0 MPa" - a number no design ever had.
 */
class SlabSheetStatesItsSteelGradeTest {

    private fun slab(fyMpa: Double = 0.0) = CalculatorEngine.SlabResult(
        type = CalculatorEngine.SlabType.SOLID,
        isSafe = true,
        fyMpa = fyMpa
    )

    @Test
    fun `the sheet states the grade the design used`() {
        assertEquals(400.0, slabDrawingSummary(slab(fyMpa = 400.0)).steelYieldMpa)
        assertEquals(350.0, slabDrawingSummary(slab(fyMpa = 350.0)).steelYieldMpa)
    }

    @Test
    fun `a result that states no grade prints none`() {
        assertNull("a 0.0 grade must not reach the sheet as 'fy 0 MPa'", slabDrawingSummary(slab()).steelYieldMpa)
    }
}
