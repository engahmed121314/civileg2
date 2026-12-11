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
        val r = engine.designWall(ShearWallInput(wallType = WallType.COUPLED, numberOfStories = 10))
        val note = r.codeNotes.first { it.startsWith("Coupling beam: not designed on this page") }
        assertTrue(note, note.contains("6-8-3-7") && note.contains("none of which this page checks"))
        assertTrue("the note has an Arabic twin", com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic.note(note) != null)
    }

    @Test
    fun aWallThatIsNotCoupledCarriesNoSuchNote() {
        assertTrue(engine.designWall(ShearWallInput(wallType = WallType.SPECIAL, numberOfStories = 10)).codeNotes.none { it.startsWith("Coupling beam:") })
        assertTrue(engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 10)).codeNotes.none { it.startsWith("Coupling beam:") })
    }
}
