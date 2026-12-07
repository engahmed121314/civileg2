package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The second-order numbers the column page prints come from the result, not from the screen: designColumn publishes
 * the design moment it designed each axis for and the added moment that entered the governing axis (ECP 203-2025
 * 6-4-5-2, Eq 6-36). These two cases pin both ends of that: a slender column where an added moment exists, and a
 * short one where it does not, because a nullable field that is never null in a test has not been proven optional.
 *
 * Slender case: 300 x 600, fcu 30, fy 420, Pu 1500 kN, Mx 50 entered, L = 6.0 m pinned, self-weight off.
 * lambda_Y = 20.0 against the 15 short limit, lambda_X = 10.0 inside it, so the added moment belongs about Y alone:
 * delta = lambda^2 t / 2000 = 400 x 300 / 2000 = 60.0 mm and Madd = 1500 x 60.0 / 1000 = 90.0 kN.m. X keeps the
 * entered 50.0.
 *
 * Short case: 300 x 300, fcu 25, Pu 1000 kN, Mx 90 entered, L = 3.0 m. lambda = 10.0 against the same 15 limit, so
 * no added moment is formed and addedMomentKnM is null while the design moments are the entered ones.
 */
class ColumnSecondOrderResultTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(w: Double, d: Double, pu: Double, mx: Double, fcu: Double, lengthM: Double) =
        engine.designColumn(
            width = w, depth = d, pu = pu, mx = mx, my = 0.0, fcu = fcu, fy = 420.0,
            code = DesignCode.ECP, clearHeight = lengthM, autoIncludeSelfWeight = false
        )

    @Test fun `a slender column publishes the design moments and the added moment it was designed for`() {
        val r = design(300.0, 600.0, 1500.0, 50.0, 30.0, 6000.0)
        assertEquals("X keeps its first-order moment", 50.0, r.designMomentX!!, 1e-6)
        assertEquals("Y carries the added moment", 90.0, r.designMomentY!!, 1e-6)
        assertEquals("Madd about the slender axis", 90.0, r.addedMomentKnM!!, 1e-6)
    }

    @Test fun `a short column publishes no added moment`() {
        val r = design(300.0, 300.0, 1000.0, 90.0, 25.0, 3000.0)
        assertNull("no added moment is formed about a short direction", r.addedMomentKnM)
        assertEquals("the design moment is the entered one", 90.0, r.designMomentX!!, 1e-6)
        assertEquals(0.0, r.designMomentY!!, 1e-6)
    }
}
