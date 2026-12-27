// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertTrue
import org.junit.Test

/** A coupled wall is designed as a wall, and the page says what it does and does not do about the coupling beam. */
class ECPCoupledWallNoteTest {
    private val engine = ECPShearWall()

    @Test
    fun thePageSaysTheCouplingBeamIsNotDesignedHere() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.COUPLED))
        val note = r.codeNotes.firstOrNull { it.startsWith("Coupling beam:") }
        assertTrue("a coupled wall must carry the coupling-beam note: ${r.codeNotes}", note != null)
        assertTrue("the wall is designed here: $note", note!!.contains("the wall is designed on this page"))
        assertTrue("and the beam is not sized here: $note", note.contains("not sized here"))
        assertTrue("and what is checked is named: $note", note.contains("6-8-3-7") && note.contains("6-66"))
    }

    @Test
    fun aWallThatIsNotCoupledCarriesNoSuchNote() {
        // A none {} over the notes is true of an empty note list, and this test has no other assertion: both walls
        // must first be shown to carry notes at all. ECPShearWall.kt:86-94 writes the code reference, the section
        // title, the wall type and the two partial factors on every wall.
        for (type in listOf(WallType.SPECIAL, WallType.ORDINARY)) {
            val notes = engine.designWall(ShearWallInput(wallType = type)).codeNotes
            assertTrue("$type must carry its notes: $notes", notes.isNotEmpty())
            assertTrue("$type must not claim the coupling beam is designed here: $notes", notes.none { it.startsWith("Coupling beam:") })
        }
    }
}
