package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The panel's column is derived from the line it must hold, and it does not move with the scale.
 *
 * The column exists to remove the feedback between a panel's width and the denominator that decides it: the panel keeps
 * a fixed number of paper millimetres, the drawing is fitted into the rest, and both the panel's width and its caption
 * height are that denominator times a paper measurement. Nothing here iterates, so nothing here can fail to settle.
 */
class SheetColumnsTest {

    @Test
    fun `a column holds the line it was derived from, at any denominator`() {
        // A line the schedule prints across its first five columns at the body size. It used to be the total's
        // label, "TOTAL (PRELIMINARY)"; the label now reads TOTAL and states no status, so the line this test derives
        // the column from is the one the row still prints whole.
        val widestLine = "TOTAL"
        val column = SheetColumns.panelColumnMm(widestLine.length)
        // The column is derived from the wider of that line and the caption floor, so what it holds is the floor -
        // 48 characters - and the line it was derived from fits inside it. The first cut of this test asserted the
        // line's own length, which stopped being the answer the moment the floor was introduced.
        assertEquals(
            "the column holds the caption floor, which is wider than the line it was derived from",
            SheetColumns.MIN_CAPTION_CHARS, SheetColumns.holdChars(column)
        )
        assertTrue(
            "the line the column was derived from must fit in it: ${widestLine.length} characters",
            widestLine.length <= SheetColumns.holdChars(column)
        )
        listOf(20, 50, 100, 200).forEach { denominator ->
            val model = SheetColumns.columnModelMm(column, denominator)
            val textModel = widestLine.length * SheetPaper.BODY_TEXT_MM * denominator * SheetColumns.CHAR_ADVANCE
            assertTrue(
                "at 1:$denominator the line must fit inside the column's gutter: line $textModel, column $model",
                textModel <= model - 2.0 * SheetColumns.GUTTER_MM * denominator
            )
        }
    }

    @Test
    fun `the drawing and the panel column fill the paper inside its margins`() {
        val column = SheetColumns.panelColumnMm(19)
        val drawing = SheetColumns.drawingWidthMm(column)
        assertEquals(
            "drawing + panel + two margins must be the paper",
            SheetPaper.SHEET.widthMm,
            drawing + column + 2.0 * SheetPaper.MARGIN_MM,
            1e-9
        )
        assertTrue("the drawing must keep more than half the paper", drawing > SheetPaper.SHEET.widthMm * 0.5)
    }

    @Test
    fun `a sheet with no panel keeps the whole paper`() {
        assertEquals(
            "a sheet that draws no panel fits against the full width inside the margins",
            SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM,
            SheetColumns.drawingWidthMm(0.0),
            1e-9
        )
    }

    @Test
    fun `the column is the caption floor even when every token is short`() {
        val column = SheetColumns.panelColumnMm(4)
        assertEquals(
            "a panel of short tokens still gets the caption floor",
            SheetColumns.MIN_CAPTION_CHARS, SheetColumns.holdChars(column)
        )
        assertTrue("and the drawing still keeps most of the paper", SheetColumns.drawingWidthMm(column) > SheetPaper.SHEET.widthMm * 0.6)
    }

    @Test
    fun `the budget is a round trip`() {
        listOf(1, 12, 24, 40, 80).forEach { chars ->
            assertEquals("chars -> mm -> chars must be stable", chars, SheetColumns.holdChars(SheetColumns.columnMm(chars)))
        }
    }
}
