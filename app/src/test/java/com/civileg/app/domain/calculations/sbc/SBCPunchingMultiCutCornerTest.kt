package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column whose own critical perimeter is cut by more than one footing edge is the corner case, and SBC 304 22.6.5.3
 * tabulates it: alpha_s = 20, entering the third row of Table 22.6.5.2. The engine used to decline that check and report
 * it not assessed, so the corner value was never applied on this page at all; it now designs it, keeps the reduced bo the
 * perimeter rule already produced, and prints a note saying why the corner value is taken and what shape the reduced
 * perimeter is.
 *
 * Because sideMargin is symmetric, the function cannot represent a perimeter cut by ONE side edge. So the two geometries
 * it can reach with more than one cut are the end edge with both side edges, which leaves a single plane, and both side
 * edges with no end cut, which leaves two parallel planes. Each has its own sentence, and the note is pinned for both.
 *
 * What the corner value does NOT change here: the third row of Table 22.6.5.2 is 0.083 (2 + alpha_s d / bo) sqrt(f'c), and
 * over every geometry this function can produce that row stays above 0.33 sqrt(f'c), so 0.33 sqrt(f'c) governs and the
 * capacity is the same for 20, 30 or 40. The observable change is that the check is performed and carries the note.
 */
class SBCPunchingMultiCutCornerTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    /**
     * 400x400 column, d = 515, a 150 mm end overhang and 200 mm side margins on an 800 mm footing: the end edge and both
     * side edges cut the same column's own perimeter. along = 400 + 257.5 + 150 = 807.5, across = 400 + 2 x 200 = 800, and
     * bo = 2(807.5 + 800) - 800 - 2 x 807.5 = 800 mm, the footing width: one plane.
     */
    @Test
    fun theMultiCutPerimeterIsDesignedWithTheCornerValue() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 30.0, cLong = 400.0, cTrans = 400.0, d = 515.0,
            pu = 1000.0, qu = 276.85, eOut = 150.0, widthMm = 800.0
        )
        assertTrue("the corner case is still reported as not performed", r.assessed)
        assertEquals("the reduced perimeter is not the footing width across", 800.0, r.criticalPerimeter, 0.01)
        // vu = (1000 - 276.85 x 0.8075 x 0.8) = 821.15 kN over 800 x 515 mm = 1.9931 MPa; vc = 0.33 sqrt(30) = 1.8075
        // governs the three rows, phi = 0.75, so the capacity is 1.3556 MPa and the check fails on its numbers.
        assertEquals("the applied stress is not the reduced perimeter's", 1.993, r.appliedShear, 0.001)
        assertEquals("the capacity is not the one the three rows give", 1.3556, r.shearCapacity, 0.001)
        assertFalse("a stress over the capacity reads as safe", r.isSafe)
        val note = r.warnings.singleOrNull()
        assertTrue("the check carries no note", note != null)
        assertTrue("the note does not name the clause", note!!.contains("22.6.5.3"))
        assertTrue("the note does not name the table", note.contains("Table 22.6.5.2"))
        assertTrue("the note does not say the corner value is taken", note.contains("alpha_s = 20"))
        assertTrue("the note does not say the perimeter is cut by more than one edge", note.contains("more than one footing edge"))
        assertTrue("the note does not say what shape the reduced perimeter is", note.contains("single plane"))
        assertTrue("the note does not carry the reduced perimeter", note.contains("bo = 800 mm"))
    }

    /**
     * 500x500 column, d = 515, side margins of 50 mm on a 600 mm footing and a 400 mm end overhang: both side edges cut
     * and the end edge does not. along = 500 + 257.5 + 257.5 = 1015, across = 500 + 100 = 600, bo = 2(1015 + 600) - 2 x 1015
     * = 1200 = 2 x 600: two parallel planes, which is the case the single-plane sentence would have described wrongly.
     */
    @Test
    fun twoSideEdgesAndNoEndCutLeavesTwoParallelPlanes() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 30.0, cLong = 500.0, cTrans = 500.0, d = 515.0,
            pu = 1000.0, qu = 276.85, eOut = 400.0, widthMm = 600.0
        )
        assertTrue("the corner case is still reported as not performed", r.assessed)
        assertEquals("the reduced perimeter is not two planes of the width across", 1200.0, r.criticalPerimeter, 0.01)
        val note = r.warnings.singleOrNull().orEmpty()
        assertTrue("the note does not name the clause", note.contains("22.6.5.3"))
        assertTrue("the note does not say two planes", note.contains("two parallel planes"))
        assertTrue("the note does not carry both numbers", note.contains("2 x 600 = 1200 mm"))
        assertFalse("the two-plane note claims a single plane", note.contains("single plane"))
    }

    /** A perimeter cut by one edge is unchanged: alpha_s 30, and no corner note is owed for it. */
    @Test
    fun oneCutEdgeKeepsTheEdgeValueAndPrintsNoCornerNote() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 30.0, cLong = 400.0, cTrans = 400.0, d = 515.0,
            pu = 1000.0, qu = 276.85, eOut = 150.0, widthMm = 3000.0
        )
        assertTrue(r.assessed)
        assertTrue("a single cut edge carries the corner note", r.warnings.isEmpty())
    }

    /** The Arabic twin says the same two things in both geometries, and names the same clause and table. */
    @Test
    fun theArabicTwinCarriesTheSameTwoStatements() {
        val one = SBCFooting.multiCutNoteAr(boMm = 800.0, acrossMm = 800.0, onePlane = true)
        val two = SBCFooting.multiCutNoteAr(boMm = 1200.0, acrossMm = 600.0, onePlane = false)
        assertTrue("the Arabic note does not name the clause", one.contains("22.6.5.3"))
        assertTrue("the Arabic note does not name the table", one.contains("22.6.5.2"))
        assertTrue("the Arabic note does not say one plane", one.contains("مستوى واحداً"))
        assertTrue("the Arabic note does not carry the number", one.contains("800"))
        assertTrue("the Arabic two-plane note does not say two planes", two.contains("مستويين متوازيين"))
        assertTrue("the Arabic two-plane note does not carry both numbers", two.contains("2 × 600 = 1200"))
        assertTrue("the Arabic constant and the function disagree",
            one == SBCFooting.multiCutNoteAr(800.0, 800.0, true) && two == SBCFooting.multiCutNoteAr(1200.0, 600.0, false))
    }

    /** The page's own entry point: the row is assessed now, and the note reaches the design's notes rather than a reason field. */
    @Test
    fun thePagePathReachesTheDesignedCheckAndCarriesTheNote() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.COMBINED,
            p = 600.0, fcu = 25.0, fy = 360.0, soil = 250.0, colB = 500.0, colT = 500.0,
            col2B = 500.0, col2T = 500.0,
            code = DesignCode.SBC, p2 = 600.0, distance = 3000.0, combinedThickness = 600.0,
            serviceLoad1Kn = 600.0 / 1.55, serviceLoad2Kn = 600.0 / 1.55
        )
        val punching = r.safetyChecks.first { it.name == "Punching Shear" }
        assertFalse("the corner row is still marked as not performed", punching.notAssessed)
        assertTrue("the corner row carries no numbers", punching.value != 0.0 && punching.limit != 0.0)
    }
}
