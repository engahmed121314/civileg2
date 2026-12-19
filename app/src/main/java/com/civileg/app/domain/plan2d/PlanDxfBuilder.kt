package com.civileg.app.domain.plan2d

import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.DxfExporter

/**
 * Writes the plan as DXF: grid lines with axis labels, span dimensions and overall
 * dimensions, column outlines, footing outlines with one horizontal and one vertical
 * dimension each, marks, and a legend with one row per type actually placed.
 * English-only text. Element sizes come from the design results already computed in
 * [PlanQuantities]; nothing is re-derived here and no size is ever invented:
 * an element whose design call failed gets a cross marker labelled DESIGN FAILED,
 * and an element whose design result is not a confirmed pass is drawn on the
 * UNCONFIRMED layer with a NOT CONFIRMED label, never as a plain rectangle.
 *
 * Footings are drawn centred on their grid node, as the engine designs them.
 */
class PlanDxfBuilder(
    private val state: PlanState,
    private val columnSizes: Map<String, Pair<Double, Double>>,
    private val footingSizes: Map<String, Pair<Double, Double>>,
    /** Marks of placed elements whose design result is not a confirmed pass (see [PlanQuantities.ElementRow.designConfirmed]). */
    private val unconfirmedMarks: Set<String> = emptySet(),
    private val title: String = "PLAN - COLUMNS AND FOOTINGS",
    /** When present, a quantities schedule is drawn below the plan so the sheet equals the table. */
    private val quantities: PlanQuantities.PlanQuantityTable? = null
) : DxfDrawable {

    override fun exportToDxf(exporter: DxfExporter) {
        // A plan with no grid has nothing to draw: no grid lines, no dimension chains, and no plan corners for the title
        // block, legend and schedule to be placed against. Refused here, by name, instead of failing on xs.first() or
        // ys.last() further down, so every caller - the page, a test fixture, a future exporter - gets the same
        // sentence rather than a NoSuchElementException from a line that says nothing about the grid.
        require(!state.grid.isEmpty) { "the plan has no grid to export" }
        val xs = state.grid.xLines
        val ys = state.grid.yLines
        // A plan with no bay in a direction has no lines, and a drawing of it would be a sheet of nothing. The export
        // button reports this message rather than writing a DXF that claims a grid.
        require(xs.isNotEmpty() && ys.isNotEmpty()) {
            "the plan has no grid: a drawing needs at least one bay in each direction"
        }

        // The page gets a scale, and the scale is what bounds the paper.
        //
        // This sheet used to have neither. Its border was addSheetFrame, which widens to whatever was drawn and hangs
        // its title block under it, and the caller passed no scale, so the title block printed NTS and the sheet was as
        // tall as its content happened to be. On this branch that showed up as a sheet that lost 3,875 model units of
        // height and a schedule that stayed at a fixed y: 23 pairs of text printed over text.
        //
        // The fit is the same one the element sheets use, in the same units: the smallest standard denominator at which
        // the drawing, its dimensions, the legend, the schedule and the notes all land inside A4 less its margins. What
        // the denominator changes is the text height - SheetPaper.BODY_TEXT_MM prints at 2.5 mm on the paper whatever
        // the scale - so every gap written as a multiple of textH is a paper size, and the model the fit measures is
        // the model the sheet prints.
        val fit = fitDenominator(xs, ys)
        drawSheet(exporter, xs, ys, fit)
        if (fit != null) {
            // The border IS the paper: A4 at the fitted scale, placed so the content sits inside it with the margin.
            // Nothing here measures the content to decide the border's size - the fit already proved the content
            // fits, and a border that grew to enclose whatever it was given would be the defect this replaces.
            val margin = SheetPaper.MARGIN_MM * fit
            exporter.addA4SheetFrame(exporter.contentMinX() - margin, exporter.contentMinY() - margin, fit, titleLines(fit))
        } else {
            // No standard scale holds this plan and its schedule on one A4. The sheet keeps the drawing at the size it
            // was drawn and says so, rather than printing a scale it does not have or a schedule with no room.
            exporter.addSheetFrame(xs.last(), ys.last(), title, subtitle = "2D PLAN")
        }
    }

    private val paper = SheetPaper.A4_LANDSCAPE

    /** The title block's height on the paper: the band the paper frame reserves at its bottom edge. */
    private val TITLE_BLOCK_MM = 30.0

    private fun usableWidthMm(denominator: Int): Double =
        (paper.widthMm - 2.0 * SheetPaper.MARGIN_MM) * denominator

    private fun usableHeightMm(denominator: Int): Double =
        (paper.heightMm - 2.0 * SheetPaper.MARGIN_MM) * denominator

    private fun titleLines(denominator: Int): List<String> = listOf(
        title,
        "2D PLAN",
        "SCALE: 1:$denominator",
        "ALL DIMENSIONS IN MILLIMETRES",
        "DO NOT SCALE FROM DRAWING"
    )

    /**
     * The smallest standard denominator this plan fits A4 at, or null when none does.
     *
     * Each candidate is drawn into a throwaway exporter and measured, because the extent is what the drawing actually
     * produced - the legend, the dimension chains and the schedule's own rows included - and not a size computed
     * beside it. A candidate whose schedule had to be dropped is not a fit: the sheet would print a scale and lose
     * rows to it.
     */
    private fun fitDenominator(xs: List<Double>, ys: List<Double>): Int? {
        for (denominator in SheetPaper.STANDARD_SCALES) {
            val probe = DxfExporter()
            if (!drawSheet(probe, xs, ys, denominator)) continue
            val w = probe.contentMaxX() - probe.contentMinX()
            val h = probe.contentMaxY() - probe.contentMinY()
            if (w <= usableWidthMm(denominator) && h <= usableHeightMm(denominator)) return denominator
        }
        return null
    }

    /**
     * Draws the sheet at [denominator], or at the drawing's own size when it is null.
     *
     * Returns false when the schedule could not be laid out at that scale even at its smallest legible row step, so a
     * caller fitting the paper can reject the candidate instead of printing a sheet with rows missing.
     */
    private fun drawSheet(exporter: DxfExporter, xs: List<Double>, ys: List<Double>, denominator: Int?): Boolean {
        val textH = if (denominator != null) SheetPaper.BODY_TEXT_MM * denominator else 150.0
        // Every offset below is a multiple of the text height, so it is a paper size: 10 text heights of overhang on
        // the grid, 500/150 for a dimension offset. At a fitted scale they all follow the paper.
        val ext = textH * 10.0

        // Grid lines and labels (X axes A, B, C ...; Y axes 1, 2, 3 ...)
        xs.forEachIndexed { i, x ->
            exporter.addLine2D(x, ys.first() - ext, x, ys.last() + ext, "GRID")
            exporter.addText(x - textH / 2, ys.last() + ext + 100.0, axisLetter(i), textH, "TEXT")
        }
        ys.forEachIndexed { j, y ->
            exporter.addLine2D(xs.first() - ext, y, xs.last() + ext, y, "GRID")
            exporter.addText(xs.first() - ext - 400.0, y - textH / 2, (j + 1).toString(), textH, "TEXT")
        }

        // Span dimensions below the plan (X) and left of the plan (Y).
        // offset = 500: the exporter sizes the dimension number at 28% of the offset, so 500 keeps
        // the numbers at the axis-label size (~140 mm) instead of the unreadable 17 mm the default 60 gives.
        for (i in 0 until xs.size - 1) {
            exporter.addDimensionH(xs[i], xs[i + 1], ys.first() - ext - 600.0, fmt(xs[i + 1] - xs[i]), "DIMS", offset = 500.0)
        }
        for (j in 0 until ys.size - 1) {
            exporter.addDimensionV(ys[j], ys[j + 1], xs.first() - ext - 900.0, fmt(ys[j + 1] - ys[j]), "DIMS", offset = 500.0)
        }

        // Overall dimensions outside the span dimensions; each total is the sum of the spans.
        if (xs.size > 1) {
            exporter.addDimensionH(xs.first(), xs.last(), ys.first() - ext - 1200.0, fmt(xs.last() - xs.first()), "DIMS", offset = 500.0)
        }
        if (ys.size > 1) {
            exporter.addDimensionV(ys.first(), ys.last(), xs.first() - ext - 1500.0, fmt(ys.last() - ys.first()), "DIMS", offset = 500.0)
        }

        // Rooms of the storey this sheet is drawn for, under the structure so a column on a corner reads on top.
        // A room whose corner no longer sits on the grid is not drawn and gets no area: there is no position for it.
        state.roomsOnGrid.forEachIndexed { i, room ->
            val pts = room.corners.map { xs[it.i] to ys[it.j] }
            if (pts.size < 3) return@forEachIndexed
            exporter.addPolyline(pts, "ROOMS", closed = true)
            val area = state.roomAreaM2(room)
            val cx = pts.sumOf { it.first } / pts.size
            val cy = pts.sumOf { it.second } / pts.size
            exporter.addText(cx, cy, PlanDrawing.roomLabel(i, room, area), textH * 0.8, "TEXT")
        }
        val offGridRooms = state.roomsOffGrid.size
        if (offGridRooms > 0) {
            exporter.addText(xs.first(), ys.first() - ext - 1500.0,
                "$offGridRooms ROOM(S) NOT DRAWN: A CORNER IS NO LONGER ON THE GRID.", textH * 0.8, "TEXT")
        }

        // Footings first so column outlines draw over them
        for (e in state.elements.filter { it.kind == PlanElementKind.FOOTING }) {
            val cx = xs[e.gridI]; val cy = ys[e.gridJ]
            val mark = state.markOf(e)
            val size = footingSizes[e.typeId]
            if (size == null) { failedMark(exporter, cx, cy, mark, textH); continue }
            val (len, wid) = size
            val confirmed = mark !in unconfirmedMarks
            exporter.addPolyline(rect(cx, cy, len, wid), if (confirmed) "FOOTINGS" else "UNCONFIRMED", closed = true)
            // The label sits below the footing unless it would reach the footing's own vertical
            // dimension line; then it moves above the footing. Width estimate 0.62 x height per
            // character, the same factor the exporter uses for text bounds.
            val label = "$mark ${fmt(len)}x${fmt(wid)}" + if (confirmed) "" else " NOT CONFIRMED"
            val labelX = cx - len / 2 + 50.0
            val labelY = if (labelX + label.length * textH * 0.62 > cx + len / 2 + 500.0)
                cy + wid / 2 + 100.0 else cy - wid / 2 - textH - 50.0
            exporter.addText(labelX, labelY, label, textH, "TEXT")
            // One horizontal and one vertical dimension per footing, both from the design result.
            exporter.addDimensionH(cx - len / 2, cx + len / 2, cy - wid / 2 - 500.0, fmt(len), "DIMS", offset = 500.0)
            exporter.addDimensionV(cy - wid / 2, cy + wid / 2, cx + len / 2 + 500.0, fmt(wid), "DIMS", offset = 500.0)
        }
        for (e in state.elements.filter { it.kind == PlanElementKind.COLUMN }) {
            val cx = xs[e.gridI]; val cy = ys[e.gridJ]
            val mark = state.markOf(e)
            val size = columnSizes[e.typeId]
            if (size == null) { failedMark(exporter, cx, cy, mark, textH); continue }
            val (w, d) = size
            val confirmed = mark !in unconfirmedMarks
            exporter.addPolyline(rect(cx, cy, w, d), if (confirmed) "COLUMNS" else "UNCONFIRMED", closed = true)
            exporter.addText(cx + w / 2 + 50.0, cy + d / 2 + 50.0,
                "$mark ${fmt(w)}x${fmt(d)}" + if (confirmed) "" else " NOT CONFIRMED", textH, "TEXT")
        }

        // The legend sits above every drawn element and annotation, so no footing or column label
        // can reach it. Content top = the higher of the title block top and the tallest element's top edge.
        var contentTop = ys.last() + ext + 500.0 + textH * 1.5
        for (e in state.elements) {
            val size = if (e.kind == PlanElementKind.FOOTING) footingSizes[e.typeId] else columnSizes[e.typeId]
            if (size != null) contentTop = maxOf(contentTop, ys[e.gridJ] + size.second / 2)
        }
        legend(exporter, xs.first(), contentTop + 300.0, textH)

        exporter.addText(xs.first(), ys.last() + ext + 500.0, title, textH * 1.5, "TEXT")
        exporter.addText(xs.first(), ys.last() + ext + 250.0,
            "QUANTITIES AND SIZES FROM DESIGN RESULTS. NOT A STRUCTURAL SAFETY CONFIRMATION.", textH * 0.8, "TEXT")

        // The room the paper leaves for the schedule: the border is the paper, the content's bottom sits one margin
        // above the paper's bottom, and the title block takes TITLE_BLOCK_MM of that bottom strip, so the lowest y a
        // row may reach is the content top plus two margins less the paper's height plus the block. Without the block
        // term the schedule's last rows land in the title block's band - the block is drawn after the schedule and
        // would cover them. Unbounded when there is no scale, which is the sheet that says NTS.
        // The scope notes are drawn after the schedule, below its last row, so the schedule's room has to stop
        // above them as well: they take 350 to the first line, 250 more to the second, and a text height of ink.
        val notesBand = 350.0 + 250.0 + textH
        val roomBottom = if (denominator != null)
            exporter.contentMaxY() + 2.0 * SheetPaper.MARGIN_MM * denominator -
                (paper.heightMm - TITLE_BLOCK_MM) * denominator + notesBand
        else Double.NEGATIVE_INFINITY

        val drawn = quantities?.let {
            val (bottom, fitted) = quantitiesSchedule(exporter, it, xs.first(), ys.first() - ext - 600.0, textH, roomBottom)
            if (!fitted) return false
            bottom
        }

        // Scope notes, stated on the sheet rather than silently assumed. When the schedule is drawn the notes go
        // BELOW its last row: a fixed offset lands them between the schedule's label rows once it has a few rows.
        val note1Y = drawn?.let { it - 350.0 } ?: (ys.first() - ext - 1600.0)
        exporter.addText(xs.first(), note1Y,
            "FOOTINGS DRAWN CONCENTRIC ON THEIR GRID NODES. ECCENTRIC FOOTINGS NOT IN SCOPE.", textH * 0.8, "TEXT")
        exporter.addText(xs.first(), note1Y - 250.0,
            "TIE BEAMS NOT SHOWN: NOT DESIGNED IN THIS VERSION.", textH * 0.8, "TEXT")
        if (denominator == null) {
            // One line, on the sheet, for the case the fit could not answer: the reader is told the drawing has no
            // scale rather than left to measure a sheet that prints no scale.
            exporter.addText(xs.first(), note1Y - 500.0,
                "NO STANDARD SCALE FITS THIS PLAN AND ITS SCHEDULE ON A4: THE SHEET IS PLOTTED AS SHOWN.",
                textH * 0.8, "TEXT")
        }

        // The dimension strings are flushed here so their bounds reach the frame the caller draws next; buildDocument
        // flushes them again after it, and the flush is idempotent.
        exporter.flushDimensionText(textH * 0.85)
        return true
    }

    /** Cross marker for an element whose design call failed: never a guessed rectangle. */
    private fun failedMark(exporter: DxfExporter, cx: Double, cy: Double, mark: String, textH: Double) {
        val a = 400.0
        exporter.addLine2D(cx - a, cy - a, cx + a, cy + a, "FAILED")
        exporter.addLine2D(cx - a, cy + a, cx + a, cy - a, "FAILED")
        // Leader gap so the label does not touch the cross.
        exporter.addText(cx + a + 350.0, cy - textH / 2, "$mark DESIGN FAILED", textH, "TEXT")
    }

    /**
     * One legend row per type actually placed: the type name, the marks of its placed
     * elements, the designed size and the count. A type whose design call failed is
     * listed with DESIGN FAILED instead of a size. Types never placed do not appear.
     * The block starts at [yBottom] and grows upward, so it never descends into the drawing.
     */
    private fun legend(exporter: DxfExporter, x0: Double, yBottom: Double, textH: Double) {
        val rows = ArrayList<String>()
        for (t in state.footingTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.FOOTING && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val marks = placed.joinToString(", ") { state.markOf(it) }
            val size = footingSizes[t.id]
            val sizeTxt = if (size != null) "${fmt(size.first)}x${fmt(size.second)}" else "DESIGN FAILED"
            rows += "${t.name} ($marks): $sizeTxt, ${placed.size} OFF"
        }
        for (t in state.columnTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.COLUMN && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val marks = placed.joinToString(", ") { state.markOf(it) }
            val size = columnSizes[t.id]
            val sizeTxt = if (size != null) "${fmt(size.first)}x${fmt(size.second)}" else "DESIGN FAILED"
            rows += "${t.name} ($marks): $sizeTxt, ${placed.size} OFF"
        }
        if (rows.isEmpty()) return
        val rowH = textH * 2.2
        var y = yBottom + rows.size * rowH
        exporter.addText(x0, y, "LEGEND", textH * 1.2, "TEXT")
        y -= rowH
        for (r in rows) {
            exporter.addText(x0, y, r, textH, "TEXT")
            y -= rowH
        }
    }

    /**
     * One row per placed element (mark, type, concrete m3, formwork m2, net BBS steel kg) plus a
     * totals row, drawn below the span dimensions. Numbers come straight from the table; a mark
     * whose design is not a confirmed pass is listed with an asterisk and named under the table.
     */
    /**
     * Draws the schedule below [belowY] and returns the y of its last drawn row, so callers can place notes clear of
     * it, and whether it was drawn at all.
     *
     * [roomBottom] is the lowest y the paper allows. The row step comes from that room, not from a constant: the
     * schedule used to lay itself out at 1.6 text heights whatever the sheet had left, which is how its column
     * headers ended up printed on top of its own values when the sheet got shorter. Above the room it keeps its
     * rhythm; below it, it tightens to a legible step; when even that does not fit it draws nothing and says so, so
     * the caller can try a larger scale rather than print a sheet with rows missing.
     */
    private fun quantitiesSchedule(
        ex: DxfExporter,
        table: PlanQuantities.PlanQuantityTable,
        left: Double,
        belowY: Double,
        textH: Double,
        roomBottom: Double
    ): Pair<Double, Boolean> {
        val h = textH * 0.9
        val charW = 0.62 * h
        val cols = listOf(10.0, 22.0, 15.0, 15.0, 13.0)  // width of each column in chars
        val colX = cols.scan(0.0) { acc, c -> acc + c * charW }
        // The fixed furniture the schedule always carries, in text heights: the heading offset, the column headings
        // and their rule, the rule under the last row, the total row, and the footnote when there is one.
        val unconfirmed = table.elements.filter { !it.designConfirmed }.map { it.mark }
        val fixed = 2.5 * h + 2.0 * h + 0.6 * h + 0.6 * h + 1.6 * h + (if (unconfirmed.isNotEmpty()) 2.2 * h else 0.0)
        val rows = table.elements.size
        val natural = 1.6 * h
        // The smallest step a row may take and still read as its own row: 1.2 text heights, a fifth of the text
        // height of air between one row's baseline and the next.
        val legible = 1.2 * h
        val room = belowY - roomBottom
        val step = if (room.isInfinite() || fixed + rows * natural <= room) natural
        else (room - fixed) / rows.coerceAtLeast(1)
        if (!room.isInfinite() && (step < legible || fixed + rows * legible > room)) {
            return belowY to false
        }
        val rowStep = step.coerceAtLeast(legible)
        val headerY = belowY - 2.5 * h
        ex.addText(left, headerY, "QUANTITIES SCHEDULE (FROM DESIGN RESULTS)", h * 1.2, "TEXT")
        var y = headerY - 2.0 * h
        val head = listOf("MARK", "TYPE", "CONCRETE m3", "FORMWORK m2", "STEEL kg")
        head.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        for (r in table.elements) {
            y -= rowStep
            val mark = if (r.designConfirmed) r.mark else r.mark + "*"
            val cells = listOf(mark, r.typeName, fmt1(r.concreteM3), fmt1(r.formworkM2), fmt1(r.bbsSteelKg))
            cells.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
        }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        y -= rowStep
        val tot = listOf("TOTAL", "", fmt1(table.totalConcreteM3), fmt1(table.totalFormworkM2), fmt1(table.totalBbsSteelKg))
        tot.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
        if (unconfirmed.isNotEmpty()) {
            y -= 2.2 * h
            ex.addText(left, y, "* DESIGN NOT A CONFIRMED PASS: " + unconfirmed.joinToString(", "), h * 0.9, "TEXT")
        }
        return y to true
    }

    private fun fmt1(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    private fun rect(cx: Double, cy: Double, w: Double, h: Double) = listOf(
        (cx - w / 2) to (cy - h / 2), (cx + w / 2) to (cy - h / 2),
        (cx + w / 2) to (cy + h / 2), (cx - w / 2) to (cy + h / 2)
    )

    private fun axisLetter(i: Int): String {
        var n = i; val sb = StringBuilder()
        do { sb.insert(0, ('A' + n % 26)); n = n / 26 - 1 } while (n >= 0)
        return sb.toString()
    }

    private fun fmt(v: Double): String = Math.round(v).toString()
}
