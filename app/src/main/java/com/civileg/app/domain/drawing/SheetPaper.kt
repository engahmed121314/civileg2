package com.civileg.app.domain.drawing

import kotlin.math.max

/**
 * A sheet is a piece of paper.
 *
 * Until now every sheet in this app was laid out in model millimetres and then shrunk onto the page by whatever the
 * PDF happened to do with it, which put the beam sheet's body text at 0.95 mm on A4 and the footing sheet's at
 * 1.3 mm - decoration, not a drawing. Drafting does the opposite: the paper size is fixed, the geometry is scaled
 * into it at a plot scale the sheet prints, and the text is set in paper millimetres so it reads at any scale.
 *
 * This is that frame, and it is one value at the top: the paper. Everything else is computed from it, so changing the
 * size is changing one constant rather than sixteen call sites.
 */
object SheetPaper {

    /** A sheet of paper, in paper millimetres. */
    data class Paper(val name: String, val widthMm: Double, val heightMm: Double)

    /** A4, landscape. Kept because sheets and tests still name it; the sheet the app prints is [SHEET]. */
    val A4_LANDSCAPE = Paper("A4 landscape", 297.0, 210.0)
    val A4_PORTRAIT = Paper("A4 portrait", 210.0, 297.0)

    /** A3, landscape: the same aspect ratio as A4, one size up. */
    val A3_LANDSCAPE = Paper("A3 landscape", 420.0, 297.0)

    /**
     * The paper every sheet in this app prints on.
     *
     * The owner chose A3 on 2026-12-19 for the sheets that carry reinforcement details - a section and its bars at a
     * readable size do not fit an A4 width - and asked for fewer written sentences on the paper at the same time.
     *
     * Nothing that measures a sheet may name a size of its own: the fit, the margins, the band shares, the title
     * block and the paper check all read this, so the paper is one line here and every sheet follows it. A sheet that
     * printed A4 while the app said A3 would be a sheet whose scale cannot be measured.
     */
    val SHEET = A3_LANDSCAPE

    /** The sizes this app prints, so a checker can require a declared size to be one of them. */
    val PRINTED = listOf(SHEET)

    /** Paper millimetres a sheet keeps clear at each edge. */
    const val MARGIN_MM = 10.0

    /** Text sizes in paper millimetres: body and one size up for headings. They do not vary with the plot scale. */
    const val BODY_TEXT_MM = 2.5
    const val HEADING_TEXT_MM = 3.5

    /**
     * A size in the sheet's body text, as a multiple of [BODY_TEXT_MM].
     *
     * The note block's line pitch, schedule row, cell baseline and block foot are multiples of the body size rather
     * than millimetres of their own, so the block follows the one constant the sheet is set in. At today's 2.5 mm those
     * multiples are exactly the literals the block used to carry: 1.8 is 4.5, 2.0 is 5.0, 1.5 is 3.75, 2.4 is 6.0 and
     * 1.6 is 4.0, and 0.8 is the 2.0 mm advance the wrapped line was counted at.
     */
    fun bodyTextMm(multiple: Double): Double = BODY_TEXT_MM * multiple

    /** The drafting scales a sheet may print, as denominators. */
    val STANDARD_SCALES = listOf(1, 2, 5, 10, 20, 25, 50, 100, 200, 250, 500, 1000, 2000)

    /**
     * A model drawn at [denominator] and the size it then takes on the paper.
     *
     * [modelMmPerPaperMm] is the factor the drawing is laid out in model millimetres with: a text height set in the
     * model to `BODY_TEXT_MM * modelMmPerPaperMm` prints at [BODY_TEXT_MM] on the paper whatever the scale is.
     */
    data class Fit(
        val paper: Paper,
        val denominator: Int,
        val drawingWidthMm: Double,
        val drawingHeightMm: Double,
        val modelMmPerPaperMm: Double
    ) {
        /** What the sheet prints in its title block. A drawing that does not state its scale cannot be measured. */
        val scaleLabel: String get() = "1:$denominator"

        /** The height a text must have in the model to print at [paperMm]. */
        fun modelTextMm(paperMm: Double): Double = paperMm * modelMmPerPaperMm
    }

    /**
     * Fits a model of [modelWidthMm] x [modelHeightMm] onto [paper] inside its margins, at a standard scale.
     *
     * The scale snaps UP to the next standard denominator, never down: a larger denominator always fits, and printing
     * 1:23.7 instead of 1:25 is a number nobody can measure off the page with a rule.
     */
    fun fit(paper: Paper, modelWidthMm: Double, modelHeightMm: Double): Fit =
        fit(paper, modelWidthMm, modelHeightMm, paper.widthMm - 2.0 * MARGIN_MM, paper.heightMm - 2.0 * MARGIN_MM)

    /**
     * The same fit against less paper than the sheet's own margins leave.
     *
     * A sheet that keeps a column for something other than the drawing - a bar panel, a schedule - fits the drawing into
     * what is left, so the scale it prints at comes from the drawing alone and not from the column beside it. When the
     * column is inside the extent being fitted, its width and the scale that decides its width feed back into each
     * other, and a caller can end up setting text for a scale the sheet does not print at.
     *
     * Passing the sheet's own usable width and height gives exactly the result of the three-argument call.
     */
    fun fit(paper: Paper, modelWidthMm: Double, modelHeightMm: Double, usableWidthMm: Double, usableHeightMm: Double): Fit {
        require(modelWidthMm > 0.0 && modelHeightMm > 0.0) { "a sheet needs a model with a size" }
        require(usableWidthMm > 0.0 && usableHeightMm > 0.0) { "a column that leaves no paper is not a column" }
        val availW = usableWidthMm
        val availH = usableHeightMm
        val needed = max(modelWidthMm / availW, modelHeightMm / availH)
        val denominator = STANDARD_SCALES.firstOrNull { it >= needed } ?: (((needed / 1000.0).toInt() + 1) * 1000)
        return Fit(
            paper = paper,
            denominator = denominator,
            drawingWidthMm = modelWidthMm / denominator,
            drawingHeightMm = modelHeightMm / denominator,
            modelMmPerPaperMm = denominator.toDouble()
        )
    }
}
