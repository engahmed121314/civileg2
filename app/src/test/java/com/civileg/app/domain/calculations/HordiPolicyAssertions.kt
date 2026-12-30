package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/**
 * The SBC and ACI hordi pages do not certify a joist by the beam table. Table 9.3.1.1 is the BEAM table,
 * and neither SBC 304-CR 2018 nor ACI 318M-14 states a deemed-to-satisfy deflection table for joists, so
 * the engine computes the l/h ratio but does not count it as a code acceptance.
 *
 * A section that passes every check the engine performs therefore reads INCOMPLETE with the deflection
 * stated as the open item. It never reads SAFE, because that would certify on the strength of a check
 * the same page calls approximate, and it never reads FAIL, because nothing failed. That distinction is
 * the whole point of INCOMPLETE, and it lives here in one place so a change of policy shows up once.
 */
object HordiPolicyAssertions {

    /**
     * No fixture calls this any more: every case that used to is on the geometry-satisfying branch now and asserts
     * through [assertGeometryIsTheVerdict]. It is kept because it states the policy that still governs the 9.8.1.8
     * route - a member designed as slabs and beams on a table the code gives that member is not certified by it -
     * and because the fixtures that assert that route directly are easier to read against this sentence.
     */
    fun assertIncompleteNotCertified(r: SlabDesignResult, context: String) {
        assertFalse("$context: the page does not certify a joist by the beam table, so the verdict must " +
            "not read safe. Warnings: ${r.warnings}", r.isSafe)
        assertFalse("$context: no check failed, so assessedFailure must not be true. Warnings: ${r.warnings}",
            r.assessedFailure == true)
        val v = HordiVerdict.classify(r)
        assertEquals("$context: an unassessed deflection is INCOMPLETE, not FAIL and not COMPLETE. " +
            "reasons: ${v.failReasons} needed: ${v.inputsNeeded}", HordiVerdict.Kind.INCOMPLETE, v.kind)
        assertTrue("$context: the open item must be the deflection, stated as not a code acceptance. " +
            "needed: ${v.inputsNeeded}", v.inputsNeeded.any { it.contains("not a code acceptance") })
    }

    /**
     * The verdict for a joist whose geometry satisfies 9.8.1.2 to 9.8.1.4 - the case that replaced
     * [assertIncompleteNotCertified] on those fixtures.
     *
     * That helper asserted the page must not read safe, and it was right while the deflection verdict was Table
     * 9.3.1.1 applied to a joist: a borrowed table is an acceptance the code withholds, so the page could not certify
     * on it. 9.8 prints no span/depth table for a joist at all, so the geometry is the verdict, and what the page owes
     * is the three clauses it checked. What it must not state is an l/h limit, an APPROXIMATE wording, or a borrowed
     * acceptance - and it must not report a failed check, because nothing failed.
     *
     * The assertion this replaced, kept because it says what these fixtures used to encode:
     *     assertFalse("$context: the page does not certify a joist by the beam table, so the verdict must not read
     *     safe. Warnings: ${r.warnings}", r.isSafe)
     */
    fun assertGeometryIsTheVerdict(r: SlabDesignResult, context: String) {
        assertFalse("$context: no check failed, so assessedFailure must not be true. Warnings: ${r.warnings}",
            r.assessedFailure == true)
        val v = HordiVerdict.classify(r)
        assertFalse("$context: nothing failed, so the verdict cannot be FAIL. reasons: ${v.failReasons}",
            v.kind == HordiVerdict.Kind.FAIL)
        val note = (r.codeNotes + r.warnings).firstOrNull { it.contains("9.8.1.2") }
        assertTrue("$context: the deflection note must state the 9.8 geometry it was decided on, and none does. " +
            "notes: ${r.codeNotes}", note != null)
        val n = note!!
        assertTrue("$context: the note names 9.8.1.3 as well as 9.8.1.2: $n", n.contains("9.8.1.3"))
        assertTrue("$context: the note names 9.8.1.4 as well: $n", n.contains("9.8.1.4"))
        // "l/h =" and not "l/h": the sentence says in words that it states no l/h limit, so the bare token is
        // present in the very sentence that gives no verdict. What must be absent is a ratio - the token followed
        // by an equals sign and a number.
        assertFalse("$context: 9.8 gives a joist no span/depth limit, so the note states no ratio: $n",
            n.contains("l/h ="))
        assertFalse("$context: nothing is borrowed from another member, so nothing is approximate: $n",
            n.contains("APPROXIMATE", ignoreCase = true))
    }
}
