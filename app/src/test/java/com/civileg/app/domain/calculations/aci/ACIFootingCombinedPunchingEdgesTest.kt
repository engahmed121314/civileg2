package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Punching at an end column of an ACI combined footing, 318-14 22.6.4.1 with alpha_s from 22.6.5.3 and Table 22.6.5.2.
 * The overhang past a column face is often nearer than d/2, so the section stops at the footing end; the interior section
 * claims a perimeter that does not exist there and overstates the capacity.
 *
 * Hand calculation, fcu 30 (f'c = 24, sqrt = 4.8990), column 400x400 (cLong 400 along the footing, cTrans 400 across),
 * d = 615 (d/2 = 307.5), Pu = 1400 kN, beta = 1:
 *   (a) 0.33*4.8990 = 1.6167   (b) 0.17*(1+2/1)*4.8990 = 2.4985   (c) 0.083*(2 + alpha_s*d/b0)*4.8990
 *   With eOut 500 and width 2750: along = 400+307.5+307.5 = 1015, across = 400+615 = 1015, no cut,
 *     b0 = 4060, alpha_s 40, (c) = 3.2772, so (a) governs: phi*vn = 0.75*1.6167*4060*615/1000 = 3027.5 kN.
 *   With eOut 150: the end edge cuts the section, along = 400+307.5+150 = 857.5, b0 = 2*(857.5+1015) - 1015 = 2730,
 *     alpha_s 30, (c) = 3.5616, (a) governs: 0.75*1.6167*2730*615/1000 = 2035.7 kN.
 *   With eOut 150 and width 800: the side margins (800-400)/2 = 200 are nearer than 307.5 too, across = 800,
 *     b0 = 2*(857.5+800) - 800 - 2*857.5 = 800, alpha_s 20 (three cut edges), 0.75*1.6167*800*615/1000 = 596.6 kN.
 */
class ACIFootingCombinedPunchingEdgesTest {
    private val footing = ACIFooting()

    @Test
    fun `overhang beyond d-2 keeps the full section and alpha_s 40`() {
        val r = footing.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 615.0, 1400.0, 500.0, 2750.0)
        assertEquals(4060.0, r.criticalPerimeter, 1e-6)
        assertEquals(3027.48, r.shearCapacity, 0.01)
        assertTrue(r.isSafe)
    }

    @Test
    fun `end edge nearer than d-2 stops the section and takes alpha_s 30`() {
        val r = footing.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 615.0, 1400.0, 150.0, 2750.0)
        assertEquals(2730.0, r.criticalPerimeter, 1e-6)
        assertEquals(2035.72, r.shearCapacity, 0.01)
        assertEquals(0.6877, r.utilizationRatio, 1e-4)
        assertTrue(r.isSafe)
    }

    @Test
    fun `end and side edges cut together leave one corner and alpha_s 20`() {
        val r = footing.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 615.0, 1400.0, 150.0, 800.0)
        assertEquals(800.0, r.criticalPerimeter, 1e-6)
        assertEquals(596.55, r.shearCapacity, 0.01)
        assertFalse(r.isSafe)
    }

    @Test
    fun `both end columns of the symmetric golden footing use the edge section`() {
        // The golden vector: P1 = P2 = 1400 kN, S = 3 m, qa = 200 kPa, h = 700 (d = 615), 400x400 columns.
        // L = 3700, B = 2750, overhang past each column face 150 mm < 307.5, so b0 = 2730 mm and phi*vn = 2035.7 kN
        // for both columns; the footing stays safe and the reported row is the worse of the two, which here is either.
        val result = footing.designCombinedFooting(
            30.0, 400.0, 1400.0, 1400.0, 3000.0, 200.0, 700.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0
        )
        assertEquals(2730.0, result.punchingShearCheck.criticalPerimeter, 1e-6)
        assertEquals(2035.7, result.punchingShearCheck.shearCapacity, 1.0)
        assertTrue(result.punchingShearCheck.isSafe)
    }
}
