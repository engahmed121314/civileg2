package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper

/**
 * The scale a sheet is drawn at, and the one conversion every sheet needs.
 *
 * A sheet is laid out in model millimetres - a 6 m panel is 6000 units - and the paper it prints on is 400 by 277
 * millimetres. The shared paper in ElementDxfDrawings fits the drawing to the page by dividing it by a denominator, so
 * everything the drawing emits, text included, is divided by that denominator on its way to paper. A builder that sets
 * its text height as a fraction of the drawing - the waffle sheet used `max(width, height) / 95` - therefore prints
 * that text at a fraction of the drawing's paper size, which on a page that needs 1:50 is 0.65 mm: decoration, not
 * annotation.
 *
 * The fix is one number per sheet. [scaleFor] is the smallest standard scale at which the sheet's model fits the paper,
 * which is the same denominator the shared fit will choose from the same content, so the two agree by construction.
 * [at] turns a paper millimetre into the model millimetres that print at it at that scale. A builder that uses both
 * states its text in paper millimetres - 2.5 for body text, which is the size the sheet promises - and the text prints
 * at that size whatever the page needs to fit.
 *
 * The height reserve is deliberate: [scaleFor] leaves the notes band half the paper rather than fitting the drawing to
 * the whole of it, because the band is drawn under the drawing and the fit sees both. Without the reserve a sheet whose
 * band is deeper than its drawing would be fitted at a larger denominator than the one its text was sized at, and the
 * text would print smaller than the 2.5 mm it asked for - the defect this exists to remove, in a milder form.
 */
object PaperSheet {

    /** Body text on paper, millimetres. The size [SheetPaper] sets and the legibility floor every sheet is held to. */
    const val BODY_MM = SheetPaper.BODY_TEXT_MM

    /**
     * The smallest standard scale at which a [widthMm] by [heightMm] model fits the paper's usable area, with the notes
     * band's half of the height reserved.
     */
    fun scaleFor(widthMm: Double, heightMm: Double): Int {
        if (widthMm <= 0.0 || heightMm <= 0.0) return SheetPaper.STANDARD_SCALES.first()
        val usableW = SheetPaper.SHEET.widthMm - 2.0 * SheetPaper.MARGIN_MM
        val usableH = (SheetPaper.SHEET.heightMm - 2.0 * SheetPaper.MARGIN_MM) * 0.5
        return SheetPaper.STANDARD_SCALES.firstOrNull { widthMm / it <= usableW && heightMm / it <= usableH }
            ?: SheetPaper.STANDARD_SCALES.last()
    }

    /** [paperMm] on paper, as the model millimetres that print at it at [scale]. */
    fun at(paperMm: Double, scale: Int): Double = paperMm * scale
}
