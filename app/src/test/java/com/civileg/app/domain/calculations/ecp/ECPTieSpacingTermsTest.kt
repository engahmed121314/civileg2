package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tie spacing of a ductile wall's boundary element, against 6-8-2-3-2 item (ي).
 *
 * The clause prints s0 as the least of four terms: eight times the smallest longitudinal bar, 24 times the tie
 * bar diameter, half the smallest dimension of the section, and 150 mm. It puts no steel grade in that item, so
 * the spacing must not move with the grade; the app used to tighten it to six times the bar diameter at 500
 * steel, which is the beam item 6-8-2-3-1 and not this clause.
 *
 * The 24 x tie-diameter term cannot be computed here because the tie diameter is not an input, so the spacing
 * the page returns is an upper bound on s0. That is only honest if the page says which terms it compared and
 * which one governed, which is what the note is for.
 *
 * Hand check, the base wall: 4000 x 300, 12 T16 per end over an 800 mm zone, cover 25, fcu 30, fy 400.
 *   8 x 16 = 128 mm; 24 x tie diameter = not computable; half the smaller of 800 and 300 = 150 mm; 150 mm.
 *   s0 = min(128, 150, 150) = 128 mm, and the eight-times term governs.
 */
class ECPTieSpacingTermsTest {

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
    fun `all four printed terms are on the page and the one that governed is named`() {
        val r = engine.designWall(base)
        assertEquals("8 x 16 = 128 governs over half of 300 and 150", 128, r.boundaryElementReinforcement!!.spacing)

        val note = tieNote(base)
        assertTrue("the eight-times term is missing: $note", note.contains("8 x the smallest longitudinal bar = 128 mm"))
        assertTrue(
            "the tie-diameter term is not printed, or not marked as not applied: $note",
            note.contains("24 x the tie bar diameter (not applied")
        )
        assertTrue(
            "the section-dimension term is missing: $note",
            note.contains("half the smallest section dimension = 150 mm")
        )
        assertTrue("the 150 mm term is missing: $note", note.contains("and 150 mm"))
        assertTrue("the governing term is not named: $note", note.contains("8 x the smallest longitudinal bar governs"))
        assertTrue("the note does not say the value is an upper bound: $note", note.contains("128 mm is an upper bound"))
    }

    @Test
    fun `the section term governs when the end zone is the smaller dimension`() {
        // A 200 mm zone makes half the smaller section dimension 100 mm, below the 128 mm bar term.
        val input = base.copy(endZoneLength = 200.0)
        val r = engine.designWall(input)
        assertEquals(100, r.boundaryElementReinforcement!!.spacing)
        val note = tieNote(input)
        assertTrue("the governing term is not the section: $note", note.contains("half the smallest section dimension governs"))
        assertTrue("the note does not carry the governing value: $note", note.contains("100 mm is an upper bound"))
        assertTrue("the bar term should still be printed: $note", note.contains("8 x the smallest longitudinal bar = 128 mm"))
    }

    @Test
    fun `the spacing does not move with the steel grade`() {
        // 6-8-2-3-2 item (ي) has no grade in it. The app used to take 6 x the bar diameter at 500 steel, which is
        // 96 mm here instead of 128, and that is the beam item's rule, not this clause's.
        val at400 = engine.designWall(base).boundaryElementReinforcement!!.spacing
        val at500 = engine.designWall(base.copy(fy = 500.0)).boundaryElementReinforcement!!.spacing
        assertEquals("the tie spacing is branching on the steel grade again", at400, at500)
        assertEquals(128, at500)
    }

    @Test
    fun `the terms are the four the clause prints, with no value invented for the tie diameter`() {
        val terms = engine.tieSpacingTerms(base, 16.0)
        assertEquals(4, terms.size)
        assertEquals(128.0, terms[0].valueMm!!, 1e-9)
        assertNull("a tie diameter was supplied that the user never entered", terms[1].valueMm)
        assertEquals(150.0, terms[2].valueMm!!, 1e-9)
        assertEquals(150.0, terms[3].valueMm!!, 1e-9)
        assertEquals(128.0, engine.tieSpacingS0(base, 16.0), 1e-9)
    }

    @Test
    fun `the note has an Arabic twin that keeps its numbers`() {
        val note = tieNote(base)
        val ar = ShearWallNoteArabic.note(note)
        assertNotEquals("the tie-spacing note would print in English on the Arabic page", note, ar)
        assertTrue("the Arabic note lost a term value: $ar", ar!!.contains("128") && ar.contains("150"))
        assertTrue("the Arabic note lost the clause: $ar", ar.contains("6-8-2-3-2"))
        assertTrue("the Arabic note lost the not-applied statement: $ar", ar.contains("غير مطبَّق"))
    }
}
