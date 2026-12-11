package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 24 x tie-diameter term of s0 (6-8-2-3-2 item (ي)) is computed from the tie diameter the user enters.
 *
 * The page used to compute three of the clause's four terms and print the fourth as not applied, so the spacing it
 * reported was an upper bound on s0. With a diameter entered the term is the user's own number and the spacing is s0;
 * with the field blank nothing changes, because leaving a term out of a least-of set can only raise it.
 *
 * Hand check, the base wall: 4000 x 300, 12 T16 per end over an 800 mm zone, cover 25, fcu 30, fy 400.
 *   8 x 16 = 128 mm; 24 x tie diameter = not computable; half the smaller of 800 and 300 = 150 mm; 150 mm.
 *   s0 = min(128, 150, 150) = 128 mm, and the eight-times term governs.
 *
 * The bar-diameter term keeps this page's own grade branch (6 x the bar diameter above 420 steel, the app's
 * conservative choice, documented at the call site), so the note names the term as the branch applied it.
 */
class ECPTieBarDiameterTermTest {

    private val engine = ECPShearWall()
    private val base = ShearWallInput(
        wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 10, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0, clearHeight = 2800.0, shearDepth = 3200.0,
        endBarCount = 12, endBarDiameter = 16.0, endZoneLength = 800.0
    )

    private fun tieNote(input: ShearWallInput): String {
        val note = engine.designWall(input).codeNotes.firstOrNull { it.trimStart().startsWith("Tie spacing s0") }
        assertTrue("the page prints no tie-spacing note for this wall", note != null)
        return note!!
    }

    @Test
    fun `with no tie diameter the term is not applied and the value is an upper bound`() {
        val r = engine.designWall(base)
        assertEquals("8 x 16 = 128 governs over half of 300 and 150", 128, r.boundaryElementReinforcement!!.spacing)

        val note = tieNote(base)
        assertTrue(
            "the tie-diameter term is not printed as not applied: $note",
            note.contains("24 x the tie bar diameter (not applied: no tie diameter is entered on this page)")
        )
        assertTrue("the note does not say the value is an upper bound: $note", note.contains("128 mm is an upper bound on s0"))
        assertNotEquals("the blank shape was worded as if the term had been applied", note, ShearWallNoteArabic.note(note))
    }

    @Test
    fun `an entered diameter is printed with its own value and the spacing is s0`() {
        // 24 x 10 = 240, so the 128 mm bar term still governs, but the value is now s0 and not an upper bound.
        val note = tieNote(base.copy(tieBarDiameter = 10.0))
        assertTrue("the entered term is not printed with its value: $note", note.contains("24 x the tie bar diameter = 240 mm"))
        assertTrue("the note still calls a fully computed spacing an upper bound: $note", note.contains("so s0 = 128 mm"))
        assertTrue("the note still says the term is not applied: $note", !note.contains("not applied"))
        assertNotEquals("the entered shape was worded as if the term were missing", note, ShearWallNoteArabic.note(note))
    }

    @Test
    fun `the entered diameter governs when 24 x it is the least term`() {
        // 24 x 5 = 120 < 128, so the tie-diameter term governs and the spacing drops to 120 mm.
        val input = base.copy(tieBarDiameter = 5.0)
        val r = engine.designWall(input)
        assertEquals(120, r.boundaryElementReinforcement!!.spacing)
        val note = tieNote(input)
        assertTrue("the tie-diameter term is not named as the governing one: $note", note.contains("24 x the tie bar diameter governs"))
        assertTrue("the governing value is not the one printed: $note", note.contains("so s0 = 120 mm"))
    }

    @Test
    fun `the grade branch names itself instead of printing eight times a six-times value`() {
        // fy 500 takes this page's 6 x branch: 6 x 16 = 96 mm, and the note has to say so rather than "8 x ... = 96".
        val input = base.copy(fy = 500.0)
        val r = engine.designWall(input)
        assertEquals(96, r.boundaryElementReinforcement!!.spacing)
        val note = tieNote(input)
        assertTrue(
            "the term is printed as eight times the bar diameter beside a six-times value: $note",
            note.contains("6 x the smallest longitudinal bar (the app's grade branch, not the print's) = 96 mm")
        )
        assertTrue("the note does not name the branch that governed: $note", note.contains("governs, so 96 mm is an upper bound"))
        assertNotEquals("the grade-branch shape is not worded in Arabic", note, ShearWallNoteArabic.note(note))
    }
}
