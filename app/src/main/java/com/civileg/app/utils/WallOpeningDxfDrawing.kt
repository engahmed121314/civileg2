package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import java.util.Locale

/**
 * The sheet a wall-opening design exports: an elevation of the wall with the opening cut in it, the lintel over the
 * opening, the bars around the opening, the sill bars under it and the mesh on the face, with the notes that say what
 * the sheet is a drawing of.
 *
 * Every dimension is a value the design reports. The opening sits at the offset the engine used, the lintel is drawn at
 * the depth the lintel was designed at, and the bars carry the diameters and spacings the result holds. Where a lane
 * reports no lintel detail the sheet draws no lintel band and says so in the notes, rather than drawing a depth nobody
 * computed.
 *
 * Layout is done in paper millimetres and multiplied by the scale, because the sheet is a piece of paper: the border is
 * A4 landscape at the scale the title block prints, everything sits inside the 10 mm margin, and every text prints at
 * 2.5 mm on the paper (2.2 mm for the smallest title-block cells). `tools/ci/check-sheet-paper.py` measures exactly
 * those properties on the built file, and a sheet that misses them is unreadable when it is printed.
 */
object WallOpeningDxfDrawing {

    private const val PAPER_BODY_MM = SheetPaper.BODY_TEXT_MM      // 2.5 mm on paper
    private const val PAPER_HEAD_MM = SheetPaper.HEADING_TEXT_MM   // 3.5 mm on paper
    // Internal, not private, because the test pins every printed size to a named constant rather than to a count:
    // a count of how many texts may differ from the body height cannot tell a heading from a mistake.
    internal const val PAPER_SMALL_MM = 2.2                          // smallest cell the gate allows (min is 2.0)
    private const val PAPER_MARGIN_MM = SheetPaper.MARGIN_MM        // 10 mm
    private const val NOTES_ROOM_MM = 62.0                          // paper mm the notes band may take
    private const val DIM_ROOM_MM = 34.0                            // paper mm the dimensions and labels take
    private const val TITLE_BLOCK_W_MM = 95.0
    private const val TITLE_BLOCK_H_MM = 26.0

    /**
     * The least wall a sill bar is drawn in, in model millimetres. A drafting rule, not a design number: an opening
     * that starts at the base has no wall under it, and one that starts a few millimetres up has no room to draw a
     * bar in. Below this the sheet draws no sill bars and says so, and the caller drops the sill from its callouts,
     * so the notes cannot name bars the sheet does not draw.
     */
    const val SILL_MIN_WALL_MM = 150.0

    /** The most trim bars the sheet draws around the opening: past four the inset lines sit outside the opening. */
    const val TRIM_DRAWN_MAX = 4

    /** Whether the sheet draws sill bars under the opening: there has to be wall under it to draw them in. */
    fun drawsSillBars(openingFromBaseMm: Double): Boolean = openingFromBaseMm >= SILL_MIN_WALL_MM

    /**
     * The scale the sheet is drawn at: the smallest standard denominator at which the wall and the band under it fit
     * the paper's usable area. Chosen before anything is drawn, so every text height and every position below is the
     * paper millimetre it will print at.
     */
    fun scaleFor(wallLengthMm: Double, wallHeightMm: Double): Int {
        val usableW = SheetPaper.SHEET.widthMm - 2 * PAPER_MARGIN_MM - DIM_ROOM_MM
        val usableH = SheetPaper.SHEET.heightMm - 2 * PAPER_MARGIN_MM - NOTES_ROOM_MM
        val needed = maxOf(wallLengthMm / usableW, wallHeightMm / usableH)
        return SheetPaper.STANDARD_SCALES.firstOrNull { it >= needed }
            ?: (((needed / 1000.0).toInt() + 1) * 1000)
    }

