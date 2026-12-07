package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The anchorage note prints the length the app's one implementation gives, the factors it used, and which of the
 * formula or the code minimum governed. These tests pin the numbers so a later edit cannot drift them back onto the
 * 0.6*sqrt(fcu) route the combined footing carried.
 */
class AnchorageNoteTest {

    @Test
    fun `ecp tension development length at dia 16 fy 400 fcu 25 is 852 mm and the 640 floor does not govern`() {
        val r = RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0)
        assertEquals(852.0, r.formulaLength, 0.2)
        assertEquals(640.0, r.minimum, 1e-9)
        assertEquals(852.0, r.length, 0.2)
    }

    @Test
    fun `the note names the clause, the factors and the reduction it did not take`() {
        val note = AnchorageNote.ecp(fcuMpa = 25.0, fyMpa = 400.0, bottomBarsMm = listOf(16))!!
        assertTrue(note.contains("ECP 203 4-2-5-1"))
        assertTrue(note.contains("Eq 4-66"))
        assertTrue(note.contains("852"))
        assertTrue(note.contains("not taken"))
        assertTrue(note.contains("no hook is credited"))
        // No edition year in a printed string: the code is named as ECP 203 and stops.
        assertFalse(note.contains("2020"))
        assertFalse(note.contains("2025"))
    }

    @Test
    fun `a top bar with more than 300 mm of concrete below it takes eta 1_30 and is 1_3 times the bottom length`() {
        val bottom = AnchorageNote.ecp(25.0, 400.0, listOf(16))!!
        val top = AnchorageNote.ecp(
            25.0, 400.0, emptyList(), topBarsMm = listOf(16), concreteBelowTopBarMm = 700.0
        )!!
        assertTrue(bottom.contains("eta 1.00"))
        assertTrue(top.contains("eta 1.30"))
        val ldBottom = RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0).length
        val ldTop = RcDevelopmentLength.ecpTension(25.0, 400.0, 16.0, topBarWithMoreThan300mmBelow = true).length
        assertEquals(ldBottom * 1.30, ldTop, 0.5)
        assertEquals(1108.0, ldTop, 1.0)
    }

    @Test
    fun `no bar diameter gives no note rather than a sentence about nothing`() {
        assertNull(AnchorageNote.ecp(25.0, 400.0, emptyList()))
    }
}
