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

    fun assertIncompleteNotCertified(r: SlabDesignResult, context: String) {
        // The flag answers "did every check that ran pass", not "is this certified": it no longer carries
        // the deflection. What must stay false is acceptance, and the verdict below is what says so.
        assertFalse("$context: the page does not certify a joist by the beam table, so the result must " +
            "not be accepted. Warnings: ${r.warnings}", r.engineeringAcceptance)
        assertFalse("$context: no check failed, so assessedFailure must not be true. Warnings: ${r.warnings}",
            r.assessedFailure == true)
        val v = HordiVerdict.classify(r)
        assertEquals("$context: an unassessed deflection is INCOMPLETE, not FAIL and not COMPLETE. " +
            "reasons: ${v.failReasons} needed: ${v.inputsNeeded}", HordiVerdict.Kind.INCOMPLETE, v.kind)
        assertTrue("$context: the open item must be the deflection, stated as not a code acceptance. " +
            "needed: ${v.inputsNeeded}", v.inputsNeeded.any { it.contains("not a code acceptance") })
    }
}
