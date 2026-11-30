package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC combined footing, hand case: P1u=1500, P2u=1000 kN, S=3.0m, cols 400x400,
 * depth 600, SBC=200 kPa, DEAD_LIVE (SBC factor 1.4), fcu=30 (f'c=24), fy=400.
 *   xR = 714.3*3000/1785.7 = 1200mm from col1; overhangs 350/350 -> L = 4300mm
 *   A req = 1785.7/200 = 8.93 m2 -> W = 2100mm; A = 9.03 m2; q = 197.75 kPa
 *   qu = 276.85 kPa, w = 581.4 kN/m; a1 = 0.95m, a2 = 3.95m
 *   M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2), d = 515mm:
 *     bottom (col1 face, x=0.75): +163.5 kNm -> 77.9 kNm/m -> min-governed:
 *       As,min = 0.0020*b*h = 1200 mm2/m (SBC 304-CR-18 Table 8.6.1.1 printed p.61)
 *     top (zero-shear x=2.58): -509.6 kNm -> 242.7 kNm/m -> rho 0.00261 -> 1344.3 mm2/m
 *   one-way shear at d from col1 inner face: |V(1.665)| = 532.0 kN vs Vc 675.6 kN -> safe
 *   (before: moment q*(L/2)^2/8 = 160 kNm/m with NO statics, no top steel, one-way shear
 *    measured from midspan, and min steel typo 1.33*sqrt(f'c)/fy = 1.63% -> 8389 mm2/m)
 */
class SBCCombinedFootingHandCheckTest {
    private val r = SBCFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0,
        200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0)

    @Test fun geometryAndPressure() {
        assertEquals(4300.0, r.requiredLength, 0.1)
        assertEquals(2100.0, r.requiredWidth, 0.1)
        assertEquals(197.75, r.soilPressure, 0.05)
    }

    @Test fun bottomAndTopSteel() {
        assertEquals(1200.0, r.reinforcement.astRequired, 0.5)
        assertEquals(1344.3, r.topReinforcement!!.astRequired, 2.0)
        assertTrue(r.reinforcement.astProvided >= r.reinforcement.astRequired)
        assertTrue(r.topReinforcement!!.astProvided >= r.topReinforcement!!.astRequired)
        assertTrue(r.isSafe)
    }

    // Punching (SBC 304-CR-18 22.6.4.1 printed p.177, Table 22.6.5.2 printed p.183): qu = 2500/9.03 = 276.85 kPa, d = 515, b0 = 3660 mm
    //   col1: Vu = 1500 - 276.85*0.915^2 = 1268.2 kN -> vu = 1268.2e3/(3660*515) = 0.673 MPa
    //   col2: Vu = 1000 - 231.8 = 768.2 kN -> 0.408 MPa; phi*vc = 0.75*0.33*sqrt(24) = 1.2125 MPa
    // (before: 0.9*P in place of the net force gave 0.716 MPa for col1, with no statics behind the 0.9)
    @Test fun punchingUsesNetForce() {
        assertEquals(0.673, r.punchingShearCheck.appliedShear, 0.003)
        assertEquals(1.2125, r.punchingShearCheck.shearCapacity, 0.002)
    }

    // End column 2: the footing ends 350 mm from its centre, 150 mm from the face, less than d/2 = 257.5 mm, so the section stops at the edge
    // (22.6.4.1, printed p.177): along = 400+257.5+150 = 807.5, across = 400+515 = 915, bo = 2*807.5+915 = 2530 mm, alpha_s = 30.
    //   Vu = 1000 - 276.85*0.8075*0.915 = 795.4 kN -> vu = 795.4e3/(2530*515) = 0.610 MPa (interior assumption gave 0.408)
    //   vc term (c) = 0.083*(2+30*515/2530)*4.899 = 3.30 > 1.617, so phi*vc = 1.2125 MPa
    @Test fun endColumnPunchingStopsAtFootingEdge() {
        val c = SBCFooting().checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        assertEquals(2530.0, c.criticalPerimeter, 0.01)
        assertEquals(0.610, c.appliedShear, 0.003)
        assertEquals(1.2125, c.shearCapacity, 0.002)
        // overhang >= d/2 gives the full 4-sided section
        val full = SBCFooting().checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 2100.0)
        assertEquals(3660.0, full.criticalPerimeter, 0.01)
        assertEquals(0.673, full.appliedShear, 0.003)
    }
}
