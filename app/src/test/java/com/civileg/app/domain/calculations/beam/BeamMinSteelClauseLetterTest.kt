package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The minimum-steel note names ECP 203/2025 4-2-1-2-4 item ج, the item headed minimum steel in sections in
 * flexure, which carries Eq 4-9 and its percentage floors. The heading is printed that way on page 4-4 of
 * ECP 203/2025 (PDF page 90), and item 1 on the same page is the one that gives the floors. The warning and
 * the Arabic wording carried ح, which is not an item of that clause.
 *
 * The second half is the substance of the same page: Eq 4-9's mu is a ratio on b x d, while the floors are a
 * share of the actual concrete area Ac. The Arabic wording used to say the ratios were all on b x d, which
 * contradicts the clause and the engine after the Ac change; it is checked here so it cannot come back.
 */
class BeamMinSteelClauseLetterTest {

    private val warning =
        "Minimum reinforcement applied per ECP 203-2025 4-2-1-2-4-ج item 1: Eq 4-9 on b x d, " +
            "the percentage floor on the gross area Ac = b x h"

    @Test
    fun theArabicWordingNamesTheMinimumSteelItem() {
        val arabic = BeamNoteArabic.note(warning)
        assertTrue("the note is worded, not passed through in English: $arabic", arabic != null && arabic != warning)
        assertTrue("it names 4-2-1-2-4-ج: $arabic", arabic!!.contains("4-2-1-2-4-ج"))
        assertFalse("ح is not an item of this clause: $arabic", arabic.contains("4-2-1-2-4-ح"))
    }

    @Test
    fun theArabicWordingDoesNotPutTheFloorOnBD() {
        val arabic = BeamNoteArabic.note(warning)!!
        assertTrue("the floor is stated on Ac: $arabic", arabic.contains("Ac"))
        assertFalse("the floors are not on b x d: $arabic", arabic.contains("النسب على b×d"))
    }
}
