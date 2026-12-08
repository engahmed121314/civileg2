package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing report's incomplete rows. Three cases, and the reason they are three: a check that
 * did not run and a drawing detail the engine never saw are different statements, so they print as
 * separate rows and a report with both must show both.
 */
class FootingIncompleteRowsTest {

    @Test
    fun `only the assessment is incomplete - one row, and it is the checks row`() {
        val rows = footingIncompleteRows(
            assessmentIncomplete = listOf("Punching shear was not assessed"),
            sheetIncomplete = emptyList(),
        )
        assertEquals(1, rows.size)
        assertEquals("Punching shear was not assessed", rows["Checks that did not run"])
        assertTrue(rows.keys.first() == "Checks that did not run")
    }

    @Test
    fun `only the sheet is incomplete - one row, and it names the drawing data`() {
        val rows = footingIncompleteRows(
            assessmentIncomplete = emptyList(),
            sheetIncomplete = listOf("column starter data"),
        )
        assertEquals(1, rows.size)
        assertEquals("column starter data", rows["Drawing details not defined"])
        assertTrue(rows.keys.first() == "Drawing details not defined")
    }

    @Test
    fun `both are incomplete - two rows, checks first, and neither is merged into the other`() {
        val rows = footingIncompleteRows(
            assessmentIncomplete = listOf("Punching shear was not assessed"),
            sheetIncomplete = listOf("column starter data"),
        )
        assertEquals(2, rows.size)
        assertEquals(listOf("Checks that did not run", "Drawing details not defined"), rows.keys.toList())
        assertEquals("Punching shear was not assessed", rows["Checks that did not run"])
        assertEquals("column starter data", rows["Drawing details not defined"])
    }

    @Test
    fun `neither is incomplete - no rows, not two rows with blank values`() {
        val rows = footingIncompleteRows(assessmentIncomplete = null, sheetIncomplete = emptyList())
        assertTrue(rows.isEmpty())
    }
}
