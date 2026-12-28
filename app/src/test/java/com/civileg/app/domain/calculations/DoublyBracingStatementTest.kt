package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam
import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import com.civileg.app.domain.calculations.sbc.SBCDoublyReinforcedBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 4-2-1-2-4-د condition 3 is "استيفاء شروط التشكل والتزخيم" - the buckling and bracing conditions must be satisfied.
 * No engine can decide it: it depends on the ties and the bracing in the drawing, not on the section. The honest output is
 * a page statement that the clause requires it and the app does not check it, and no verdict either way.
 *
 * The statement is asserted character for character, because a sentence that drifts into "bracing checked" would be a claim
 * the app cannot make.
 */
class DoublyBracingStatementTest {

    private val statement =
        "ECP 203 4-2-1-2-4-د condition 3 requires the buckling and bracing conditions to be satisfied for the compression " +
            "steel. This app does not evaluate them: they depend on the ties and the bracing in the drawing. Verify the " +
            "bracing of the compression bars there; this design does not check it."

    /** Where compression steel is used, the statement is on the page, exactly once. */
    @Test
    fun ecpDoublyReinforcedDesignStatesThatBracingIsNotChecked() {
        val r = ECPDoublyReinforcedBeam().design(200.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)
        assertTrue("the section uses compression steel", r.asCompression > 0.0)
        assertEquals(1, r.warnings.count { it == statement })
    }

    /**
     * Negative control: a singly reinforced section has no compression steel, so there is nothing to brace and the statement
     * must not appear. A statement printed on every design would be noise and would stop being read.
     */
    @Test
    fun ecpSinglyReinforcedDesignCarriesNoBracingStatement() {
        val r = ECPDoublyReinforcedBeam().design(120.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)
        assertFalse("the section is singly reinforced", r.needsCompressionSteel)
        assertFalse(r.warnings.any { it == statement })
    }

    /**
     * ACI and SBC print no bracing condition of this kind in the reference set, so neither engine carries the statement:
     * an app sentence citing a condition the code does not print would be the same invented clause in a different dress.
     */
    @Test
    fun aciAndSbcCarryNoEcpBracingStatement() {
        val a = ACIDoublyReinforcedBeam().design(389.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)
        assertFalse(a.warnings.any { it.contains("buckling and bracing") })
        val s = SBCDoublyReinforcedBeam().design(240.0, 250.0, 500.0, 25.0, 420.0, 50.0, 20, 16)
        assertFalse(s.warnings.any { it.contains("buckling and bracing") })
    }
}
