package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two states of the joist check, and the one that is not a check at all.
 *
 * A joist that satisfies SBC 304 9.8.1.2 to 9.8.1.4 is reported against those geometry limits; 9.8 prints no
 * span/depth table for this member, so the page states no l/h verdict. A joist that fails one of them is sent by
 * 9.8.1.8 to be designed as slabs and beams, and there Table 9.3.1.1 is the right table for the member it becomes.
 * Undeclared inputs remain unevaluated.
 */
class HordiDeemedSeparationTest {
    private val ss = SlabSupportCondition.SIMPLY_SUPPORTED
    private val ok = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    @Test fun undeclaredInputsAreNotEvaluated() {
        val r = HordiDeemedToSatisfy.sbc(4000.0, 250.0, 420.0, SlabSupportCondition.UNSPECIFIED, DeflectionLoadingApplicability.UNDECLARED, 150.0, 450.0)
        assertFalse(r.evaluated)
    }

    @Test fun aJoistThatSatisfiesTheGeometryIsReportedAgainstTheGeometryAndGetsNoSpanDepthVerdict() {
        // rib width 150 >= 100 (9.8.1.2); depth 300 <= 3.5 x 150 = 525 (9.8.1.3); clear spacing 450 <= 750 (9.8.1.4).
        val r = HordiDeemedToSatisfy.sbc(9000.0, 300.0, 420.0, ss, ok, 150.0, 450.0)
        assertTrue("the geometry was evaluated", r.evaluated)
        assertFalse("a passing geometry is NOT a serviceability acceptance: the code requires a calculated deflection this page does not make, so the check cannot be assessed.", r.assessed)
        assertFalse("and it cannot be reported as safe either: ${r.summary}", r.safe)
        assertTrue("the summary says the deflection is not assessed: ${r.summary}", r.summary.contains("NOT assessed"))
        assertTrue("the summary names the clauses the deflection owes: ${r.summary}",
            r.summary.contains("24.2.1") && r.summary.contains("24.2.2"))
        assertEquals("the open check is named on the result, so a caller can tell incomplete from failed.",
            "deflection (SBC 304 24.2.1, 24.2.2)", r.openItem)
        assertFalse("nothing failed on this member, so it is not a failure: ${r.summary}", r.failed)
        assertTrue("the summary names the three clauses it checked: ${r.summary}",
            r.summary.contains("9.8.1.2") && r.summary.contains("9.8.1.3") && r.summary.contains("9.8.1.4"))
        // "l/h =" and not "l/h": the sentence says in words that it states no l/h limit, so the bare token is in
        // the very sentence that gives no verdict. What must be absent is a ratio.
        assertFalse("no span/depth verdict is given for a member 9.8 gives no table to: ${r.summary}",
            r.summary.contains("l/h ="))
        assertFalse("the approximate wording is gone, because nothing is being borrowed: ${r.summary}",
            r.summary.contains("APPROXIMATE", ignoreCase = true))
        assertFalse("nothing here is an acceptance the code gives: ${r.summaryAr}", r.summaryAr.contains("اعتماد"))
    }

    @Test fun aJoistThatFailsTheGeometryIsRoutedByTheClauseAndGetsTheTableThere() {
        // clear spacing 800 > 750 fails 9.8.1.4, so 9.8.1.8 sends the member to slabs and beams.
        val r = HordiDeemedToSatisfy.sbc(9000.0, 150.0, 420.0, ss, ok, 150.0, 800.0)
        assertTrue("the routed check was evaluated", r.evaluated)
        assertFalse("l/h = 60 fails the table on the route", r.safe)
        assertTrue("the summary says which geometry limit failed: ${r.summary}", r.summary.contains("9.8.1.4"))
        assertTrue("the summary names 9.8.1.8 as the route: ${r.summary}", r.summary.contains("9.8.1.8"))
        assertTrue("the summary says the member is designed as slabs and beams there: ${r.summary}",
            r.summary.contains("slabs and beams"))
        assertTrue("the summary gives the l/h verdict the route earns: ${r.summary}", r.summary.contains("l/h"))
        assertFalse("the approximate wording is gone: ${r.summary}", r.summary.contains("APPROXIMATE", ignoreCase = true))
        assertTrue("the routed joist's ratio was formed and missed, so this one IS a real failure: ${r.summary}", r.failed)
        assertNull("nothing is left open on the routed check: the table was applied and its ratio met or missed.", r.openItem)
        assertFalse("nothing here is an acceptance the code gives: ${r.summaryAr}", r.summaryAr.contains("اعتماد"))
    }
}
