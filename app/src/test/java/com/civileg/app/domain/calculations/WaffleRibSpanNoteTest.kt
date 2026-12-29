package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence the waffle page prints beside its rib span, checked against the clause's arithmetic.
 *
 * ECP 203 6-2-1-1-1(a): the effective span is the clear span plus the slab thickness, or 1.05 times the clear span,
 * whichever is greater, and not more than the distance between support axes. The engine has always computed that -
 * ECP2020JoistRules.simpleRibEffectiveSpanMm is min(max(clear + h, 1.05 clear), centre-to-centre) - but the sentence
 * beside the number described it as min(clear + h, 1.05 clear, centre-to-centre), the lesser of the two, which is the
 * number the clause does not give. A figure can be right while the sentence explaining it is wrong, and the sentence
 * is what the engineer reads.
 *
 * The two cases below are chosen so the two readings differ, so a sentence describing the lesser value cannot pass by
 * printing a number that happens to agree with both.
 */
class WaffleRibSpanNoteTest {

    private fun input(clearMm: Double, thicknessMm: Double, supportMm: Double) =
        WaffleSlabDesign.WaffleSlabInput(
            lx = clearMm,
            ly = clearMm,
            ribHeight = thicknessMm - 50.0,
            toppingThickness = 50.0,
            spanBasis = WaffleSlabDesign.SpanBasis.CLEAR,
            supportWidthMm = supportMm,
            liveLoad = 3.0,
            deadLoad = 3.0,
            designCode = com.civileg.app.domain.entities.DesignCode.ECP,
            supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
        )

    private fun ribSpanNote(clearMm: Double, thicknessMm: Double, supportMm: Double): String {
        val r = ECPWaffleSlabDesign().design(input(clearMm, thicknessMm, supportMm))
        return r.codeNotes.firstOrNull { it.startsWith("Rib span:") }
            ?: throw AssertionError("the page printed no rib span sentence: ${r.codeNotes.take(3)}")
    }

    @Test
    fun `clear plus thickness governs and the note says so`() {
        // clear 3000, t 300, 300 mm supports: clear + t = 3300, 1.05 clear = 3150, centre-to-centre = 3300.
        // The clause gives 3300. The lesser reading gives 3150, which is why this case can tell them apart.
        val clear = 3000.0
        val t = 300.0
        val support = 300.0
        val rule = ECP2020JoistRules.simpleRibEffectiveSpanMm(clear, t, support, support)
        assertEquals(3300.0, rule, 1e-6)
        assertEquals(3150.0, minOf(clear + t, 1.05 * clear), 1e-6)

        val note = ribSpanNote(clear, t, support)
        assertTrue("the note must print the span the rule gives: $note", note.contains("3300.0"))
        assertFalse(
            "the note must not describe the rule as the lesser of clear + h and 1.05 clear: $note",
            note.contains("min(clear + h")
        )
    }

    @Test
    fun `one point zero five times the clear span governs when it is the greater`() {
        // clear 4000, t 150, 200 mm supports: clear + t = 4150, 1.05 clear = 4200, centre-to-centre = 4200.
        // The clause gives 4200 and the lesser reading gives 4150.
        val clear = 4000.0
        val t = 150.0
        val support = 200.0
        val rule = ECP2020JoistRules.simpleRibEffectiveSpanMm(clear, t, support, support)
        assertEquals(4200.0, rule, 1e-6)
        assertEquals(4150.0, minOf(clear + t, 1.05 * clear), 1e-6)

        val note = ribSpanNote(clear, t, support)
        assertTrue("the note must print the span the rule gives: $note", note.contains("4200.0"))
        assertFalse("and not the lesser value: $note", note.contains("4150.0"))
    }

    @Test
    fun `the cap is the centre to centre distance`() {
        // The third arm of the clause, the cap: clear 1000, t 900, 100 mm supports gives clear + t = 1900 against a
        // centre-to-centre distance of 1000 + 50 + 50 = 1100, so the cap is what the clause gives - and it is also
        // what the function returns, which is the arm a sentence about the two smaller values would never exercise.
        val clear = 1000.0
        val t = 900.0
        val support = 100.0
        val rule = ECP2020JoistRules.simpleRibEffectiveSpanMm(clear, t, support, support)
        assertEquals(1100.0, rule, 1e-6)

        val note = ribSpanNote(clear, t, support)
        assertTrue("the note prints the capped span: $note", note.contains("1100.0"))
    }
}
