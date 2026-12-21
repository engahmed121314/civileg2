package com.civileg.app.domain.plan2d

import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.SheetTextMetrics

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
        val ext = 1500.0
        val textH = 150.0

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
        // Counted here, drawn at the end of the block stack: see below. The note used to be drawn at a fixed y just
        // under the grid, which on the extra-row case put it straight through the quantities schedule's last row.
        val offGridRooms = state.roomsOffGrid.size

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

        // The schedule starts below what the sheet has already drawn, asked of the sheet rather than assumed: it used
        // to start at the y of the overall dimension chain, so a 10000 dimension's string was drawn through the
        // schedule's FORMWORK header. The dimension queue is included at the height it will be flushed at, because a
        // string is placed clear of its extension lines and can sit below the line it annotates.
        val dimExtent = exporter.pendingDimensionExtent(textH * 0.85)
        val drawnBottom = minOf(exporter.contentMinY(), dimExtent?.get(1) ?: exporter.contentMinY())
        val scheduleTop = drawnBottom - textH * 2.0
        val scheduleBottom = quantities?.let { quantitiesSchedule(exporter, it, xs.first(), scheduleTop, textH) }

        // Scope notes, stated on the sheet rather than silently assumed. When the schedule is drawn the notes go
        // BELOW its last row: a fixed offset lands them between the schedule's label rows once it has a few rows.
        val note1Y = scheduleBottom?.let { it - 350.0 } ?: (ys.first() - ext - 1600.0)
        exporter.addText(xs.first(), note1Y,
            "FOOTINGS DRAWN CONCENTRIC ON THEIR GRID NODES. ECCENTRIC FOOTINGS NOT IN SCOPE.", textH * 0.8, "TEXT")
        exporter.addText(xs.first(), note1Y - 250.0,
            "TIE BEAMS NOT SHOWN: NOT DESIGNED IN THIS VERSION.", textH * 0.8, "TEXT")

        // The lowest block on this sheet is the second note, so the bar schedule that follows starts below it
        // instead of at a y of its own. Before this, the schedule began at -2500 and printed its title through the
        // quantities schedule and its rows through these notes.
        exporter.noteSheetBottom(note1Y - 250.0 - textH * 0.8)

        // The off-grid note is a block like the rest: it goes below whatever has been drawn and reports its own
        // bottom, so the bar schedule that follows starts below it. Drawn at a fixed y under the grid, it printed
        // on top of the quantities schedule's last row as soon as that schedule had one more row in it - the note
        // and the row were two blocks that did not know about each other, which is the same defect the cursor was
        // added for. A sheet that cannot hold the stack still refuses by name in drawDeferredFrame.
        if (offGridRooms > 0) {
            val offGridY = exporter.nextBlockTop(350.0) ?: (ys.first() - ext - 1500.0)
            exporter.addText(xs.first(), offGridY,
                "$offGridRooms ROOM(S) NOT DRAWN: A CORNER IS NO LONGER ON THE GRID.", textH * 0.8, "TEXT")
            exporter.noteSheetBottom(offGridY - textH * 0.8)
        }

        // Frame last, and last of everything: the border and title block clamp to what has been drawn, and the bar
        // schedule is drawn by the exporter after this builder returns. A frame drawn here could not grow to hold
        // it, so the schedule landed outside the border and the title block printed across it.
        exporter.deferSheetFrame("bar bending schedule") {
            // Flush the queued dimension texts first so their bounds reach the frame; otherwise buildDocument
            // flushes them after the frame is computed and the leftmost chain text lands outside the border.
            exporter.flushDimensionText(textH * 0.85)
            // The sheet is paper, not a frame drawn round the drawing. addSheetFrame pads its content by up to
            // 260 model mm and hangs the title block below it, so its border is not A4 at any denominator and no
            // scale printed on it can be measured: the paper check refuses the whole sheet, and a sheet nothing
            // measures can carry a body text a millimetre high without anyone seeing it. So the paper is drawn as
            // the paper - paper millimetres times the denominator - and the scale printed is the one the drawing
            // was composed at, chosen by fitting the drawn extent onto A4 landscape at a standard scale.
            val left = exporter.contentMinX()
            val right = exporter.contentMaxX()
            val bottom = exporter.contentMinY()
            val top = exporter.contentMaxY()
            val usableWidth = SheetPaper.A4_LANDSCAPE.widthMm - 2.0 * SheetPaper.MARGIN_MM
            val usableHeight = SheetPaper.A4_LANDSCAPE.heightMm - 2.0 * SheetPaper.MARGIN_MM
            // The title block sits inside the paper's bottom margin: two paper millimetres of padding either side
            // plus one 4.5 mm line per title line, the heights addA4SheetFrame lays it out in.
            val reservedHeight = 2.0 * 2.0 + 4.5 * TITLE_LINES.size
            val denominator = SheetPaper.STANDARD_SCALES.firstOrNull { scale ->
                (right - left) / scale <= usableWidth && (top - bottom) / scale + reservedHeight <= usableHeight
            } ?: throw IllegalStateException(
                "the plan does not fit A4 landscape at 1:${SheetPaper.STANDARD_SCALES.last()}: " +
                    "it measures %.0f x %.0f mm, which needs %.0f x %.0f mm of paper at that scale".format(
                        right - left, top - bottom, (right - left) / SheetPaper.STANDARD_SCALES.last(),
                        (top - bottom) / SheetPaper.STANDARD_SCALES.last() + reservedHeight
                    )
            )
            val margin = SheetPaper.MARGIN_MM * denominator
            // The title block lives inside the paper's bottom margin, so the paper starts one reserved height
            // BELOW the drawing: placed at the drawing's own bottom, the block would print over its lowest rows.
            val paperBottom = bottom - margin - reservedHeight * denominator
            // The sheet's own limit is its paper. The exporter's 30000 mm guard was written for a border padded
            // round content; a paper sheet is 210 mm x denominator by definition, so at 1:200 it is 42000 mm tall
            // and the old limit refused every plan that composed at a scale above 1:143. Measured against the
            // paper instead, the guard still fires when a block lands below the paper's bottom edge, and still
            // names the block and the millimetres it overflows by.
            exporter.maxSheetHeightMm = SheetPaper.A4_LANDSCAPE.heightMm * denominator
            exporter.addA4SheetFrame(left - margin, paperBottom, denominator, titleLines(exporter, "1:$denominator"))
        }
    }

    private companion object {
        /** The title block's eight lines: the count is what reserves its height on the paper. */
        val TITLE_LINES = List(8) { "" }
    }

    /** The title block's lines, in the order every sheet prints them. The scale line is the composition's own. */
    private fun titleLines(exporter: DxfExporter, scale: String): List<String> = listOf(
        title, "2D PLAN",
        "PROJECT: ${exporter.sheetProject}",
        "ENGINEER: ${exporter.sheetEngineer}",
        "DATE: " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()),
        "SCALE: $scale",
        "ALL DIMENSIONS IN MILLIMETRES", "DO NOT SCALE FROM DRAWING"
    )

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
    /** Draws the schedule below [belowY] and returns the y of its last drawn row, so callers can place notes clear of it. */
    private fun quantitiesSchedule(
        ex: DxfExporter,
        table: PlanQuantities.PlanQuantityTable,
        left: Double,
        belowY: Double,
        textH: Double
    ): Double {
        val h = textH * 0.9
        // The five column widths the schedule has always had, in the writer's old character units, converted here so
        // the schedule still occupies the same width on the paper. What changes is what goes inside them: every header
        // and every cell is measured on the sheet's font, and set smaller when it does not fit its column, instead of
        // being assumed to fit. `FORMWORK m2` in a 15-character column is 79 mm wider than the column at full size,
        // which is how it came to be drawn through `STEEL kg`.
        val cols = listOf(10.0, 22.0, 15.0, 15.0, 13.0)
        val colW = cols.map { it * 0.62 * h }
        val colX = colW.scan(0.0) { acc, c -> acc + c }
        // 0.4 of the text height of padding inside each column's rule; a string wider than that is set smaller.
        fun fitted(value: String, column: Int): Double =
            SheetTextMetrics.fitHeight(value, colW[column] - 0.4 * h, h)
        val headerY = belowY - 2.5 * h
        ex.addText(left, headerY, "QUANTITIES SCHEDULE (FROM DESIGN RESULTS)", h * 1.2, "TEXT")
        var y = headerY - 2.0 * h
        val head = listOf("MARK", "TYPE", "CONCRETE m3", "FORMWORK m2", "STEEL kg")
        head.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, fitted(t, c), "TEXT") }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        for (r in table.elements) {
            y -= 1.6 * h
            val mark = if (r.designConfirmed) r.mark else r.mark + "*"
            val cells = listOf(mark, r.typeName, fmt1(r.concreteM3), fmt1(r.formworkM2), fmt1(r.bbsSteelKg))
            cells.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, fitted(t, c), "TEXT") }
        }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        y -= 1.6 * h
        val tot = listOf("TOTAL", "", fmt1(table.totalConcreteM3), fmt1(table.totalFormworkM2), fmt1(table.totalBbsSteelKg))
        tot.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, fitted(t, c), "TEXT") }
        val unconfirmed = table.elements.filter { !it.designConfirmed }.map { it.mark }
        if (unconfirmed.isNotEmpty()) {
            y -= 2.2 * h
            ex.addText(left, y, "* DESIGN NOT A CONFIRMED PASS: " + unconfirmed.joinToString(", "), h * 0.9, "TEXT")
        }
        return y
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
