package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Punching at a footing column, SBC 304-CR-18 22.6.4.1 and 22.6.5.3, both printed, Table 22.6.5.2 printed.
 *
 * Finding 4: the third capacity limit uses alpha_s = 40 for an interior column, not 4.0.
 * Hand calculation (fcu=25 -> f'c=20 MPa, column 300x600, d=700 mm):
 *   b0 = 2*(300+600) + 4*700 = 4600 mm; beta = 2
 *   limits: 0.33*sqrt(20) = 1.4758
 *           0.17*(1+2/2)*sqrt(20) = 2.2808
 *           0.083*(2 + 40*700/4600)*sqrt(20) = 3.0015  (alpha_s=40)
 *   vc = min = 1.4758 MPa; phi*vc = 0.75*1.4758 = 1.10685 MPa
 *   The old alpha_s=4.0 gave 0.083*(2+4*700/4600)*sqrt(20) = 0.9682 -> phi*vc = 0.7262 MPa (-34%).
 *
 * Edge cases: the section stops at a footing edge nearer than d/2 to the column face, and alpha_s follows the edges that cut it.
 * Shared inputs for the four cases below: fcu 30 (f'c = 24, sqrt = 4.8990), square column 400x400, d = 500, so d/2 = 250,
 * Pu = 1000 kN, qu = 0 (no soil deduction, which isolates the geometry). Limits with beta = 1:
 *   (a) 0.33*4.8990 = 1.6167   (b) 0.17*(1+2/1)*4.8990 = 2.4985   (c) 0.083*(2 + alpha_s*d/bo)*4.8990
 */
class SBCFootingPunchingAlphaSTest {
    private val footing = SBCFooting()

    @Test
    fun punchingAlphaSIs40ForInteriorColumn() {
        val r = footing.checkPunchingShear(25.0, 300.0, 600.0, 700.0, 1000.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.75 * 0.33 * sqrt(20.0), r.shearCapacity, 1e-4)
    }

    @Test
    fun `footing wide enough that d-2 reaches every edge keeps bo and alpha_s 40`() {
        // Plan 2450x2450: margin (2450-400)/2 = 1025 > 250 on both axes, so no edge cuts the section.
        // bo = 2*((400+250+250) + (400+250+250)) = 3600; vu = 1000e3/(3600*500) = 0.5556 MPa.
        // (c) = 0.083*(2+40*500/3600)*4.8990 = 3.0720, so (a) governs: phi*vc = 1.2125 MPa.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1000.0, 0.0, 2450.0, 2450.0)
        assertEquals(3600.0, r.criticalPerimeter, 1e-6)
        assertEquals(0.5556, r.appliedShear, 1e-4)
        assertEquals(1.2125, r.shearCapacity, 1e-4)
        assertTrue(r.isSafe)
    }

    @Test
    fun `one side nearer than d-2 stops the section at that edge`() {
        // Plan 800x2450: margin across = (800-400)/2 = 200 < 250, so both of those parallel edges cut the perimeter.
        // spanAcross = 400+250+200 = 850, spanAlong = 400+250+250 = 900; bo = 2*(850+900) - 900 = 2600.
        // alpha_s = 20 (two cut edges); (c) = 0.083*(2+20*500/2600)*4.8990 = 2.3771, so (a) still governs.
        // vu = 1000e3/(2600*500) = 0.7692 MPa.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1000.0, 0.0, 800.0, 2450.0)
        assertEquals(2600.0, r.criticalPerimeter, 1e-6)
        assertEquals(0.7692, r.appliedShear, 1e-4)
        assertEquals(1.2125, r.shearCapacity, 1e-4)
        assertTrue(r.isSafe)
    }

    @Test
    fun `edges nearer than d-2 on both axes leave one corner of the section`() {
        // Plan 800x800: margin 200 < 250 on both axes. spanX = spanY = 850; bo = 2*(850+850) - 850 - 850 = 1700.
        // alpha_s = 20; (c) = 0.083*(2+20*500/1700)*4.8990 = 3.6942, (a) 1.6167 governs -> phi*vc = 1.2125 MPa.
        // vu = 1500e3/(1700*500) = 1.7647 MPa > 1.2125, so the check fails and says so.
        val r = footing.checkPunchingInFooting(30.0, 400.0, 400.0, 500.0, 1500.0, 0.0, 800.0, 800.0)
        assertEquals(1700.0, r.criticalPerimeter, 1e-6)
        assertEquals(1.7647, r.appliedShear, 1e-4)
        assertFalse(r.isSafe)
        assertEquals(1, r.warnings.size)
    }

    @Test
    fun `alpha_s 40 and 20 differ where the third limit governs`() {
        // Column 2000x2000, d = 300 (d/2 = 150), f'c = 24. Limit (c) governs here, so alpha_s is visible in the capacity.
        // Plan 6000x6000: margin 2000 > 150, no cut. bo = 4*(2000+300) = 9200.
        //   (c) = 0.083*(2+40*300/9200)*4.8990 = 1.3436 -> phi*vc = 1.0077 MPa (alpha_s 20 would give 0.8089).
        val wide = footing.checkPunchingInFooting(30.0, 2000.0, 2000.0, 300.0, 1000.0, 0.0, 6000.0, 6000.0)
        assertEquals(9200.0, wide.criticalPerimeter, 1e-6)
        assertEquals(1.0077, wide.shearCapacity, 1e-4)

        // Plan 2200x6000: margin across 100 < 150 cuts both parallel edges. spanX = 2000+150+100 = 2250, spanY = 2300.
        //   bo = 2*(2250+2300) - 2300 = 6800; alpha_s 20: (c) = 0.083*(2+20*300/6800)*4.8990 = 1.1721 -> phi*vc = 0.8791.
        val narrow = footing.checkPunchingInFooting(30.0, 2000.0, 2000.0, 300.0, 1000.0, 0.0, 2200.0, 6000.0)
        assertEquals(6800.0, narrow.criticalPerimeter, 1e-6)
        assertEquals(0.8790, narrow.shearCapacity, 1e-4)
    }
}
