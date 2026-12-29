package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 6-3's row is selected in one place, and the note prints that row.
 *
 * The note used to recompute the selection beside the divisor that applied it - two expressions of one choice,
 * agreeing today, and the printed row would have lied the day the divisor's selection changed. And when the entered fy
 * is below the table's first row the design takes that row, which is the conservative read, but the note said nothing
 * about the steel being outside the table: a reader saw a row number where a warning belonged.
 *
 * Nothing a reader acts on moves. The row applied is the same row and the divisor the same divisor; what changes is
 * that the note reads the row the arithmetic used and says when the steel is not in the table at all.
 */
class EcpFlatSlabTable63RowTest {

    private fun input(fy: Double) = FlatSlabInput(
        lx = 7000.0, ly = 7000.0, slabThickness = 200.0,
        columnWidth = 500.0, columnDepth = 500.0,
        fcu = 30.0, fy = fy, liveLoad = 5.0, floorFinish = 2.0, clearCover = 25.0
    )

    @Test
    fun `a steel below the table reads the table's first row, and no divisor moves`() {
        val first = ECPFlatSlab.table63FirstRowFy()
        assertTrue("the table starts above 240 MPa: $first", first > 240.0)
        assertEquals("fy 240 reads the same row as the table's first row",
            ECPFlatSlab.table63Divisor(first, exterior = false, hasDrop = false),
            ECPFlatSlab.table63Divisor(240.0, exterior = false, hasDrop = false), 0.0)
        assertEquals("and that row is the one printed", first, ECPFlatSlab.table63RowFy(240.0), 0.0)
    }

    @Test
    fun `a steel inside the table reads the highest row not above it`() {
        assertEquals(420.0, ECPFlatSlab.table63RowFy(420.0), 0.0)
        assertEquals(350.0, ECPFlatSlab.table63RowFy(400.0), 0.0)
        assertEquals(700.0, ECPFlatSlab.table63RowFy(800.0), 0.0)
        assertTrue(ECPFlatSlab.table63FyOutsideTable(240.0))
        assertTrue(!ECPFlatSlab.table63FyOutsideTable(400.0))
    }

    @Test
    fun `the note says the entered steel is outside the table`() {
        val notes = ECPFlatSlab().design(input(240.0)).codeNotes.joinToString("\n")
        assertTrue("the row used is printed: $notes", notes.contains("fy row %.0f used".format(ECPFlatSlab.table63RowFy(240.0))))
        assertTrue("and the steel being outside the table is stated: $notes",
            notes.contains("below the table's first row"))
        assertTrue("with the row it was applied to: $notes",
            notes.contains("%.0f row is applied to a steel it does not describe".format(ECPFlatSlab.table63FirstRowFy())))
    }

    @Test
    fun `a steel inside the table carries no such sentence`() {
        val notes = ECPFlatSlab().design(input(400.0)).codeNotes.joinToString("\n")
        assertTrue(!notes.contains("below the table's first row"))
    }
}
