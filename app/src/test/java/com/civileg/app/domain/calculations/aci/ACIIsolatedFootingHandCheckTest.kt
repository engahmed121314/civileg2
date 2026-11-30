package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand check, ACI isolated footing: service q sizes the plan, ultimate q drives punching.
 * P service 1000, Pu 1500, column 400x400, fcu 30 (f'c 24), SBC 200 kPa, t 600, cover 75, d = 600-75-10 = 515 mm.
 *   net = 200-25*0.6 = 185 kPa; A = 1000/185 = 5.405 m2; side 2325 -> 2350 mm; A = 5.5225 m2
 *   service q = 1000/5.5225 = 181.1 kPa; qu = 1500/5.5225 = 271.6 kPa
 *   b0 = 4*(400+515) = 3660; Vu = 1500 - 271.6*0.915^2 = 1272.6 kN (ACI 318-14 22.6.4.1, net of soil reaction)
 *   phi*Vc = 0.75*0.33*sqrt(24)*3660*515/1000 = 2285.4 kN (Table 22.6.5.2 term (a) governs; alpha_s = 40)
 */
class ACIIsolatedFootingHandCheckTest {
    @Test
    fun `service pressure ultimate pressure and net punching match the hand calc`() {
        val r = ACIFooting().designIsolatedFooting(
            30.0, 420.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 200.0, 600.0,
            LoadCombination.DEAD_LIVE, serviceAxialLoad = 1000.0
        )
        assertEquals(2350.0, r.requiredWidth, 0.01)
        assertEquals(181.1, r.soilPressure, 0.1)
        assertEquals(1272.6, r.punchingShearCheck.appliedShear, 0.3)
        assertEquals(2285.4, r.punchingShearCheck.shearCapacity, 0.5)
        assertTrue(r.punchingShearCheck.isSafe)
    }

    // Combined footing end column (footing edge 150 mm from the face < d/2 = 257.5): 3-sided section, alpha_s = 30,
    // ACI 318-14 22.6.4.1 / SBC 304-CR-18 printed p.177. bo = 2*807.5+915 = 2530 mm, Vu = 1000 - 276.85*0.8075*0.915 = 795.4 kN,
    // phiVc = 0.75*0.33*sqrt(24)*2530*515/1000 = 1579.8 kN
    @Test
    fun `end column section stops at the footing edge`() {
        val c = ACIFooting().checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        assertEquals(2530.0, c.criticalPerimeter, 0.01)
        assertEquals(795.4, c.appliedShear, 0.3)
        assertEquals(1579.8, c.shearCapacity, 0.5)
    }
}
