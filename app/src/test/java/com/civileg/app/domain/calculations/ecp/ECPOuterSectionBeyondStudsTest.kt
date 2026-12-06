package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.assessment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-3 item 3-b: with shear reinforcement the critical section is also checked d/2 beyond the end
 * of the reinforced zone (Fig 4-14). The engine used to declare it NOT ASSESSED while sizing the stud rows against
 * exactly that outline; now it computes it from its own stud layout and states the row.
 *
 * Hand numbers, my own arithmetic on the clause outline and the page input. Default panel 6.0 x 7.5 m, h = 250,
 * 400 x 400 column, fcu 30, cover 25, phi12 assumed: d = 250 - 25 - 6 = 219 mm, lambda = min(1, (1000/219)^0.25) = 1,
 * sqrt(fcu/1.5) = 4.4721 MPa.
 *   Studs from the engine's own design: s = floor(d/2/5) x 5 = 105 mm, rows = 2 (the smallest that resists on
 *   concrete alone at the outer outline), so the arm La = 2 x 105 = 210 mm.
 *   Vx = Vy = 400/2 + 210 + 219/2 = 200 + 210 + 109.5 = 519.5 mm.
 *   bo = 4 sqrt(Vx^2 + Vy^2) = 4 x 519.5 x sqrt(2) = 2938.7 mm; the outline is a diamond, so its area is
 *   2 Vx Vy = 539,760 mm2 = 0.5398 m2.
 *   wu = 1.4 x (25 x 0.25 + 2) + 1.6 x 3 = 16.35 kN/m2, so the factored load inside the outline is 16.35 x 0.5398
 *   = 8.83 kN. Q = 16.35 x 6.0 x 7.5 = 735.75 kN and beta = 1.15, so Vu = (735.75 - 8.83) x 1.15 = 836.0 kN.
 *   qcup at this outline = min(0.8 (4 x 219/2938.7 + 0.2) 4.4721 = 1.782; 0.316 (0.5 + 1) 4.4721 = 2.120;
 *   0.316 x 4.4721 = 1.413; 1.70) = 1.413 MPa, so Vc = 1.413 x 2938.7 x 219 / 1000 = 909.5 kN. 836.0 < 909.5: passes.
 */
class ECPOuterSectionBeyondStudsTest {

    private fun outer(
        q: Double = 735.75, wu: Double = 16.35, beta: Double = 1.15,
        d: Double = 219.0, s: Double = 105.0, rows: Int = 2, col: Double = 400.0
    ) = ECPFlatSlab().outerSectionBeyondStuds(
        columnLoad = q, wu = wu, beta = beta, d = d, studSpacing = s, rows = rows,
        columnWidth = col, columnDepth = col,
        lambdaS = 1.0, rootF = Math.sqrt(20.0), aSide = col, bSide = col
    )

    @Test
    fun `the outer section is the diamond the stud rows were sized against`() {
        val r = outer()
        assertEquals(210.0, r.armLa, 0.5)
        assertEquals(519.5, r.vx, 0.5)
        assertEquals(519.5, r.vy, 0.5)
        assertEquals(2938.7, r.bo, 2938.7 * 0.002)
        assertEquals(0.5398, r.areaInsideM2, 0.5398 * 0.002)
    }

    @Test
    fun `the demand is the column load less what sits inside the outline, and the capacity is concrete alone`() {
        val r = outer()
        assertEquals(8.83, r.loadInside, 8.83 * 0.01)
        assertEquals(836.0, r.vu, 836.0 * 0.002)
        assertEquals(1.413, r.qcup, 1.413 * 0.005)
        assertEquals(909.5, r.vc, 909.5 * 0.002)
        assertTrue(r.passes)
    }

    @Test
    fun `the row can fail - a load the stud zone cannot carry at that outline`() {
        // Same geometry, four times the column load: Vu 3344 kN against Vc 909.5 kN.
        val r = outer(q = 2943.0)
        assertFalse(r.passes)
        assertTrue("Vu ${r.vu} must exceed Vc ${r.vc}", r.vu > r.vc)
    }

    @Test
    fun `the default flat slab states the row, and the page stays incomplete on an unread perimeter`() {
        val res = ECPFlatSlab().design(FlatSlabInput())
        val row = res.safetyChecks.firstOrNull { it.name.contains("4-2-2-3 item 3-b") }
            ?: error("the outer section must be a stated row: ${res.safetyChecks.map { it.name }}")
        assertEquals(836.0, row.calculated, 836.0 * 0.01)
        assertEquals(909.5, row.limit, 909.5 * 0.01)
        assertTrue(row.passed)
        // The row is computed, but its perimeter is this engine's own construction from Fig 4-14 and has not been
        // checked against the printed figure. The numbers are stated; the verdict is not SAFE on them.
        val reason = requireNotNull(res.notAssessedReason) {
            "the design must stay INCOMPLETE while the outer perimeter is unchecked"
        }
        assertTrue("the reason must name the unchecked perimeter: $reason", reason.contains("perimeter"))
        assertTrue("the reason must name the printed figure: $reason", reason.contains("printed"))
        // The state is the result's own, read off the reason rather than chosen: INCOMPLETE, never COMPLETE or FAIL.
        assertEquals(com.civileg.app.domain.FlatSlabState.INCOMPLETE, res.assessment)
        assertFalse(res.isSafe)
        // And the row itself says where its perimeter came from, next to the numbers.
        val note = requireNotNull(res.codeNotes.firstOrNull { it.contains("item 3-b") }) {
            "the section must carry its arithmetic in the notes"
        }
        assertTrue("the note must state the perimeter is unchecked: $note", note.contains("not yet checked against the printed figure"))
    }
}
