package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam
import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import com.civileg.app.domain.calculations.sbc.SBCDoublyReinforcedBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 4-2-1-2-4-د conditions 2 and 3 restrain the compression bars: "وضع كانت على مسافات لا تزيد على 15 مرة قطر السيخ
 * المضغوط وذلك لضمان عدم انبعاج الأسياخ المضغوطة" - stirrups at spacings not more than 15 times the compression bar diameter,
 * so the bars do not buckle - and "استيفاء شروط التشكل والتزخيم". Neither is a property of the section: the stirrup spacing
 * and the bracing are in the drawing, and the result holds neither. The honest output is a page statement of the limit and
 * that it is not evaluated, with no verdict either way - not a numeric check against a distance the clause is not about.
 *
 * The statement is asserted character for character, because a sentence that drifts into "bracing checked" would be a claim
 * the app cannot make.
 */
class DoublyBracingStatementTest {

    private val statement =
        "ECP 203 4-2-1-2-4-د conditions 2 and 3 require the compression bars to be restrained: stirrups at spacings not " +
            "more than 15 times the compression bar diameter (15 x 16 = 240 mm here), and the buckling and bracing conditions " +
            "satisfied. This app does not evaluate either: the stirrup spacing and the bracing are in the drawing, not in " +
            "this result. Verify them there; this design does not check them."

    /** Where compression steel is used, the statement is on the page, exactly once, carrying the printed 15 d_b as a number. */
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
        assertFalse(a.warnings.any { it.contains("conditions 2 and 3") })
        val s = SBCDoublyReinforcedBeam().design(240.0, 250.0, 500.0, 25.0, 420.0, 50.0, 20, 16)
        assertFalse(s.warnings.any { it.contains("conditions 2 and 3") })
    }
}
