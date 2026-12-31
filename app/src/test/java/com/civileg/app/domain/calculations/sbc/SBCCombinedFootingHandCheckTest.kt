package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC combined footing, hand case: P1u=1500, P2u=1000 kN, S=3.0m, cols 400x400,
 * depth 600, SBC=200 kPa, DEAD_ONLY (SBC factor 1.4; DEAD_LIVE is 1.55 since the load-combination fix, which would change the hand numbers), fcu=30 (f'c = 30, the strength entered and used as entered), fy=400.
 *   xR = 714.3*3000/1785.7 = 1200mm from col1; overhangs 350/350 -> L = 4300mm
 *   A req = 1785.7/200 = 8.93 m2 -> W = 2100mm; A = 9.03 m2; q = 197.75 kPa
 *   qu = 276.85 kPa, w = 581.4 kN/m; a1 = 0.95m, a2 = 3.95m
 *   M(x) = w*x^2/2 - P1*(x-a1) - P2*(x-a2), d = 517mm = 600 - 75 - 8: the design places a Dia 16 (the transverse
 *   strip under column 1 governs the bar depth), so the second pass runs on half of it. The first pass assumed the
 *   10 mm half of a Dia 20; before the two passes the whole design was reported at that 515 mm, whatever it placed.
 *   Every number below follows the 517 mm depth, and a change of bar moves it:
 *     bottom (col1 face, x=0.75): +163.5 kNm -> 77.9 kNm/m -> min-governed:
 *       As,min = 0.0020*b*h = 1200 mm2/m (SBC 304-CR-18 Table 8.6.1.1 printed)
 *     top (zero-shear x=2.58): -509.6 kNm -> 242.7 kNm/m -> Rn = 242.7e6/(0.9*1000*515^2) = 1.0168 MPa
 *       rho = (0.85*30/400)*(1-sqrt(1-2*1.00955/25.5)) = 0.0025764 -> 1331.2 mm2/m (Rn on d = 517)
 *       (before the strength basis was stated, f'c = 24 gave rho 0.0026087 -> 1344.3 mm2/m)
 *   one-way shear at d from col1 inner face: |V(1.667)| = 530.8 kN vs Vc = 0.75*0.17*sqrt(30)*2100*517/1000 = 758.2 kN -> safe
 *   (before: moment q*(L/2)^2/8 = 160 kNm/m with NO statics, no top steel, one-way shear
 *    measured from midspan, and min steel typo 1.33*sqrt(f'c)/fy = 1.63% -> 8389 mm2/m)
 */
class SBCCombinedFootingHandCheckTest {
    private val r = SBCFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0,
        200.0, 600.0, LoadCombination.DEAD_ONLY, 400.0, 400.0, 400.0, 400.0, (1500.0) / 1.4, (1000.0) / 1.4)

    @Test fun geometryAndPressure() {
        assertEquals(4300.0, r.requiredLength, 0.1)
        assertEquals(2100.0, r.requiredWidth, 0.1)
        assertEquals(197.75, r.soilPressure, 0.05)
    }

    @Test fun bottomAndTopSteel() {
        assertEquals(1200.0, r.reinforcement.astRequired, 0.5)
        assertEquals(1331.75, r.topReinforcement!!.astRequired, 2.0)
        assertTrue(r.reinforcement.astProvided >= r.reinforcement.astRequired)
        assertTrue(r.topReinforcement!!.astProvided >= r.topReinforcement!!.astRequired)
        assertTrue(r.isSafe)
    }

    // Punching (SBC 304-CR-18 22.6.4.1 printed, Table 22.6.5.2 printed): qu = 2500/9.03 = 276.85 kPa, d = 517, b0 = 3668 mm
    //   col1: Vu = 1500 - 276.85*0.917^2 = 1267.2 kN -> vu = 1267.2e3/(3668*517) = 0.668 MPa
    //   col2: Vu = 1000 - 231.8 = 768.2 kN -> 0.408 MPa; phi*vc = 0.75*0.33*sqrt(30) = 1.3556 MPa
    // (before: 0.9*P in place of the net force gave 0.716 MPa for col1, with no statics behind the 0.9)
    @Test fun punchingUsesNetForce() {
        assertEquals(0.668, r.punchingShearCheck.appliedShear, 0.003)
        assertEquals(1.3556, r.punchingShearCheck.shearCapacity, 0.002)
    }

    // End column 2: the footing ends 350 mm from its centre, 150 mm from the face, less than d/2 = 257.5 mm, so the section stops at the edge
    // (22.6.4.1, printed): along = 400+257.5+150 = 807.5, across = 400+515 = 915, bo = 2*807.5+915 = 2530 mm, alpha_s = 30.
    //   Vu = 1000 - 276.85*0.8075*0.915 = 795.4 kN -> vu = 795.4e3/(2530*515) = 0.610 MPa (interior assumption gave 0.408)
    //   vc term (c) = 0.083*(2+30*515/2530)*5.477 = 3.69 > 1.807, so phi*vc = 1.3556 MPa
    @Test fun endColumnPunchingStopsAtFootingEdge() {
        val c = SBCFooting().checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        assertEquals(2530.0, c.criticalPerimeter, 0.01)
        assertEquals(0.610, c.appliedShear, 0.003)
        assertEquals(1.3556, c.shearCapacity, 0.002)
        // overhang >= d/2 gives the full 4-sided section
        val full = SBCFooting().checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 2100.0)
        assertEquals(3660.0, full.criticalPerimeter, 0.01)
        assertEquals(0.673, full.appliedShear, 0.003)
    }

    // Geometry around d/2 = 257.5 (d = 515, qu = 276.85, 400x400 column), 22.6.4.1 printed. A cut edge removes its side of the perimeter
    // and the area inside the section is along*across; interior alpha_s 40, one cut edge 30, and since 31 Dec a perimeter cut by more
    // than one footing edge is the corner case - alpha_s 20, 22.6.5.3 - and is assessed rather than declined.
    // The two multi-cut geometries are NOT the same shape and the note says which one it took: the end edge with both side edges
    // leaves one plane at the footing width, both side edges with no end cut leave two parallel planes at twice the width. Both are
    // pinned below, because a single-shape assertion would have passed while the other shape printed a false sentence.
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
        // width 800, end overhang 750 >= d/2 so the end edge does not cut: both side margins 200 < d/2 cut, which is the
        // two-plane geometry - bo = 2 x across = 2 x 800 = 1600, alpha_s 20, assessed.
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 800.0).let {
            assertEquals("both side edges cut is assessed, not declined", true, it.assessed)
            assertEquals("two parallel planes at twice the width", 1600.0, it.criticalPerimeter, 0.01)
            val note = it.warnings.joinToString(" ")
            assertTrue("the note names the clause it takes the corner value from: $note", note.contains("22.6.5.3"))
            assertTrue("and the shape this geometry leaves: $note", note.contains("two parallel planes"))
        }
        // end overhang 150 < d/2 on that narrow strip: the end edge and both side edges cut, which is the one-plane
        // geometry - bo = across = 800, alpha_s 20, assessed.
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 800.0).let {
            assertEquals("the end edge with both side edges is assessed, not declined", true, it.assessed)
            assertEquals("one plane at the footing width", 800.0, it.criticalPerimeter, 0.01)
            val note = it.warnings.joinToString(" ")
            assertTrue("the note names the clause it takes the corner value from: $note", note.contains("22.6.5.3"))
            assertTrue("and the shape this geometry leaves: $note", note.contains("single plane"))
        }
        // width 915 (margin 257.5 = d/2): not cut, full section
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1500.0, 276.85, 750.0, 915.0).let {
            assertEquals(3660.0, it.criticalPerimeter, 0.01); assertEquals(0.673, it.appliedShear, 0.003)
        }
    }

    // One cut edge at EACH end column is two separate supported cases (alpha_s 30 each), not a multiple cut on one column.
    // Multiple cuts on ONE column's own perimeter are the corner case (alpha_s 20) and are assessed, in one of two shapes -
    // so this test now pins the shape each geometry takes instead of pinning that neither is assessed.
    @Test fun oneCutAtEachEndIsOneShapeAndBothSideEdgesIsAnother() {
        val f = SBCFooting()
        val left = f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        val right = f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 2100.0)
        listOf(left, right).forEach {
            assertEquals(true, it.assessed); assertEquals(2530.0, it.criticalPerimeter, 0.01); assertEquals(0.610, it.appliedShear, 0.003)
        }
        // end edge (150 < d/2) plus both side edges (margin 200 < d/2) on the same column: one plane at the width
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 150.0, 800.0).let {
            assertEquals(true, it.assessed); assertEquals(800.0, it.criticalPerimeter, 0.01)
            assertTrue(it.warnings.joinToString(" ").contains("single plane"))
        }
        // both side edges only (end overhang 750 >= d/2): two parallel planes at twice the width
        f.checkPunchingAtFootingEnd(30.0, 400.0, 400.0, 515.0, 1000.0, 276.85, 750.0, 800.0).let {
            assertEquals(true, it.assessed); assertEquals(1600.0, it.criticalPerimeter, 0.01)
            assertTrue(it.warnings.joinToString(" ").contains("two parallel planes"))
        }
        // the hand case design has one cut at col 2 only and nothing unassessed
        assertEquals(emptyList<String>(), r.assessmentIncomplete)
    }
}
