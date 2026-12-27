package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper

/**
 * The scale an `a4Notes` sheet fits at, and the band it reserves under the drawing there.
 *
 * This lived inside `a4Notes`, where only the door could ask it. A sheet that draws a bar panel before the door runs
 * needs the same answer first: the panel grows to hold captions set in the paper's body size, and the door fits the
 * sheet from the extents that panel leaves behind. A caller reimplementing the rule would fit a scale the door never
 * chooses, and a finer scale prints the panel's captions under the 2.0 mm floor the paper check asserts.
 *
 * It is a separate file with one dependency - [SheetPaper] - so the rule can be exercised without Android: the
 * equivalence to the expression it was extracted from is checked by `A4NotesPaperScaleEquivalence` in the test source
 * set, over a grid of extents, gaps, schedule widths and line counts.
 */
object A4NotesPaperScale {

    /**
     * The band reserved under the drawing at denominator [denominator], in paper millimetres.
     *
     * The title lines, the wrapped notes and the schedule table are all set in the paper's body size, so the band is
     * the same number of paper millimetres whatever the element measures.
     */
    fun reservedHeightMm(titleLineCount: Int, noteLineCount: Int, tableHeightMm: Double): Double =
        SheetPaper.bodyTextMm(1.6) + SheetPaper.bodyTextMm(1.8) * titleLineCount +
            SheetPaper.bodyTextMm(1.8) * noteLineCount + SheetPaper.bodyTextMm(2.4) + tableHeightMm

    /**
     * The standard scale an `a4Notes` sheet fits at, or null when nothing in the family fits.
     *
     * The two terms are the door's own: the width the drawing and the schedule's columns need, and the height the
     * drawing plus its reserved band needs, both against the paper inside its margins.
     */
    fun scale(
        left: Double, right: Double, bottom: Double, top: Double, topGap: Double,
        scheduleWidthMm: Double, titleLineCount: Int, noteLineCount: Int, tableHeightMm: Double
    ): Int? {
        val paper = SheetPaper.SHEET
        val usableWidth = paper.widthMm - 2 * SheetPaper.MARGIN_MM
        val usableHeight = paper.heightMm - 2 * SheetPaper.MARGIN_MM
        return SheetPaper.STANDARD_SCALES.firstOrNull {
            maxOf((right - left) / it, scheduleWidthMm) <= usableWidth - SheetPaper.bodyTextMm(1.6) &&
                (top - bottom + topGap) / it +
                reservedHeightMm(titleLineCount, noteLineCount, tableHeightMm) <= usableHeight
        }
    }
}
