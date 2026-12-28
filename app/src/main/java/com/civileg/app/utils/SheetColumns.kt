package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper

/**
 * How the sheet's width is divided between the drawing and a bar panel.
 *
 * Today the panel sits inside the extent the sheet's fit measures: `notes(...)` and `a4Notes(...)` both fit from the
 * entities already emitted, and the panel is one of them. So the panel's width and its caption height feed back into
 * the denominator that decides them - the panel is wider at a coarser scale, the wider panel makes the sheet coarser,
 * and round it goes. That feedback is why a caption can be set at a height the sheet does not end up printing at, and
 * it shows up as captions under the 2.0 mm floor on exactly the sheets where the door's notes band pushes the scale one
 * step coarser.
 *
 * The answer is not to converge on the feedback but to remove it: the panel keeps a column of the paper, the drawing is
 * fitted into what is left, and the denominator comes from the drawing alone. A panel at `columnMm * denominator` model
 * millimetres with captions at `BODY_TEXT_MM * denominator` holds the same characters per line at every scale, by
 * construction, whatever the door does with its band.
 *
 * [columnMm] is derived, not chosen: it is the widest line the panel must hold on one line, at body text size, plus its
 * gutter at each side. Changing a caption to something wider than [holdChars] moves the column, and a caller that does
 * so should say why in the commit that widens it.
 */
object SheetColumns {

    /**
     * The advance the DXF writer uses per character, as a multiple of the text height.
     *
     * `DxfExporter.addText` measures a string as `length * 0.62 * height`, and `barShapesPanel` wraps to the same
     * estimate; the column has to be measured with the writer's own factor or a line that fits here still runs over
     * the frame there.
     */
    const val CHAR_ADVANCE = 0.62

    /** Clear space between the column's edge and its text, in paper millimetres, at each side. */
    const val GUTTER_MM = 3.0

    /**
     * The characters a caption needs on one line before it stops reading as a caption.
     *
     * A design choice, stated as one rather than derived, because nothing measures readability. It is bounded by two
     * measurements this row has: the 20 m strip sheet held 24 characters a line at 1:100 and lost a sentence across the
     * wrap, and it held 75 before the captions were paper-sized and read correctly. 48 is the floor between them, and a
     * caller that needs fewer characters than this has a panel that is too narrow rather than a column that is too wide.
     */
    const val MIN_CAPTION_CHARS = 48

    /**
     * The characters a panel column of [columnMm] paper millimetres holds on one line at the sheet's body size.
     *
     * This is the budget: a caption longer than this wraps, which is fine, but a single token longer than this cannot
     * wrap and will cross the frame.
     */
    fun holdChars(columnMm: Double, gutterMm: Double = GUTTER_MM): Int =
        ((columnMm - 2.0 * gutterMm) / (SheetPaper.BODY_TEXT_MM * CHAR_ADVANCE)).toInt().coerceAtLeast(1)

    /** The paper millimetres a column needs to hold [chars] characters on one line at the sheet's body size. */
    fun columnMm(chars: Int, gutterMm: Double = GUTTER_MM): Double =
        chars.coerceAtLeast(1) * SheetPaper.BODY_TEXT_MM * CHAR_ADVANCE + 2.0 * gutterMm

    /**
     * The paper millimetres a panel's column needs: the wider of the longest token it must print on one line (a token
     * cannot wrap, so a column narrower than it runs the text over the frame) and [MIN_CAPTION_CHARS], plus gutters.
     */
    fun panelColumnMm(longestTokenChars: Int, gutterMm: Double = GUTTER_MM): Double =
        columnMm(maxOf(longestTokenChars, MIN_CAPTION_CHARS), gutterMm)

    /** The paper width the drawing keeps once the panel's column is taken out of the sheet inside its margins. */
    fun drawingWidthMm(
        panelColumnMm: Double,
        paper: SheetPaper.Paper = SheetPaper.SHEET
    ): Double = paper.widthMm - 2.0 * SheetPaper.MARGIN_MM - panelColumnMm

    /** The model width a column of [columnMm] paper millimetres occupies at [denominator]. */
    fun columnModelMm(columnMm: Double, denominator: Int): Double = columnMm * denominator
}
