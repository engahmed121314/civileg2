package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 *
 * Hand figures, both tables read off the print:
 *   Table 4-13 general column, rows الأول to الرابع, split at fcu 25: 25/20, 30/25, 35/30, 45/40.
 *   Table 2-21 foundations row: 35 mm.
 *   Footnote: cover is never less than the largest bar diameter.
 * The cover is the greater of the two table values, then the footnote on top.
 */
class ECPFootingCoverTest {

    @Test
    fun `the durability row governs where table 4-13 asks for less`() {
        // fcu 30 > 25 so row الأول gives 20; the foundations row gives 35; 35 governs.
        val c = ECPFootingCover.of(EcFootingExposure.FIRST, fcu = 30.0, largestBarMm = 16.0)
        assertEquals(35.0, c.coverMm, 0.001)
        assertEquals("Table 2-21", c.governing)
        assertEquals(20.0, c.table413Mm, 0.001)
    }

    @Test
    fun `table 4-13 governs where it asks for more than the durability row`() {
        // Row الرابع at fcu 30 > 25 gives 40, above the 35 of the foundations row.
        val c = ECPFootingCover.of(EcFootingExposure.FOURTH, fcu = 30.0, largestBarMm = 16.0)
        assertEquals(40.0, c.coverMm, 0.001)
        assertEquals("Table 4-13", c.governing)
    }

    @Test
    fun `the weaker concrete takes the higher value of each row`() {
        val weak = ECPFootingCover.of(EcFootingExposure.SECOND, fcu = 25.0, largestBarMm = 12.0)
        val strong = ECPFootingCover.of(EcFootingExposure.SECOND, fcu = 26.0, largestBarMm = 12.0)
        assertEquals(30.0, weak.table413Mm, 0.001)
        assertEquals(25.0, strong.table413Mm, 0.001)
        assertEquals(35.0, weak.coverMm, 0.001)
        assertEquals(35.0, strong.coverMm, 0.001)
    }

    @Test
    fun `a bar larger than both tables sets the cover and says so`() {
        // Row الرابع at fcu 20 gives 45; a 50 mm bar is larger, and the footnote then governs.
        val c = ECPFootingCover.of(EcFootingExposure.FOURTH, fcu = 20.0, largestBarMm = 50.0)
        assertEquals(45.0, c.table413Mm, 0.001)
        assertEquals(50.0, c.coverMm, 0.001)
        assertTrue(c.governing.startsWith("Table 4-13 footnote"))
    }

    @Test
    fun `the note names both tables and the one that governed`() {
        val c = ECPFootingCover.of(EcFootingExposure.THIRD, fcu = 30.0, largestBarMm = 16.0)
        val note = ECPFootingCover.note(c)
        assertTrue(note.contains("جدول 2-21"))
        assertTrue(note.contains("جدول 4-13"))
        assertTrue(note.contains("Table 2-21"))
    }
}
