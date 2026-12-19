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

    /** A4, landscape: the size the owner asked for, and the only one in use. A3 or A1 is one line here. */
    val A4_LANDSCAPE = Paper("A4 landscape", 297.0, 210.0)
    val A4_PORTRAIT = Paper("A4 portrait", 210.0, 297.0)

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
     * The paper at a scale that has already been chosen: the caller's own rule picked the denominator and laid the
     * sheet out at it, and this turns that one decision into the paper everything else is measured from.
     *
     * [Fit.drawingWidthMm] and [Fit.modelMmPerPaperMm] follow the denominator given, so a text set in the model at
     * `BODY_TEXT_MM * denominator` prints at [BODY_TEXT_MM] whatever scale the rule picked, the frame is the paper's
     * real size at that scale, and the title block's SCALE cell states the scale the layout actually used.
     */
    fun at(paper: Paper, denominator: Int, modelWidthMm: Double, modelHeightMm: Double): Fit {
        require(modelWidthMm > 0.0 && modelHeightMm > 0.0) { "a sheet needs a model with a size" }
        require(denominator > 0) { "a sheet prints at a positive scale" }
        return Fit(
            paper = paper,
            denominator = denominator,
            drawingWidthMm = modelWidthMm / denominator,
            drawingHeightMm = modelHeightMm / denominator,
            modelMmPerPaperMm = denominator.toDouble()
        )
    }

    /**
     * Fits a model of [modelWidthMm] x [modelHeightMm] onto [paper] inside its margins, at a standard scale.
     *
     * The scale snaps UP to the next standard denominator, never down: a larger denominator always fits, and printing
     * 1:23.7 instead of 1:25 is a number nobody can measure off the page with a rule.
     *
     * This answers the block on its own size, which is the right question only when the block is all the caller has.
     * A sheet whose scale is a rule about the DRAWING - the notes band prints at the largest standard scale at which
     * the drawing fills its share of the paper - has already decided the scale and must not have it answered again
     * here: see [at]. Asking this instead is what printed a band laid out at 1:50 at 1:100, with the note text at half
     * the size the sheet sets and the wrap at half the paper's width.
     */
    fun fit(paper: Paper, modelWidthMm: Double, modelHeightMm: Double): Fit {
        require(modelWidthMm > 0.0 && modelHeightMm > 0.0) { "a sheet needs a model with a size" }
        val availW = paper.widthMm - 2.0 * MARGIN_MM
        val availH = paper.heightMm - 2.0 * MARGIN_MM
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
