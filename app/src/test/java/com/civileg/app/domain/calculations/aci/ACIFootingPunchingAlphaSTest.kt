package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Punching at a footing column, ACI 318-14 22.6.4.1 and 22.6.5.3, Table 22.6.5.2. The ACI twin of the SBC footing fix:
 * the perimeter runs d/2 from the column faces and stops at any footing edge nearer than d/2, and alpha_s follows the edges
 * that cut it (40 none, 30 one, 20 two or more) instead of the fixed 40.
 *
 * The ACI row carries forces in kN, so appliedShear is Pu and shearCapacity is phi*vn*bo*d.
 * Shared inputs: fcu 30 (f'c = 24, sqrt = 4.8990), square column 400x400, d = 500 (d/2 = 250), Pu = 1000 kN, beta = 1:
 *   (a) 0.33*4.8990 = 1.6167   (b) 0.17*(1+2/1)*4.8990 = 2.4985   (c) 0.083*(2 + alpha_s*d/bo)*4.8990
 */
class ACIFootingPunchingAlphaSTest {
    private val footing = ACIFooting()

    @Test
    fun `footing wide enough that d-2 reaches every edge keeps bo and alpha_s 40`() {
        // Plan 2450x2450: margin (2450-400)/2 = 1025 > 250, no cut. bo = 2*((400+500) + (400+500)) = 3600.
        // (c) = 0.083*(2+40*500/3600)*4.8990 = 3.0720, so (a) governs: phi*vn = 1.2125 MPa -> 0.75*1.2125*3600*500/1000 = 2182.5 kN.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1000.0, 2450.0, 2450.0)
        assertEquals(3600.0, r.criticalPerimeter, 1e-6)
        assertEquals(1000.0, r.appliedShear, 1e-6)
        assertEquals(2182.50, r.shearCapacity, 0.01)
        assertTrue(r.isSafe)
    }

    @Test
    fun `one side nearer than d-2 stops the section at that edge`() {
        // Plan 800x2450: margin across (800-400)/2 = 200 < 250, so both of those parallel edges cut the perimeter.
        // spanAcross = 400+250+200 = 850, spanAlong = 400+250+250 = 900; bo = 2*(850+900) - 900 = 2600; alpha_s 20.
        // (c) = 0.083*(2+20*500/2600)*4.8990 = 2.3771, so (a) still governs: 0.75*1.6167*2600*500/1000 = 1576.25 kN.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1000.0, 800.0, 2450.0)
        assertEquals(2600.0, r.criticalPerimeter, 1e-6)
        assertEquals(1576.25, r.shearCapacity, 0.01)
        assertEquals(0.6344, r.utilizationRatio, 1e-4)
        assertTrue(r.isSafe)
    }

    @Test
    fun `edges nearer than d-2 on both axes leave one corner of the section`() {
        // Plan 800x800: margin 200 < 250 on both axes. spanX = spanY = 850; bo = 2*1700 - 850 - 850 = 1700; alpha_s 20.
        // (c) = 0.083*(2+20*500/1700)*4.8990 = 3.6942, (a) governs -> 0.75*1.6167*1700*500/1000 = 1030.62 kN.
        // Pu 1500 kN exceeds it: the row fails.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1500.0, 800.0, 800.0)
        assertEquals(1700.0, r.criticalPerimeter, 1e-6)
        assertEquals(1030.62, r.shearCapacity, 0.01)
        assertFalse(r.isSafe)
    }

    @Test
    fun `alpha_s 40 and 20 differ where the third limit governs`() {
        // Column 2000x2000, d = 300 (d/2 = 150), f'c = 24: limit (c) governs, so alpha_s shows in the capacity.
        // Plan 6000x6000: margin 2000 > 150, no cut, bo = 4*(2000+300) = 9200.
        //   (c) = 0.083*(2+40*300/9200)*4.8990 = 1.3436 -> 0.75*1.3436*9200*300/1000 = 2781.25 kN (alpha_s 20 would give 2232.3).
        val wide = footing.checkPunchingInFooting(30.0, 2000.0, 2000.0, 300.0, 1000.0, 6000.0, 6000.0)
        assertEquals(9200.0, wide.criticalPerimeter, 1e-6)
        assertEquals(2781.25, wide.shearCapacity, 0.01)

        // Plan 2200x6000: margin across 100 < 150 cuts both parallel edges. spanX = 2000+150+100 = 2250, spanY = 2300.
        //   bo = 2*(2250+2300) - 2300 = 6800; alpha_s 20: (c) = 0.083*(2+20*300/6800)*4.8990 = 1.1721 -> 1793.17 kN.
        val narrow = footing.checkPunchingInFooting(30.0, 2000.0, 2000.0, 300.0, 1000.0, 2200.0, 6000.0)
        assertEquals(6800.0, narrow.criticalPerimeter, 1e-6)
        assertEquals(1793.17, narrow.shearCapacity, 0.01)
    }
}
