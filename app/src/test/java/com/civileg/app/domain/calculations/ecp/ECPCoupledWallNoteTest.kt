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
        assertTrue(r.codeNotes.any { it.startsWith("Coupling beam: not designed on this page") })
    }

    @Test
    fun aWallThatIsNotCoupledCarriesNoSuchNote() {
        assertTrue(engine.designWall(ShearWallInput(wallType = WallType.SPECIAL, numberOfStories = 10)).codeNotes.none { it.startsWith("Coupling beam:") })
        assertTrue(engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 10)).codeNotes.none { it.startsWith("Coupling beam:") })
    }
}
