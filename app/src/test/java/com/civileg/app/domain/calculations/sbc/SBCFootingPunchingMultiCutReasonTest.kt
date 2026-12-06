package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column whose critical perimeter is cut by more than one footing edge has no verified punching method (22.6.5.3 tabulates
 * interior and edge only). The check does not run, and the reason must say what is true of this design and what the engineer can
 * change, not carry a label about the app's own bookkeeping.
 *
 * Input is chosen so BOTH cuts fire: d = 415 mm gives d/2 = 207.5 mm.
 *   end edge: eOut = 100 mm < 207.5 mm, so endCut
 *   side edge: footing width 500 mm, column cTrans 400 mm, sideMargin = (500 - 400)/2 = 50 mm < 207.5 mm, so sideCut
 *   cuts = 1 (end) + 2 (sides) = 3, which is >= 2, the unverified case.
 */
class SBCFootingPunchingMultiCutReasonTest {
    @Test
    fun endPlusSideCutIsNotRunAndTheReasonStatesTheGeometry() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 25.0, cLong = 400.0, cTrans = 400.0, d = 415.0, pu = 1000.0, qu = 300.0, eOut = 100.0, widthMm = 500.0
        )
        assertFalse("row: punching at a column cut by an end edge and a side edge does not run", r.assessed)
        assertEquals("row: no capacity may sit against a limit of 0.0", 0.0, r.shearCapacity, 0.0)
        val reason = r.notAssessedReason
        assertNotNull(reason)
        assertTrue("row: reason names the cause (critical perimeter cut by more than one footing edge)",
            reason!!.contains("critical perimeter is cut by more than one footing edge"))
        assertTrue("row: reason says what the engineer can change", reason.contains("Increase the footing width or length, or move the column"))
        assertFalse("row: the reason is a fact, not the banned label", reason.contains("not assessed", ignoreCase = true))
    }
}