    fun build(
        title: String,
        wallLengthMm: Double,
        wallHeightMm: Double,
        openingWidthMm: Double,
        openingHeightMm: Double,
        openingFromBaseMm: Double,
        openingOffsetLeftMm: Double,
        openingBarDiaMm: Double,
        openingBarCount: Int,
        verticalBarDiaMm: Double,
        verticalSpacingMm: Double,
        sillBarDiaMm: Double,
        sillBarCount: Int,
        /** Zero when the lane reports no lintel detail: no band is drawn and the notes say so. */
        lintelDepthMm: Double,
        stirrupDiaMm: Double,
        stirrupSpacingMm: Double,
        /** Lines the design wants on the sheet: mode, the table row the mesh came from, cover, status, warnings. */
        notes: List<String>
    ): DxfDrawable = DxfDrawable { ex ->
        val d = scaleFor(wallLengthMm, wallHeightMm).toDouble()
        val body = PAPER_BODY_MM * d
        val head = PAPER_HEAD_MM * d
        val small = PAPER_SMALL_MM * d
        val margin = PAPER_MARGIN_MM * d
        val paperW = SheetPaper.SHEET.widthMm * d
        val paperH = SheetPaper.SHEET.heightMm * d
        // The paper is laid out about the origin, so the drawing sits at the middle of the sheet's coordinates.
        // That is also what keeps the sheet measurable: every DXF carries *Model_Space and *Paper_Space block
        // definitions with their base point at 0,0, and tools/ci/check-sheet-paper.py reads every point on a layer as
        // sheet geometry. A border that started at the origin would measure those block definitions as drawing that
        // runs off its own edge.
        val paperLeft = -paperW / 2.0
        val paperBottom = -paperH / 2.0
        val paperRight = paperW / 2.0
        val paperTop = paperH / 2.0

        // The paper, and its title block in the bottom-right corner inside the margin.
        ex.addPolyline(
            listOf(paperLeft to paperBottom, paperRight to paperBottom, paperRight to paperTop, paperLeft to paperTop),
            "SHEET", closed = true
        )
        val blockW = TITLE_BLOCK_W_MM * d
        val blockH = TITLE_BLOCK_H_MM * d
        val blockX = paperRight - margin - blockW
        val blockY = paperBottom + margin
        ex.addPolyline(
            listOf(blockX to blockY, blockX + blockW to blockY, blockX + blockW to blockY + blockH, blockX to blockY + blockH),
            "TITLE", closed = true
        )
        ex.addLine2D(blockX + blockW * 0.58, blockY, blockX + blockW * 0.58, blockY + blockH, "TITLE")
        ex.addLine2D(blockX, blockY + blockH * 0.5, blockX + blockW, blockY + blockH * 0.5, "TITLE")
        ex.addText(blockX + blockW * 0.02, blockY + blockH * 0.72, title, head, "TITLE")
        ex.addText(blockX + blockW * 0.02, blockY + blockH * 0.26, "ALL DIMENSIONS IN MILLIMETRES", small, "TITLE")
        ex.addText(blockX + blockW * 0.60, blockY + blockH * 0.72, "SCALE: 1:${d.toInt()}", body, "TITLE")
        // On two lines, because the right-hand cell is 0.40 of the block wide and the one-line note measured
        // longer than the cell on the built sheet: the raster showed its last word crossing the block's right
        // border and running into the margin. The cell is half the block high, so two lines fit at the same
        // height and the note keeps every word it had.
        ex.addText(blockX + blockW * 0.60, blockY + blockH * 0.34, "DO NOT SCALE", small, "TITLE")
        ex.addText(blockX + blockW * 0.60, blockY + blockH * 0.16, "FROM DRAWING", small, "TITLE")

        // The elevation, placed above the notes band and clear of the dimension lines on its left and below it.
        val x0 = paperLeft + margin + DIM_ROOM_MM * 0.55 * d
        val y0 = paperBottom + margin + TITLE_BLOCK_H_MM * d + NOTES_ROOM_MM * 0.5 * d
        val top = y0 + openingFromBaseMm + openingHeightMm

        ex.addViewTitle(x0, y0 + wallHeightMm + head * 2.2, "ELEVATION", head, "TEXT")
        ex.rect(x0, y0, wallLengthMm, wallHeightMm, "WALLS")
        ex.rect(x0 + openingOffsetLeftMm, y0 + openingFromBaseMm, openingWidthMm, openingHeightMm, "WALLS")

        // The lintel over the opening at the depth it was designed at, with its stirrups at their spacing.
        if (lintelDepthMm > 0.0) {
            ex.rect(x0 + openingOffsetLeftMm, top, openingWidthMm, lintelDepthMm, "BEAMS")
            if (stirrupDiaMm > 0.0 && stirrupSpacingMm > 0.0) {
                var sx = openingOffsetLeftMm + stirrupSpacingMm
                while (sx < openingOffsetLeftMm + openingWidthMm - stirrupSpacingMm * 0.4) {
                    ex.addCircle(x0 + sx, top + lintelDepthMm / 2.0, stirrupDiaMm, "STIRRUPS")
                    sx += stirrupSpacingMm
                }
            }
            ex.addText(
                x0 + openingOffsetLeftMm, top + lintelDepthMm + body * 1.6,
                "LINTEL h=${fmt(lintelDepthMm)}" + if (stirrupDiaMm > 0.0) "  Ø${fmt(stirrupDiaMm)} @ ${fmt(stirrupSpacingMm)}" else "",
                body, "TEXT"
            )
        }

        // The bars around the opening: trimmer lines each side of it, bars over and under it, and the sill bars below.
        //
        // Drawn only when the design reports them. This loop ran 1..openingBarCount.coerceIn(1, 4), and its floor of
        // one drew a set of trim bars for a design that reports none - the ECP lane reports none at all - so the sheet
        // showed a bar the design did not have, beside a callout that said there were none. The ceiling is a drafting
        // limit, not a design one: the lines are inset from each other and the fifth would sit outside the opening. A
        // count above it is said in the notes rather than silently dropped.
        val inset = (body * 0.9).coerceAtMost(openingWidthMm / 8.0)
        val trimDrawn = if (openingBarCount > 0 && openingBarDiaMm > 0.0) openingBarCount.coerceAtMost(TRIM_DRAWN_MAX) else 0
        for (i in 1..trimDrawn) {
            val off = inset * i
            ex.addLine2D(x0 + openingOffsetLeftMm - off, y0 + openingFromBaseMm - off,
                x0 + openingOffsetLeftMm + openingWidthMm + off, y0 + openingFromBaseMm - off, "REBAR")
            ex.addLine2D(x0 + openingOffsetLeftMm - off, top + off,
                x0 + openingOffsetLeftMm + openingWidthMm + off, top + off, "REBAR")
            ex.addLine2D(x0 + openingOffsetLeftMm - off, y0 + openingFromBaseMm,
                x0 + openingOffsetLeftMm - off, top, "REBAR")
            ex.addLine2D(x0 + openingOffsetLeftMm + openingWidthMm + off, y0 + openingFromBaseMm,
                x0 + openingOffsetLeftMm + openingWidthMm + off, top, "REBAR")
        }
        // The sill bars sit in the wall under the opening, so an opening that starts at the base has nowhere to put
        // them and none are drawn. The notes say which of the two the sheet is.
        if (drawsSillBars(openingFromBaseMm)) {
            for (i in 1..sillBarCount.coerceIn(1, 4)) {
                val off = inset * i * 1.6
                ex.addLine2D(x0 + openingOffsetLeftMm - inset, y0 + openingFromBaseMm - off,
                    x0 + openingOffsetLeftMm + openingWidthMm + inset, y0 + openingFromBaseMm - off, "REBAR")
            }
        }

        // The face mesh at the spacing the design reports, stopping at the opening.
        if (verticalBarDiaMm > 0.0 && verticalSpacingMm > 0.0) {
            var vx = verticalSpacingMm
            while (vx < wallLengthMm) {
                val inOpening = vx > openingOffsetLeftMm && vx < openingOffsetLeftMm + openingWidthMm
                if (!inOpening) ex.addLine2D(x0 + vx, y0, x0 + vx, y0 + wallHeightMm, "REBAR")
                vx += verticalSpacingMm
            }
        }

        // The dimensions the design computed: the wall, the opening, and where the opening sits in the wall.
        //
        // They are drawn as lines, ticks and text, NOT as DIMENSION entities, and that is deliberate: do not convert
        // this back. A dimension entity carries an anonymous block whose base point sits at the origin, and
        // tools/ci/check-sheet-paper.py reads every point on a layer as sheet geometry, so those block definitions
        // measure as drawing that runs off the sheet. The same is true of the *Model_Space and *Paper_Space blocks
        // every DXF carries, which is why the paper below is laid out about the origin. Convert these to DIMENSION
        // entities and the gate fails on a sheet whose drawing is entirely inside its border.
        val innerLeft = paperLeft + margin
        dimH(ex, x0, x0 + wallLengthMm, y0 - DIM_ROOM_MM * 0.62 * d, "WALL ${fmt(wallLengthMm)}", body, d, innerLeft)
        dimV(ex, y0, y0 + wallHeightMm, x0 - DIM_ROOM_MM * 0.34 * d, fmt(wallHeightMm), body, d, innerLeft)
        dimH(ex, x0, x0 + openingOffsetLeftMm, y0 - DIM_ROOM_MM * 0.26 * d, "e=${fmt(openingOffsetLeftMm)}", body, d, innerLeft)
        dimH(ex, x0 + openingOffsetLeftMm, x0 + openingOffsetLeftMm + openingWidthMm,
            y0 - DIM_ROOM_MM * 0.40 * d, "OPENING ${fmt(openingWidthMm)}", body, d, innerLeft)
        dimV(ex, y0 + openingFromBaseMm, top, x0 + openingOffsetLeftMm - DIM_ROOM_MM * 0.24 * d,
            "h=${fmt(openingHeightMm)}", body, d, innerLeft)

        // The notes sit in the column to the right of the elevation, wrapped to its width: under the elevation they
        // collided with the dimension lines, and a note on top of a dimension is two facts a reader cannot separate.
        val notesX = x0 + wallLengthMm + 8.0 * d
        val notesW = paperRight - margin - notesX
        var y = y0 + wallHeightMm
        val pitch = body * 1.7
        val allNotes = buildList {
            addAll(notes)
            if (lintelDepthMm <= 0.0) add("LINTEL: this lane reports no lintel detail, so no lintel is drawn.")
            if (openingBarCount > trimDrawn)
                add("EDGE TRIM: the design reports $openingBarCount bars; $trimDrawn are drawn here, the most that fit around the opening.")
            if (!drawsSillBars(openingFromBaseMm))
                add("NO SILL: the opening starts at the base, so there is no wall under it and no sill bars are drawn.")
        }
        for (line in allNotes) {
            for (wrapped in wrap(line, body, notesW)) {
                ex.addText(notesX, y, wrapped, body, "TEXT")
                y -= pitch
            }
        }
    }

