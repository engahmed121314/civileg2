package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An ordinary ECP wall has no shear row, and that is right: the wall shear provision sits in 6-8-3, and 6-8-3-1
 * limits that section to ductile structural walls forming part of the seismic-force-resisting system. The print
 * gives no wall shear clause outside that section.
 *
 * What was wrong was the silence. The page left the capacity unstated without saying why, which reads as a missing
 * read rather than a scoped clause. The note now names the scope, and this holds it to that: the reason is on the
 * page, it names 6-8-3 and the scope, no shear row is invented for an ordinary wall, and the Arabic page carries the
 * same sentence.
 */
class ShearWallOrdinaryWallShearRefusalTest {

    private val engine = ECPShearWall()

    private val ordinary = ShearWallInput(
        wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 1, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0
    )

    private fun scopeNote(input: ShearWallInput): String {
        val note = engine.designWall(input).codeNotes
            .firstOrNull { it.startsWith("This page does not design ordinary wall shear") }
        assertTrue("the ordinary wall scope note did not print: ${engine.designWall(input).codeNotes}", note != null)
        return note!!
    }

    @Test
    fun `the note names the scope clause and not just the absence`() {
        val note = scopeNote(ordinary)
        assertTrue("the note does not name 6-8-3: $note", note.contains("6-8-3"))
        assertTrue("the note does not name the scope: $note", note.contains("seismic-force-resisting system"))
        assertTrue(
            "the note does not say the print has no clause outside that section: $note",
            note.contains("no wall shear clause outside that section")
        )
        assertTrue("the note does not say the capacity is not established: $note", note.contains("not established"))
    }

    @Test
    fun `no shear strength row is invented for an ordinary wall`() {
        val r = engine.designWall(ordinary)
        assertTrue(
            "an ordinary wall now reports a shear strength row: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.none { it.name.startsWith("Wall shear") }
        )
    }

    @Test
    fun `a ductile wall gets no such note`() {
        // The scope note explains an absence. A special wall has the Eq 6-65 row, so the sentence would be false there.
        val r = engine.designWall(ordinary.copy(wallType = WallType.SPECIAL, clearHeight = 2800.0, shearDepth = 3200.0))
        assertTrue(
            "the ordinary-wall scope note printed on a ductile wall: ${r.codeNotes}",
            r.codeNotes.none { it.startsWith("This page does not design ordinary wall shear") }
        )
    }

    @Test
    fun `the note has an Arabic twin that keeps the scope`() {
        val note = scopeNote(ordinary)
        val ar = ShearWallNoteArabic.note(note)
        assertNotEquals("the ordinary wall note would print in English on the Arabic page", note, ar)
        assertTrue("the Arabic note lost 6-8-3: $ar", ar!!.contains("6-8-3"))
        assertTrue("the Arabic note lost the scope: $ar", ar.contains("نظام مقاومة الزلازل"))
        assertFalse("the Arabic note is not a full sentence", ar.length < 40)
    }
}
