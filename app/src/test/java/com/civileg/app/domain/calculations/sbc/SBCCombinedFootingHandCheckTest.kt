package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC combined footing, hand case: P1u=1500, P2u=1000 kN, S=3.0m, cols 400x400,
 * depth 600, SBC=200 kPa, DEAD_ONLY (SBC factor 1.4; DEAD_LIVE is 1.55 since the load-combination fix, which would change the hand numbers), fcu=30 (f'c=24), fy=400.
 *   xR = 714.3*3000/1785.7 = 1200mm from col1; overhangs 350/350 -> L = 4300mm
 *   A req = 1785.7/200 = 8.93 m2 -> W = 2100mm; A = 9.03 m2; q = 197.75 kPa
 *   qu = 276.85 kPa, w = 581.4 kN/m; a1 = 0.95m, a2 = 3.95m
 *   M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2), d = 515mm:
 *     bottom (col1 face, x=0.75): +163.5 kNm -> 77.9 kNm/m -> min-governed:
 *       As,min = 0.0020*b*h = 1200 mm2/m (SBC 304-CR-18 Table 8.6.1.1 printed)
 *     top (zero-shear x=2.58): -509.6 kNm -> 242.7 kNm/m -> rho 0.00261 -> 1344.3 mm2/m
 *   one-way shear at d from col1 inner face: |V(1.665)| = 532.0 kN vs Vc 675.6 kN -> safe
 *   (before: moment q*(L/2)^2/8 = 160 kNm/m with NO statics, no top steel, one-way shear
 *    measured from midspan, and min steel typo 1.33*sqrt(f'c)/fy = 1.63% -> 8389 mm2/m)
 */
class SBCCombinedFootingHandCheckTest {
    private val r = SBCFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0,
        200.0, 600.0, LoadCombination.DEAD_ONLY, 400.0, 400.0, 400.0, 400.0)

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

    // Punching (SBC 304-CR-18 22.6.4.1 printed, Table 22.6.5.2 printed): qu = 2500/9.03 = 276.85 kPa, d = 515, b0 = 3660 mm
    //   col1: Vu = 1500 - 276.85*0.915^2 = 1268.2 kN -> vu = 1268.2e3/(3660*515) = 0.673 MPa
    //   col2: Vu = 1000 - 231.8 = 768.2 kN -> 0.408 MPa; phi*vc = 0.75*0.33*sqrt(24) = 1.2125 MPa
    // (before: 0.9*P in place of the net force gave 0.716 MPa for col1, with no statics behind the 0.9)
    @Test fun punchingUsesNetForce() {
        assertEquals(0.673, r.punchingShearCheck.appliedShear, 0.003)
        assertEquals(1.2125, r.punchingShearCheck.shearCapacity, 0.002)
    }

    // End column 2: the footing ends 350 mm from its centre, 150 mm from the face, less than d/2 = 257.5 mm, so the section stops at the edge
    // (22.6.4.1, printed): along = 400+257.5+150 = 807.5, across = 400+515 = 915, bo = 2*807.5+915 = 2530 mm, alpha_s = 30.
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

    // Geometry around d/2 = 257.5 (d = 515, qu = 276.85, 400x400 column), 22.6.4.1 printed. A cut edge removes its side of the perimeter
    // and the area inside the section is along*across; interior alpha_s 40, one cut edge 30; two or more cut edges are not assessed (assessed = false).
    // The unassessed reason is page copy and its wording is deliberately not pinned here: the rule is that the page states the check that did not run, not a verdict word. Only the clause it names is pinned.
    @Test fun sectionGeometryAroundHalfD() {
        val f = SBCFooting()
        // end overhang 300 >= d/2, width 2100: 4 sides, bo 3660, Vu 768.2 kN, 0.408 MPa
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 300.0, 2100.0).let {
            assertEquals(3660.0, it.criticalPerimeter, 0.01); assertEquals(0.408, it.appliedShear, 0.003)
        }
        // end overhang 200 < d/2: 3 sides, along 857.5, bo = 2*857.5+915 = 2630, Vu 782.8 kN, 0.578 MPa
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 200.0, 2100.0).let {
            assertEquals(2630.0, it.criticalPerimeter, 0.01); assertEquals(0.578, it.appliedShear, 0.003)
        }
        // width 800: both side margins 200 < d/2: no verified method -> assessed = false, reason given (neither PASS nor FAIL)
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 800.0).let {
            assertEquals(false, it.assessed)
            // A check that did not run is never a pass: isSafe is false here so a consumer that ignores `assessed` cannot print
            // a passing punching check for a section the engine refused to form.
            assertFalse(it.isSafe)
            val reason = it.notAssessedReason.orEmpty()
            assertTrue(reason.isNotBlank() && reason.contains("SBC 304 22.6.5.3"))
        }
        // end overhang 150 on that narrow strip: also unsupported
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 800.0).let {
            assertEquals(false, it.assessed)
            assertFalse(it.isSafe)
            // same reason as above: the wording is page copy, the clause number is the load-bearing part.
            assertTrue(it.notAssessedReason.orEmpty().contains("SBC 304 22.6.5.3"))
        }
        // width 915 (margin 257.5 = d/2): not cut, full section
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 915.0).let {
            assertEquals(3660.0, it.criticalPerimeter, 0.01); assertEquals(0.673, it.appliedShear, 0.003)
        }
    }

    // One cut edge at EACH end column is two separate supported cases (alpha_s 30 each), not a multiple cut on one column.
    // Multiple cuts on ONE column's own perimeter (both side edges, or end edge plus a side edge) are not assessed.
    @Test fun oneCutAtEachEndIsAssessedButMultipleCutsAtOneColumnIsNot() {
        val f = SBCFooting()
        val left = f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        val right = f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        listOf(left, right).forEach {
            assertEquals(true, it.assessed); assertEquals(2530.0, it.criticalPerimeter, 0.01); assertEquals(0.610, it.appliedShear, 0.003)
        }
        // end edge (150 < d/2) plus both side edges (margin 200 < d/2) on the same column: not assessed
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 800.0).let { assertEquals(false, it.assessed) }
        // both side edges only (end overhang 750 >= d/2): still two cut edges on one column, not assessed
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 750.0, 800.0).let { assertEquals(false, it.assessed) }
        // the hand case design has one cut at col 2 only and nothing unassessed
        assertEquals(emptyList<String>(), r.assessmentIncomplete)
    }

    // The declined branch is reachable from the page's own inputs, not only from the helper above: the width the bearing
    // check asks for can come out narrower than the column plus d. 400 kN at each of two 400x400 columns 3.0 m apart on
    // 300 kPa soil, 600 deep: working load 571.4 kN, xR 1.5 m, overhangs 350, L 3700 mm, A req 1.905 m2, and the width
    // ceil(1904762/3700/50)*50 = 550 mm (hand arithmetic from the engine's own expressions, not a run). d = 515, so each
    // column's side margins are 75 mm and its end overhang 150 mm, all under d/2: three cut edges, which 22.6.5.3 does not
    // cover, so the engine declines both columns.
    @Test fun aColumnTheEngineCannotCheckIsNotCountedInTheVerdict() {
        val n = SBCFooting().designCombinedFooting(30.0, 400.0, 400.0, 400.0, 3000.0, 300.0, 600.0,
            LoadCombination.DEAD_ONLY, 400.0, 400.0, 400.0, 400.0)
        assertEquals(550.0, n.requiredWidth, 0.1)
        // Declined, so neither a pass nor a fail: the check object says so in both fields.
        assertFalse(n.punchingShearCheck.assessed)
        assertFalse(n.punchingShearCheck.isSafe)
        // One reason per column travels with the result, and each names the clause.
        assertEquals(2, n.assessmentIncomplete.size)
        assertTrue(n.assessmentIncomplete.all { it.contains("SBC 304 22.6.5.3") })
    }
}
