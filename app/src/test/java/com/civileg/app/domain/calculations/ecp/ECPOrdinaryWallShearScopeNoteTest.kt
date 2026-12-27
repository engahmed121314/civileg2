// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An ordinary wall's page says why it has no shear row, and the sentence is exact about what the print gives.
 *
 * The page shows no shear row for an ordinary wall, and the only explanation for that lived in a source comment: an
 * engineer looking at the screen saw a missing row and no reason, which reads as an omission. The sentence now names
 * what the code actually gives - 6-5 states no in-plane shear strength for a reinforced wall, the print's only wall
 * shear strength clause is Eq 6-65 under 6-8-3-5, and the 6-5-3-6 waiver covers a wall the code treats as unreinforced
 * - so a reader learns that nothing is being withheld, and why. It does not say "not assessed": nothing is being
 * declined. It does not repeat the claim that the print has no wall shear clause outside 6-8-3, because 6-5-3-6 is
 * one. And it does not settle 6-5-1-4 against 6-8-3-1: that conflict is recorded in the register, not explained on a
 * page a user reads while designing.
 *
 * Both directions are asserted: present on an ordinary wall, absent on a ductile one, because the sentence is about the
 * ordinary wall's scope and would be false on a wall the section governs.
 */
class ECPOrdinaryWallShearScopeNoteTest {

    private fun wall(type: WallType) = ShearWallInput(
        wallType = type,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 1,
        axialLoad = 1500.0,
        shearForce = 300.0,
        bendingMoment = 2000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        clearHeight = 3000.0,
        shearDepth = 3200.0
    )

    @Test
    fun `an ordinary wall prints why it has no shear row`() {
        val notes = ECPShearWall().designWall(wall(WallType.ORDINARY)).codeNotes
        val note = notes.firstOrNull { it.startsWith("Wall shear: no shear row is given for an ordinary wall") }
        assertTrue("the page must say why the row is absent: $notes", note != null)
        val sentence = note!!
        for (cited in listOf("6-5-3-6", "6-8-3-5", "6-65", "0.25", "0.40")) {
            assertTrue("the sentence must name $cited, which is what the print carries: $sentence", sentence.contains(cited))
        }
        assertFalse("nothing is declined here, so the sentence must not say not assessed", sentence.contains("not assessed"))
        assertFalse(
            "6-5-3-6 is a wall shear clause outside 6-8-3, so the old claim would be false: $sentence",
            sentence.contains("outside that section")
        )
        assertFalse(
            "the 6-5-1-4 against 6-8-3-1 conflict is recorded in the register, not on the page: $sentence",
            sentence.contains("6-5-1-4")
        )
        assertFalse("the clauses are cited by number, with no page number in the sentence", sentence.contains("printed"))
        assertNotEquals("the note is shown in Arabic on the page, so it must be worded", sentence, ShearWallNoteArabic.note(sentence))
    }

    @Test
    fun `a ductile wall does not carry the ordinary wall sentence`() {
        val notes = ECPShearWall().designWall(wall(WallType.SPECIAL)).codeNotes
        assertFalse(
            "the sentence is about the ordinary wall's scope and would be false here",
            notes.any { it.startsWith("Wall shear: no shear row is given for an ordinary wall") }
        )
    }
}
