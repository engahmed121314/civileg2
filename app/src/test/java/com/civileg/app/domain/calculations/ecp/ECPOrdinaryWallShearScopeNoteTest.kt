package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An ordinary wall's page says why it has no shear row.
 *
 * The page shows no shear row for an ordinary wall, and the only explanation for that lived in a source comment: an
 * engineer looking at the screen saw a missing row and no reason, which reads as an omission. The reason is a scope
 * statement - ECP 203-2025 puts its wall shear provision in 6-8-3, whose scope clause (6-8-3-1) limits it
 * to ductile shear walls forming part of the seismic-force-resisting system - so it prints as a code note, and it does
 * not say "not assessed": there is nothing being declined, because there is no wall shear clause outside that section.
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
        assertTrue("the scope clause is cited by its number, with no page number in the sentence", note!!.contains("6-8-3-1") && !note!!.contains("printed"))
        assertFalse("nothing is declined here, so the sentence must not say not assessed", note.contains("not assessed"))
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
