package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand check, SBC isolated footing: service q sizes the plan, ultimate q drives shear.
 * Inputs: D = L = 500 kN (service 1000 kN), so Pu = 1.4*500 + 1.7*500 = 1550 kN per SBC 304 Table 5.3.1 Eq 5.3.1b,
 *   column 400x400, fcu 30, fy 420, SBC 200 kPa, t 600 mm, cover 75, bar 10.
 * Plan: net = 200 - 25*0.6 = 185 kPa; A = 1000*1.1/185 = 5.946 m2 (1.1 = existing engine allowance, kept in this patch, see sizing patch);
 *   side 2438 -> 2450 mm; A = 6.0025 m2; qu = 1550/6.0025 = 258.23 kPa (ultimate, built from the same D and L, not divided back out of a factored number).
 * d = 600-75-10 = 515 mm.
 * Punching (SBC 304-CR-18 22.6.4.1 and 22.6.5.3 printed, Table 22.6.5.2 printed, alpha_s = 40):
 *   b0 = 4(400+515) = 3660 mm; fc' = 0.8*30 = 24; sqrt = 4.899
 *   (a) 0.33*4.899 = 1.617; (b) 0.17*(1+2/1)*4.899 = 2.499; (c) 0.083*(2+40*515/3660)*4.899 = 3.02
 *   vc = 1.617 MPa, phi*vc = 0.75*1.617 = 1.212 MPa (the old alpha_s = 4 gave 1.042 and governed wrongly).
 *   Vu = 1550 - 258.23*(0.915)^2 = 1333.8 kN; vu = 1333.8e3/(3660*515) = 0.7076 MPa.
 */
class SBCIsolatedFootingHandCheckTest {
    private val footing = SBCFooting()

    @Test
    fun `isolated footing service and ultimate pressure and punching match the hand calc`() {
        val r = footing.designIsolatedFooting(30.0, 420.0, 400.0, 400.0, 1000.0 / 2.0, 1000.0 / 2.0, 0.0, 0.0, 200.0, 600.0, LoadCombination.DEAD_LIVE)
        assertEquals(2450.0, r.requiredWidth, 0.01)
        assertEquals(2450.0, r.requiredLength, 0.01)
        // service pressure 1000/6.0025
        assertEquals(166.6, r.soilPressure, 0.1)
        assertEquals(0.7076, r.punchingShearCheck.appliedShear, 0.005)
        assertEquals(1.2125, r.punchingShearCheck.shearCapacity, 0.002)
        assertEquals(3660.0, r.punchingShearCheck.criticalPerimeter, 0.01)
        assertTrue(r.punchingShearCheck.isSafe)
    }

    @Test
    fun `punching capacity uses alpha_s 40`() {
        val c = footing.checkPunchingShear(30.0, 400.0, 400.0, 515.0, 1290.78, LoadCombination.DEAD_LIVE)
        assertEquals(0.75 * 0.33 * Math.sqrt(24.0), c.shearCapacity, 0.002)
        assertEquals(0.685, c.appliedShear, 0.005)
    }
}
