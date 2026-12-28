package com.civileg.app.domain.drawing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The frame that makes a sheet a piece of paper.
 *
 * The numbers here are the ones measured off the sheets that ship: the footing sheet is 6100 x 13100 model mm and the
 * beam sheet 8025 x 9368. On A4 landscape inside 10 mm margins that leaves 277 x 190 mm, so the footing needs 13100 /
 * 190 = 68.9 and the beam needs 8025 / 277 = 29.0 - and both snap up to a scale a person can read off the paper.
 */
class SheetPaperTest {

    @Test
    fun theFootingSheetFitsA4LandscapeAtOneToOneHundred() {
        val fit = SheetPaper.fit(SheetPaper.A4_LANDSCAPE, 6100.0, 13100.0)
        assertEquals(100, fit.denominator)
        assertEquals("1:100", fit.scaleLabel)
        assertEquals(61.0, fit.drawingWidthMm, 0.01)
        assertEquals(131.0, fit.drawingHeightMm, 0.01)
        assertTrue("the drawing must fit inside the margins", fit.drawingWidthMm <= 277.0 && fit.drawingHeightMm <= 190.0)
    }

    @Test
    fun theBeamSheetFitsA4LandscapeAtOneToFifty() {
        val fit = SheetPaper.fit(SheetPaper.A4_LANDSCAPE, 8025.0, 9368.0)
        assertEquals(50, fit.denominator)
        assertEquals(160.5, fit.drawingWidthMm, 0.01)
        assertEquals(187.36, fit.drawingHeightMm, 0.01)
        assertTrue(fit.drawingWidthMm <= 277.0 && fit.drawingHeightMm <= 190.0)
    }

    @Test
    fun textIsSetInPaperMillimetresWhateverTheScaleIs() {
        val footing = SheetPaper.fit(SheetPaper.A4_LANDSCAPE, 6100.0, 13100.0)
        assertEquals(250.0, footing.modelTextMm(SheetPaper.BODY_TEXT_MM), 0.01)
        assertEquals(350.0, footing.modelTextMm(SheetPaper.HEADING_TEXT_MM), 0.01)
        val beam = SheetPaper.fit(SheetPaper.A4_LANDSCAPE, 8025.0, 9368.0)
        assertEquals(125.0, beam.modelTextMm(SheetPaper.BODY_TEXT_MM), 0.01)
    }

    @Test
    fun theScaleNeverSnapsDownPastWhatFits() {
        // A model that needs 1:23.7 gets 1:25, not 1:20: a bigger denominator always fits, a smaller one clips.
        val fit = SheetPaper.fit(SheetPaper.A4_LANDSCAPE, 277.0 * 23.7, 100.0)
        assertEquals(25, fit.denominator)
        assertTrue(fit.drawingWidthMm <= 277.0)
    }

    @Test
    fun fittingIntoLessPaperThanTheMarginsLeaveGivesACoarserScale() {
        // A sheet that keeps a column for a bar panel fits the drawing into what is left, so the scale comes from the
        // drawing alone. The column never makes the drawing finer, and it is exactly the full width that reproduces the
        // plain fit - which is what makes it safe to put under a door every sheet already uses.
        val plain = SheetPaper.fit(SheetPaper.SHEET, 32000.0, 9000.0)
        val fullWidth = SheetPaper.fit(
            SheetPaper.SHEET, 32000.0, 9000.0,
            SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM,
            SheetPaper.SHEET.heightMm - 2.0 * SheetPaper.MARGIN_MM
        )
        assertEquals("the full usable width must reproduce the plain fit", plain.denominator, fullWidth.denominator)
        assertEquals("32000 mm on 400 mm of paper is 1:100", 100, plain.denominator)

        val withColumn = SheetPaper.fit(
            SheetPaper.SHEET, 32000.0, 9000.0,
            SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM - 80.4,
            SheetPaper.SHEET.heightMm - 2.0 * SheetPaper.MARGIN_MM
        )
        assertTrue(
            "a column can only make the drawing coarser, never finer: plain ${plain.denominator}, column ${withColumn.denominator}",
            withColumn.denominator >= plain.denominator
        )
        assertEquals("an 80.4 mm column takes the drawing past 1:100 into 1:200", 200, withColumn.denominator)
    }
}