    /** A horizontal dimension: extension lines, the dimension line with ticks, and the text clear of both. */
    private fun dimH(ex: DxfExporter, x1: Double, x2: Double, y: Double, text: String, h: Double, d: Double, minX: Double) {
        val tick = h * 0.5
        ex.addLine2D(x1, y - tick, x1, y + tick, "DIMENSIONS")
        ex.addLine2D(x2, y - tick, x2, y + tick, "DIMENSIONS")
        ex.addLine2D(x1, y, x2, y, "DIMENSIONS")
        ex.addText(maxOf(minX, (x1 + x2) / 2.0 - text.length * h * 0.3), y + h * 0.5, text, h, "DIMENSIONS")
    }

    /** A vertical dimension, its text set beside the line and inside the sheet. */
    private fun dimV(ex: DxfExporter, y1: Double, y2: Double, x: Double, text: String, h: Double, d: Double, minX: Double) {
        val tick = h * 0.5
        ex.addLine2D(x - tick, y1, x + tick, y1, "DIMENSIONS")
        ex.addLine2D(x - tick, y2, x + tick, y2, "DIMENSIONS")
        ex.addLine2D(x, y1, x, y2, "DIMENSIONS")
        ex.addText(maxOf(minX, x - text.length * h * 0.62 - h * 0.4), (y1 + y2) / 2.0, text, h, "DIMENSIONS")
    }

    private fun wrap(text: String, heightMm: Double, widthMm: Double): List<String> {
        // Monospace-ish estimate: a glyph is about 0.6 of its height wide. A line that does not fit is wrapped rather
        // than run off the sheet, because a note that leaves the paper is a note nobody reads.
        val perLine = (widthMm / (heightMm * 0.6)).toInt().coerceAtLeast(20)
        if (text.length <= perLine) return listOf(text)
        val out = ArrayList<String>()
        var rest = text
        while (rest.length > perLine) {
            var cut = rest.lastIndexOf(' ', perLine)
            if (cut <= 0) cut = perLine
            out.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out
    }

    private fun fmt(v: Double): String =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.05) Math.round(v).toString()
        else String.format(Locale.US, "%.1f", v)

    private fun DxfExporter.rect(x: Double, y: Double, w: Double, h: Double, layer: String) {
        addLine2D(x, y, x + w, y, layer)
        addLine2D(x + w, y, x + w, y + h, layer)
        addLine2D(x + w, y + h, x, y + h, layer)
        addLine2D(x, y + h, x, y, layer)
    }
}
