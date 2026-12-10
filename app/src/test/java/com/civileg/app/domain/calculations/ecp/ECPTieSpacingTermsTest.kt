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
 * The 24 x tie-diameter term needs a tie diameter, which the page asks for and which starts blank. Entered, all four
 * terms are computed and the value is s0; blank, that term is not applied, the spacing is an upper bound on s0, and
 * the page says so. Either way the note prints every term it could compute with its own value, names the one that
 * governed, and names the terms it could not compute instead of leaving them out silently.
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
    fun `an entered tie diameter computes the fourth term and the value stops being an upper bound`() {
        // 24 x 10 = 240 mm, above the 128 mm bar term, so the spacing stays 128 and the note must now say s0, not
        // "upper bound": every term was computed, so the least of them is s0 itself.
        val withTie = base.copy(tieBarDiameter = 10.0)
        val r = engine.designWall(withTie)
        assertEquals(128, r.boundaryElementReinforcement!!.spacing)

        val note = tieNote(withTie)
        assertTrue("the tie-diameter term is not computed from the entered diameter: $note",
            note.contains("24 x the tie bar diameter = 240 mm"))
        assertTrue("the note still says the term is not applied: $note",
            !note.contains("not applied"))
        assertTrue("the note does not carry the governing value as s0: $note", note.contains("so s0 = 128 mm"))
        assertTrue("the note still calls the value an upper bound: $note", !note.contains("upper bound"))
        // The other three terms are still printed with their own values, not only the governing one.
        assertTrue("the eight-times term is missing: $note", note.contains("8 x the smallest longitudinal bar = 128 mm"))
        assertTrue("the section term is missing: $note", note.contains("half the smallest section dimension = 150 mm"))
        assertTrue("the 150 mm term is missing: $note", note.contains("and 150 mm"))
    }

    @Test
    fun `a small tie diameter governs the spacing`() {
        // 24 x 4 = 96 mm, below the 128 mm bar term: the tie term now sets s0, and the note names it.
        val withTie = base.copy(tieBarDiameter = 4.0)
        val r = engine.designWall(withTie)
        assertEquals(96, r.boundaryElementReinforcement!!.spacing)
        val note = tieNote(withTie)
        assertTrue("the tie term is not the one named as governing: $note",
            note.contains("24 x the tie bar diameter governs"))
        assertTrue("the note does not carry the governing value: $note", note.contains("so s0 = 96 mm"))
    }

    @Test
    fun `the entered tie diameter reaches the term list, and the blank one still does not`() {
        assertEquals(240.0, engine.tieSpacingTerms(base.copy(tieBarDiameter = 10.0), 16.0)[1].valueMm!!, 1e-9)
        assertNull("a tie diameter was supplied that the user never entered",
            engine.tieSpacingTerms(base, 16.0)[1].valueMm)
        assertEquals(96.0, engine.tieSpacingS0(base.copy(tieBarDiameter = 4.0), 16.0), 1e-9)
    }

    @Test
    fun `the note with a computed tie term has an Arabic twin that keeps its numbers`() {
        val note = tieNote(base.copy(tieBarDiameter = 10.0))
        val ar = ShearWallNoteArabic.note(note)
        assertNotEquals("the tie-spacing note would print in English on the Arabic page", note, ar)
        assertTrue("the Arabic note lost a term value: $ar", ar!!.contains("128") && ar.contains("240") && ar.contains("150"))
        assertTrue("the Arabic note lost the clause: $ar", ar.contains("6-8-2-3-2"))
        assertTrue("the Arabic note still says the value is an upper bound: $ar", !ar.contains("حد أعلى"))
        assertTrue("the Arabic note lost the governing term: $ar", ar.contains("24 مثل قطر كانة العمود"))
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
