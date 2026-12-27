package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The extracted a4Notes scale rule chooses the same denominator the door chose before it was extracted.
 *
 * Five sheets fit through `a4Notes` - the strap footing, the retaining wall's second door, the wall opening elevation,
 * the wind load sheet and the wind ECP sheet - and the extraction is only safe if every one of them still picks the
 * number it picked before. This holds the extracted rule against the expression it came from, over a grid wide enough
 * to include every one of those sheets' shapes of extent, and against the property that makes the rule the rule: a
 * larger drawing never gets a finer scale.
 *
 * The original expression, verbatim:
 *
 *     SheetPaper.STANDARD_SCALES.firstOrNull {
 *         maxOf((right - left) / it, widths.sum()) <= usableWidth - SheetPaper.bodyTextMm(1.6) &&
 *             (top - bottom + topGap) / it + reservedHeight(it) <= usableHeight
 *     }
 */
class A4NotesPaperScaleEquivalenceTest {

    /** The rule as it stood inside a4Notes, kept here so the two can be compared rather than described. */
    private fun original(
        left: Double, right: Double, bottom: Double, top: Double, topGap: Double,
        scheduleWidthMm: Double, titleLineCount: Int, noteLineCount: Int, tableHeightMm: Double
    ): Int? {
        val paper = SheetPaper.SHEET
        val usableWidth = paper.widthMm - 2 * SheetPaper.MARGIN_MM
        val usableHeight = paper.heightMm - 2 * SheetPaper.MARGIN_MM
        fun reservedHeight(): Double = SheetPaper.bodyTextMm(1.6) + SheetPaper.bodyTextMm(1.8) * titleLineCount +
            SheetPaper.bodyTextMm(1.8) * noteLineCount + SheetPaper.bodyTextMm(2.4) + tableHeightMm
        return SheetPaper.STANDARD_SCALES.firstOrNull {
            maxOf((right - left) / it, scheduleWidthMm) <= usableWidth - SheetPaper.bodyTextMm(1.6) &&
                (top - bottom + topGap) / it + reservedHeight() <= usableHeight
        }
    }

    @Test
    fun `the extracted rule and the expression it came from agree on every input`() {
        var compared = 0
        for (width in listOf(300.0, 1200.0, 2400.0, 3600.0, 6000.0, 9000.0, 14000.0, 24000.0)) {
            for (height in listOf(200.0, 900.0, 2000.0, 3500.0, 6000.0, 8000.0, 15000.0, 30000.0)) {
                for (topGap in listOf(0.0, 100.0, 400.0, 1200.0)) {
                    for (scheduleWidth in listOf(0.0, 120.0, 190.0, 260.0, 420.0)) {
                        for (titleLines in listOf(6, 8, 10)) {
                            for (noteLines in listOf(0, 3, 9, 18, 40)) {
                                for (tableHeight in listOf(0.0, 12.5, 40.0, 120.0)) {
                                    val left = 0.0
                                    val bottom = 0.0
                                    val right = width
                                    val top = height
                                    val expected = original(left, right, bottom, top, topGap, scheduleWidth, titleLines, noteLines, tableHeight)
                                    val actual = A4NotesPaperScale.scale(left, right, bottom, top, topGap, scheduleWidth, titleLines, noteLines, tableHeight)
                                    assertEquals(
                                        "scale for ${width}x$height, gap $topGap, schedule $scheduleWidth, " +
                                            "$titleLines title lines, $noteLines note lines, table $tableHeight",
                                        expected, actual
                                    )
                                    compared++
                                }
                            }
                        }
                    }
                }
            }
        }
        assertTrue("the grid has to be wide enough to be worth running", compared > 5000)
    }

    @Test
    fun `a larger drawing never gets a finer scale`() {
        val denominators = listOf(2400.0, 4800.0, 7200.0, 9600.0, 14000.0, 20000.0, 30000.0)
            .map { A4NotesPaperScale.scale(0.0, it, 0.0, it * 0.6, 0.0, 0.0, 8, 6, 0.0) ?: Int.MAX_VALUE }
        denominators.zipWithNext().forEach { (coarser, finer) ->
            assertTrue("a bigger drawing cannot print at a finer scale: $denominators", finer >= coarser)
        }
    }

    @Test
    fun `nothing in the family fits a sheet that cannot fit`() {
        val none = A4NotesPaperScale.scale(0.0, 900000.0, 0.0, 900000.0, 0.0, 0.0, 8, 6, 0.0)
        assertEquals(null, none)
    }

    @Test
    fun `the reserved band is the door's own arithmetic`() {
        // 1.6 + 1.8 * 8 + 1.8 * 6 + 2.4 + 40, all in paper millimetres of 2.5.
        val expected = SheetPaper.bodyTextMm(1.6) + SheetPaper.bodyTextMm(1.8) * 8 +
            SheetPaper.bodyTextMm(1.8) * 6 + SheetPaper.bodyTextMm(2.4) + 40.0
        assertEquals(expected, A4NotesPaperScale.reservedHeightMm(8, 6, 40.0), 1e-9)
    }
}
