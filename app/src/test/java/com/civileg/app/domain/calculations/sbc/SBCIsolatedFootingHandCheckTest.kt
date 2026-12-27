// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand check, SBC isolated footing: service q sizes the plan, ultimate q drives shear.
 * Inputs: P service 1000 kN, Pu 1500 kN, column 400x400, fcu 30, fy 420, SBC 200 kPa, t 600 mm, cover 75, bar 10.
 * Plan: net = 200 - 25*0.6 = 185 kPa; A = 1000*1.1/185 = 5.946 m2 (1.1 = existing engine allowance, kept in this patch, see sizing patch);
 *   side 2438 -> 2450 mm; A = 6.0025 m2; qu = 1500/6.0025 = 249.9 kPa (ultimate, from the factored load).
 * d = h - cover - half the bar the design places = 600 - 75 - 6 = 519 mm (the design places Dia 12).
 * Punching (SBC 304-CR-18 22.6.4.1 and 22.6.5.3 printed, Table 22.6.5.2 printed, alpha_s = 40):
 *   b0 = 4(400+519) = 3676 mm; f'c = 30, the strength entered and used as entered; sqrt = 5.477
 *   (a) 0.33*5.477 = 1.807; (b) 0.17*(1+2/1)*5.477 = 2.793; (c) 0.083*(2+40*519/3676)*5.477 = 3.477
 *   vc = 1.807 MPa, phi*vc = 0.75*1.807 = 1.3556 MPa (the old alpha_s = 4 gave 1.042 and governed wrongly).
 *   Before the strength basis was stated the same entry was read as f'c = 0.8*30 = 24 and gave
 *   phi*vc = 1.2125; every limit rises by 1/sqrt(0.8) = 1.1180.
 *   Vu = 1500 - 249.9*(0.919)^2 = 1288.94 kN; vu = 1288.94e3/(3676*519) = 0.6756 MPa.
 *
 * The demand here was 0.685 MPa and the perimeter 3660 mm while the engine checked d = 515 mm, the
 * half of a Dia 20 bar assumed before any bar was chosen: zone (400+515)^2, Vu = 1290.8 kN,
 * 1290.8e3/(3660*515) = 0.685. The bar placed is Dia 12, so the section checked is the one at 519 mm.
 * The capacity is unchanged at 1.3556 MPa because term (a) governs at both depths.
 */
class SBCIsolatedFootingHandCheckTest {
    private val footing = SBCFooting()

    @Test
    fun `isolated footing service and ultimate pressure and punching match the hand calc`() {
        val r = footing.designIsolatedFooting(
            30.0, 420.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 200.0, 600.0,
            LoadCombination.DEAD_LIVE, serviceAxialLoad = 1000.0
        )
        assertEquals(2450.0, r.requiredWidth, 0.01)
        assertEquals(2450.0, r.requiredLength, 0.01)
        // service pressure 1000/6.0025
        assertEquals(166.6, r.soilPressure, 0.1)
        assertEquals(0.6756, r.punchingShearCheck.appliedShear, 0.001)
        assertEquals(1.3556, r.punchingShearCheck.shearCapacity, 0.002)
        assertEquals(3676.0, r.punchingShearCheck.criticalPerimeter, 0.01)
        assertTrue(r.punchingShearCheck.isSafe)
    }

    @Test
    fun `punching capacity uses alpha_s 40`() {
        val c = footing.checkPunchingShear(30.0, 400.0, 400.0, 515.0, 1290.78, LoadCombination.DEAD_LIVE)
        assertEquals(0.75 * 0.33 * Math.sqrt(30.0), c.shearCapacity, 0.002)
        assertEquals(0.685, c.appliedShear, 0.005)
    }
}
