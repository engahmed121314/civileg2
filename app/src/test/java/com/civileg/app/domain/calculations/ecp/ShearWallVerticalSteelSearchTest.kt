package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The distributed vertical bars are chosen from the entered moment, not from the minimum ratio.
 *
 * ECP 203-2025 6-5-2-1-1 (a) is the basis: the clause's own title is "design as a column section subjected to
 * bending moments accompanied by axial compression", so the vertical steel is sized by the section design the
 * page already runs on the entered layout. The walk order (widest spacing first, smallest bar first) and the
 * diameter range are this app's choice, and the page prints both so a reader can see what was searched.
 *
 * What these tests hold: the chosen layout's own Mn covers Mu on a search that succeeds; the search moves off
 * the widest spacing when it has to; a moment no layout in the range can cover is reported as exhausted rather
 * than as a layout that works; and the basis and search notes carry an Arabic twin, because the page shows Arabic.
 */
class ShearWallVerticalSteelSearchTest {

    private fun design(mu: Double, L: Double = 4000.0, bw: Double = 300.0) =
        ECPShearWall().designWall(
            ShearWallInput(
                wallType = WallType.ORDINARY,
                wallLength = L, wallThickness = bw, numberOfStories = 1,
                axialLoad = 5000.0, bendingMoment = mu, wallHeight = 3000.0
            )
        )

    @Test
    fun `a searched layout covers the moment it was sized for`() {
        // Mu 15000 is above the minimum layout's 8708 kN.m, so the demand sets the bars: 80 T20 @ 100, 2.09 per cent.
        val r = design(15000.0)
        assertTrue("the bars were not sized from demand", r.verticalBarsSizedFromDemand == true)
        val flexure = r.safetyChecks.first { it.name.startsWith("Flexure Mu <= Mn") }
        assertTrue("the chosen layout does not cover Mu: ${flexure.value} / ${flexure.limit}", flexure.isSafe)
        assertTrue(
            "the page does not say the layout was searched: ${r.codeNotes}",
            r.codeNotes.any { it.startsWith("Vertical steel search: the least layout covering Mu") }
        )
        // The note carries the range that was searched, so a reader can see the search stopped at 20 mm by choice.
        val note = r.codeNotes.first { it.startsWith("Vertical steel search") }
        assertTrue("the searched diameter range is not stated: $note", note.contains("Φ10 to Φ20"))
        assertTrue("the searched spacing range is not stated: $note", note.contains("down to 50 mm"))
    }

    @Test
    fun `the search leaves the widest spacing when the widest does not cover the moment`() {
        val light = design(3000.0)
        val heavy = design(15000.0)
        assertEquals("the light wall should sit on the clause spacing ceiling", 250, light.verticalReinforcement.spacing)
        assertTrue(
            "the heavy wall kept a spacing the moment does not allow: ${heavy.verticalReinforcement.spacing}",
            heavy.verticalReinforcement.spacing < 250
        )
        assertTrue(heavy.verticalBarsSizedFromDemand == true)
        assertTrue(heavy.safetyChecks.first { it.name.startsWith("Flexure Mu <= Mn") }.isSafe)
    }

    @Test
    fun `a moment no layout covers is reported as exhausted, not as a layout that works`() {
        val r = design(60000.0)
        val note = r.codeNotes.first { it.startsWith("Vertical steel search: no layout") }
        assertTrue("the note does not name the largest layout it placed: $note", note.contains("160Φ20 @ 50 mm"))
        // The largest layout in the range is what gets placed, and the flexure row prints the real shortfall.
        assertEquals(20, r.verticalReinforcement.diameter)
        assertEquals(50, r.verticalReinforcement.spacing)
        assertFalse(r.safetyChecks.first { it.name.startsWith("Flexure Mu <= Mn") }.isSafe)
        assertFalse(r.isSafe)
    }

    @Test
    fun `the basis and the search notes carry an Arabic twin`() {
        // Mu 15000: a moment the minimum layout does not cover, so the search note is the one that prints.
        val r = design(15000.0)
        val basis = r.codeNotes.first { it.startsWith("Vertical steel basis (6-5-2-1-1 (a))") }
        val search = r.codeNotes.first { it.startsWith("Vertical steel search: the least layout") }
        listOf(basis, search).forEach { english ->
            val arabic = ShearWallNoteArabic.note(english)
            assertNotEquals("no Arabic twin for: $english", english, arabic)
            assertTrue("the Arabic twin is empty for: $english", arabic != null && arabic.isNotBlank())
        }
    }

    @Test
    fun `the flag turns at the minimum layout's own capacity, both ways`() {
        // The minimum layout on this wall is 32 T14 @ 250, 0.41 per cent, and it covers 8708 kN.m. Below that the
        // minimum ratio set the bars and the flag must be false, because the page then prints "at the code's minimum
        // ratio ... not sized from a required area". Above it the demand adds steel - the same 250 mm spacing, a
        // 16 mm bar instead of a 14 - and the flag must be true, because the page then prints the searched-range
        // sentence instead. Both sentences are on the sheet, so this is the case that decides which one a reader sees.
        val below = design(8000.0)
        assertFalse("a wall under the minimum layout's capacity reports a demand-sized layout",
            below.verticalBarsSizedFromDemand == true)
        assertEquals(14, below.verticalReinforcement.diameter)
        assertEquals(250, below.verticalReinforcement.spacing)

        val above = design(9000.0)
        assertTrue("a wall over the minimum layout's capacity does not report the demand-sized layout",
            above.verticalBarsSizedFromDemand == true)
        assertEquals(16, above.verticalReinforcement.diameter)
        assertEquals(250, above.verticalReinforcement.spacing)
    }
}
