package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-5-ب states three conditions for the Table 6-9 relief: the column is under axial load
 * and primary moments (the moments from the external loads), e/t is not above 0.05, and the ultimate load is within the
 * tabulated Pu,applied/Pu. The page printed four, splitting "primary moment" into a separate "moment not increased for
 * the slenderness effect", and then said it could establish three of the four. Both counts were wrong, and a note that
 * overstates its own arithmetic is the note a reader stops trusting.
 *
 * The page can establish the second and the third of the print's three, and cannot establish the first, because nothing
 * it is given says where a moment came from. That is a gap in what the page is told, not in what the code says.
 */
class EcpAdvancedColumnReliefConditionsTest {

    private val engine = ECPAdvancedColumn()

    /** 300 x 600 at 5.0 m, fixed ends, unbraced: lambda 10.83 is above the unbraced 10, so the ceiling note is printed. */
    private val notes: String by lazy {
        engine.designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(300.0, 600.0),
            fcu = 30.0, fy = 400.0, axialLoad = 1200.0, momentX = 80.0, momentY = 40.0,
            unsupportedLength = 5.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE, braced = false
        ).codeNotes.joinToString("\n")
    }

    @Test
    fun `the relief note states the three conditions the clause prints, not four`() {
        assertTrue("the note must print the clause's three conditions: $notes", notes.contains("three conditions"))
        assertFalse("the clause prints three conditions, so four may not be claimed: $notes", notes.contains("four conditions"))
        assertTrue("the Arabic sentence must carry the same count: $notes", notes.contains("ثلاثة شروط"))
    }

    @Test
    fun `the note says which of the three the page cannot establish`() {
        assertTrue("two of the three are established here: $notes", notes.contains("two of the three"))
        assertTrue("the one it cannot establish is named: $notes", notes.contains("primary moments"))
        // The condition the page cannot test is the provenance of the moment, and the note must say so rather than
        // claim the condition holds.
        assertTrue("the page must say it cannot establish where the moment came from: $notes",
            notes.contains("cannot establish where the entered moments came from"))
    }
}
