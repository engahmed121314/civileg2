package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertTrue
import org.junit.Test

/** A coupled wall is designed as a wall, and the page says the coupling beam is not designed here. */
class ECPCoupledWallNoteTest {
    private val engine = ECPShearWall()

    @Test
    fun thePageSaysTheCouplingBeamIsNotDesignedHere() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.COUPLED))
        assertTrue(r.codeNotes.any { it.startsWith("Coupling beam: not designed on this page") })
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
