package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.SlabDesignResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/**
 * The SBC and ACI hordi pages certify a rib's deflection by the depth table. A rib is a nonprestressed
 * beam under Chapter 9: joist construction is defined inside that chapter (9.8.1.1), 9.8.1.8 sends a
 * joist that is outside the 9.8.1 limits to "slab-and-beam design", and nothing in 9.8 exempts a joist
 * from 9.3.1.1, whose own scope condition (no construction likely to be damaged by large deflections) is
 * the loading declaration the page already collects. So Table 9.3.1.1 applies to the rib as it applies
 * to any beam, and the ratio the engine computes is a code acceptance.
 *
 * A section that passes every check the engine performs therefore reads SAFE and COMPLETE. The policy
 * lives here in one place so a change of reading shows up once.
 */
object HordiPolicyAssertions {

    fun assertCertified(r: SlabDesignResult, context: String) {
        assertTrue("$context: every check the engine performs passes, so the page must read safe. " +
            "Warnings: ${r.warnings}", r.isSafe)
        assertFalse("$context: no check failed, so assessedFailure must not be true. Warnings: ${r.warnings}",
            r.assessedFailure == true)
        assertTrue("$context: the l/h ratio is a code acceptance under 9.3.1.1, so serviceability " +
            "must be assessed and accepted. Warnings: ${r.warnings}",
            r.serviceabilityAssessed && r.serviceabilityCodeAcceptance == true)
        val v = HordiVerdict.classify(r)
        assertEquals("$context: nothing is open, so the verdict is COMPLETE, not FAIL and not INCOMPLETE. " +
            "reasons: ${v.failReasons} needed: ${v.inputsNeeded}", HordiVerdict.Kind.COMPLETE, v.kind)
        assertTrue("$context: a complete verdict names no open item. needed: ${v.inputsNeeded}",
            v.inputsNeeded.isEmpty())
        assertTrue("$context: the page states the basis of the acceptance beside the ratio. " +
            "codeNotes: ${r.codeNotes}",
            r.codeNotes.any { it.contains("Table 9.3.1.1") && it.contains("9.3.1.1.1 factor") })
        // deflectionCheckLine is declared in core, so Kotlin will not smart-cast it across the module
        // boundary: read it once and assert on the local value. The assertion itself is unchanged.
        val line = r.deflectionCheckLine
        assertTrue("$context: the row carries the ratio and the limit it was checked against, so the " +
            "number is not only in the card below it. line: $line",
            line != null && line.startsWith("l/h = ") &&
                line.endsWith("(Table 9.3.1.1)"))
    }
}
