package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper

/**
 * How wide a bar panel is, and how tall, at the scale its sheet prints at.
 *
 * A panel's captions are set in paper millimetres: [SheetPaper.BODY_TEXT_MM] times the denominator, so they read the
 * same on the page at any plot scale. Its width used to be a fraction of the element - `maxOf(2400.0, lxMm * 0.5)` on
 * the slab, `(lengthMm * 0.35).coerceIn(1800.0, 4200.0)` on the strip - and the two do not go together: on a 20 m
 * strip fitted at 1:100, captions of 250 model mm inside a 4200 mm panel leave 24 characters a line, where the same
 * panel held 75 before the captions were paper-sized. A caption set in 24-character fragments is not a caption, and on
 * that sheet it also broke a sentence in two so the sheet no longer carried it.
 *
 * So the width comes from the paper too: [SHARE_OF_PAPER_WIDTH] of the sheet's width, converted to model millimetres at
 * the denominator the sheet fits at. Both the width and the caption height then scale with the same denominator, and
 * the number of characters a caption line holds is the same at every scale - which is the property this file exists to
 * make true and [BarPanelLayoutTest] holds it to.
 *
 * The denominator is not an input the caller has: the panel is part of the sheet the fit measures, so the width depends
 * on the denominator and the denominator on the sheet width that includes the width. [fit] solves that rather than
 * taking a guess - see its own note.
 */
object BarPanelLayout {

    /** The share of the paper's width the panel keeps. 0.30 of 420 mm is 126 mm, which holds about 75 characters. */
    const val SHARE_OF_PAPER_WIDTH = 0.30

    /** A panel's own measurements: the row height it steps by and the frame it occupies, in model mm. */
    data class Geometry(val th: Double, val rowH: Double, val tableH: Double, val frameH: Double)

    /** A panel's width and caption height, and the denominator they were solved at. */
    data class Fit(val denominator: Int, val widthMm: Double, val labelHeightMm: Double)

    /** The width a panel needs at [denominator], in model mm: a fixed share of the paper, scaled to the sheet. */
    fun widthMm(denominator: Int, shareOfPaperWidth: Double = SHARE_OF_PAPER_WIDTH): Double =
        SheetPaper.SHEET.widthMm * shareOfPaperWidth * denominator

    /** The caption height a panel needs at [denominator], in model mm: the paper's body size, scaled to the sheet. */
    fun labelHeightMm(denominator: Int): Double = SheetPaper.BODY_TEXT_MM * denominator

    /**
     * How tall the panel draws itself for a given caption height.
     *
     * A panel whose captions are the paper's body size is several times taller than one that sets them at its own
     * `th * 0.55`, and the sheet it sits on is fitted to the paper after the panel is drawn - so a caller that asks for
     * paper-sized captions has to know the frame height while it can still change the sheet.
     */
    fun geometry(
        width: Double, height: Double, rowCount: Int, labelHeightMm: Double, headExtra: Double
    ): Geometry {
        val th = (width / 28.0).coerceIn(22.0, 150.0)
        val labelH = if (labelHeightMm > 0.0) labelHeightMm else th * 0.55
        val rowH = th * 1.7
        val tableH = rowH * (rowCount + 2) + th
        val frameH = if (labelHeightMm > 0.0)
            maxOf(height, th * 2.0 + tableH + rowCount * labelH * 6.5 + headExtra)
        else height
        return Geometry(th, rowH, tableH, frameH)
    }

    /** How many times [fit] may step the denominator before it stops. Each pass can only raise it. */
    const val MAX_FIT_PASSES = 3

    /**
     * The denominator a sheet carrying this panel fits at, with the width and caption height that denominator implies.
     *
     * The panel is inside the sheet the fit measures, so the width depends on the denominator and the denominator on the
     * width. It is solved by stepping rather than by taking a guess: start at the scale the drawing alone fits at, widen
     * the panel to that scale, and if the wider sheet needs a coarser scale, take that one and widen again. A pass can
     * only raise the denominator, so the sequence is monotone and cannot oscillate, and it settles in at most
     * [MAX_FIT_PASSES] passes on the shapes this app draws.
     *
     * [panelLeftMm] is the drawing's right edge - where the panel starts. [panelTopMm] is the y the panel hangs from, and
     * anything the panel cannot hold above [sheetHeightMm] grows the sheet downward.
     */
    fun fit(
        panelLeftMm: Double,
        sheetHeightMm: Double,
        panelTopMm: Double,
        rowCount: Int,
        shareOfPaperWidth: Double = SHARE_OF_PAPER_WIDTH
    ): Fit {
        var denominator = SheetPaper.fit(SheetPaper.SHEET, panelLeftMm, sheetHeightMm).denominator
        var width = widthMm(denominator, shareOfPaperWidth)
        var label = labelHeightMm(denominator)
        repeat(MAX_FIT_PASSES) {
            val frameH = geometry(width, panelTopMm, rowCount, label, 0.0).frameH
            val sheetH = sheetHeightMm + maxOf(0.0, frameH - panelTopMm)
            val next = SheetPaper.fit(SheetPaper.SHEET, panelLeftMm + width, sheetH).denominator
            if (next == denominator) return Fit(denominator, width, label)
            denominator = next
            width = widthMm(denominator, shareOfPaperWidth)
            label = labelHeightMm(denominator)
        }
        return Fit(denominator, width, label)
    }
}
