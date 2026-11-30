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
}
