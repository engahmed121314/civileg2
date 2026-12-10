package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minimum-steel note names ECP 203/2025 4-2-1-2 item ج, the four-segment heading the print gives the
 * minimum-steel item in sections in flexure, which carries Eq 4-9 and its percentage floors. Item 1 of that
 * clause is the one that gives the floors. The note and the engine's English warning both say 4-2-1-2-ج;
 * the input literal here carried the five-segment 4-2-1-2-4-ج, a shape this heading does not use.
 *
 * The second half is the substance of the same item: Eq 4-9's mu is a ratio on b x d, while the floors are a
 * share of the actual concrete area Ac. The Arabic wording used to say the ratios were all on b x d, which
 * contradicts the clause and the engine after the Ac change; it is checked here so it cannot come back.
 */
class BeamMinSteelClauseLetterTest {

    private val warning =
        "Minimum reinforcement applied per ECP 203-2025 4-2-1-2-ج item 1: Eq 4-9 on b x d, " +
            "the percentage floor on the gross area Ac = b x h"

    @Test
    fun theArabicWordingNamesTheMinimumSteelItem() {
        val arabic = BeamNoteArabic.note(warning)
        assertTrue("the note is worded, not passed through in English: $arabic", arabic != null && arabic != warning)
        assertTrue("it names 4-2-1-2-ج: $arabic", arabic!!.contains("4-2-1-2-ج"))
        assertFalse("ح is not an item of this clause: $arabic", arabic.contains("4-2-1-2-4-ح"))
    }

    @Test
    fun theArabicWordingDoesNotPutTheFloorOnBD() {
        val arabic = BeamNoteArabic.note(warning)!!
        assertTrue("the floor is stated on Ac: $arabic", arabic.contains("Ac"))
        assertFalse("the floors are not on b x d: $arabic", arabic.contains("النسب على b×d"))
    }
}
