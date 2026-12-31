package com.civileg.app.domain.plan2d

import com.civileg.app.domain.drawing.SheetPaper
import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.PaperSheet
import com.civileg.app.utils.sheet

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
    /** When present, its bar bending schedule and its quantities schedule are drawn below the plan, so the sheet equals the tables. */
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
        // The plan's text is a size on the paper, and its spacing is still in model millimetres.
        //
        // Every line below is queued rather than written: the paper prints it at 2.5 mm on the page and this builder
        // only ranks it, a title at one and a half body heights, a note at four fifths of one. What is still laid out
        // in model millimetres is the room between things - the bubble radius, the legend pitch, the notes' line pitch
        // and the schedule's rows - and that is set at the scale the sheet's own grid needs, so the rows are spaced for
        // the text they carry. The fit's answer and this scale can differ by a rung; the paper text does not move with
        // it, and a rung the other way leaves the rows airy rather than touching.
        val sheetScale = PaperSheet.scaleFor(xs.last(), ys.last())
        val textH = PaperSheet.at(SheetPaper.BODY_TEXT_MM, sheetScale)

        // Grid lines, with the axis name in a bubble at both ends, as the site plan he gave us reads.
        xs.forEachIndexed { i, x ->
            exporter.addLine2D(x, ys.first() - ext, x, ys.last() + ext, "GRID")
            bubble(exporter, x, ys.last() + ext + 100.0 + textH / 2, axisLetter(i), textH)
            bubble(exporter, x, ys.first() - ext - 100.0 - textH / 2, axisLetter(i), textH)
        }
        ys.forEachIndexed { j, y ->
            exporter.addLine2D(xs.first() - ext, y, xs.last() + ext, y, "GRID")
            bubble(exporter, xs.first() - ext - 100.0 - textH * 0.6, y, (j + 1).toString(), textH)
            bubble(exporter, xs.last() + ext + 100.0 + textH * 0.6, y, (j + 1).toString(), textH)
        }

        // Span dimensions below the plan (X) and left of the plan (Y).
        // offset = 500: the exporter sizes the dimension number at 28% of the offset, so 500 keeps
        // the numbers at the axis-label size (~140 mm) instead of the unreadable 17 mm the default 60 gives.
        for (i in 0 until xs.size - 1) {
            exporter.addDimensionH(xs[i], xs[i + 1], ys.first() - ext - 600.0, PlanDrawing.dimText(xs[i + 1] - xs[i]), "DIMS", offset = 500.0)
        }
        for (j in 0 until ys.size - 1) {
            exporter.addDimensionV(ys[j], ys[j + 1], xs.first() - ext - 900.0, PlanDrawing.dimText(ys[j + 1] - ys[j]), "DIMS", offset = 500.0)
        }

        // Overall dimensions outside the span dimensions; each total is the sum of the spans.
        if (xs.size > 1) {
            exporter.addDimensionH(xs.first(), xs.last(), ys.first() - ext - 1200.0, PlanDrawing.dimText(xs.last() - xs.first()), "DIMS", offset = 500.0)
        }
        if (ys.size > 1) {
            exporter.addDimensionV(ys.first(), ys.last(), xs.first() - ext - 1500.0, PlanDrawing.dimText(ys.last() - ys.first()), "DIMS", offset = 500.0)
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
            exporter.addPaperText(cx, cy, PlanDrawing.roomLabel(i, room, area), textH * 0.8, textH)
        }
        val offGridRooms = state.roomsOffGrid.size
        if (offGridRooms > 0) {
            exporter.addPaperText(xs.first(), ys.first() - ext - 1500.0,
                "$offGridRooms ROOM(S) NOT DRAWN: A CORNER IS NO LONGER ON THE GRID.", textH * 0.8, textH)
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
            exporter.addPaperText(labelX, labelY, label, textH, textH)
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
            // Filled, as the page draws it: on this board a column is a solid square and a footing is an outline.
            exporter.addHatch("SOLID", 1.0, rect(cx, cy, w, d), if (confirmed) "COLUMNS" else "UNCONFIRMED")
            exporter.addPaperText(cx + w / 2 + 50.0, cy + d / 2 + 50.0,
                "$mark ${fmt(w)}x${fmt(d)}" + if (confirmed) "" else " NOT CONFIRMED", textH, textH)
        }

        // A hordi panel is its bay and a raft is the plot, so both are outlines drawn under the columns: a column on
        // the bay's corner then reads on top of the panel instead of disappearing under it.
        for (e in state.elements.filter { it.kind == PlanElementKind.HORDI || it.kind == PlanElementKind.RAFT }) {
            val mark = state.markOf(e)
            val lo = if (e.kind == PlanElementKind.HORDI) xs[e.gridI] to ys[e.gridJ] else xs.first() to ys.first()
            val hi = if (e.kind == PlanElementKind.HORDI) xs[e.gridI + 1] to ys[e.gridJ + 1] else xs.last() to ys.last()
            val thickness = if (e.kind == PlanElementKind.HORDI) state.hordiType(e.typeId)?.totalThicknessMm
            else state.raftType(e.typeId)?.thicknessMm
            if (thickness == null) {
                failedMark(exporter, (lo.first + hi.first) / 2, (lo.second + hi.second) / 2, mark, textH)
                continue
            }
            exporter.addPolyline(
                rect((lo.first + hi.first) / 2, (lo.second + hi.second) / 2, hi.first - lo.first, hi.second - lo.second),
                "SLABS", closed = true
            )
            exporter.addPaperText(lo.first + 50.0, lo.second + 50.0, "$mark t=${fmt(thickness)}", textH, textH)
        }

        // A beam is the segment it sits on: one line from the node it starts at to the node it ends at, with its
        // section beside it. No design has run on it from this sheet, so it prints the section the type carries.
        for (e in state.elements.filter { it.kind == PlanElementKind.BEAM_X || it.kind == PlanElementKind.BEAM_Y }) {
            val mark = state.markOf(e)
            val from = xs[e.gridI] to ys[e.gridJ]
            val to = if (e.kind == PlanElementKind.BEAM_X) xs[e.gridI + 1] to ys[e.gridJ] else xs[e.gridI] to ys[e.gridJ + 1]
            val bt = state.beamType(e.typeId)
            if (bt == null) {
                failedMark(exporter, (from.first + to.first) / 2, (from.second + to.second) / 2, mark, textH)
                continue
            }
            exporter.addPolyline(listOf(from, to), "BEAMS", closed = false)
            exporter.addPaperText((from.first + to.first) / 2, (from.second + to.second) / 2 + 200.0,
                "$mark ${fmt(bt.widthMm)}x${fmt(bt.depthMm)}", textH, textH)
        }

        // The legend sits above every drawn element and annotation, so no footing or column label
        // can reach it. Content top = the higher of the title block top and the tallest element's top edge.
        var contentTop = ys.last() + ext + 500.0 + textH * 1.5
        for (e in state.elements) {
            // Only a node element can reach above the grid it sits on; a beam and a panel are inside it.
            val size = when (e.kind) {
                PlanElementKind.FOOTING -> footingSizes[e.typeId]
                PlanElementKind.COLUMN -> columnSizes[e.typeId]
                else -> null
            }
            if (size != null) contentTop = maxOf(contentTop, ys[e.gridJ] + size.second / 2)
        }
        legend(exporter, xs.first(), contentTop + 300.0, textH)

        exporter.addPaperText(xs.first(), ys.last() + ext + 500.0, title, textH * 1.5, textH)
        // The safety sentence used to print here as well as in the notes box below, so the sheet carried it twice: once
        // as a subtitle and once as item 4. One sentence, one place. It lives in the box, where the wording is the
        // fuller one ("QUANTITIES AND SIZES COME FROM THE DESIGN RESULTS") and where the site check and the two scope
        // lines it belongs with are printed.

        // The floor the plan itself reaches below the grid: the bay chain, the overall chain and their numbers, and the
        // sentence naming rooms the drawing cannot show. The schedule used to start at the first chain's own height and
        // printed on top of the dimension numbers. Every block below the plan is now stacked from this floor downward,
        // in one order, and the floor is taken again after each block, so a block can only land under the one above it.
        var floorY = ys.first() - ext - 2400.0

        // The bar bending schedule first: it is this sheet's table of the steel it draws, and the quantities schedule
        // under it is a different table of different numbers. It used to be appended by the exporter at a fixed height
        // AFTER this drawing was finished, which was a second writer into the same paper - the quantities heading, its
        // cells and its subtotal were laid out from the plan's floor without knowing the table was there, and printed
        // through its rows. Drawn here, it is part of the stack, and its own subtotal and total weight come with it.
        val bbsRows = quantities?.bbs.orEmpty()
        if (bbsRows.isNotEmpty()) {
            floorY = exporter.drawBbsBlock(bbsRows, xs.first(), floorY, twoLineHeaders = true) - 600.0
        }

        val scheduleBottom = quantities?.let { quantitiesSchedule(exporter, it, xs.first(), floorY, textH) }

        // Notes, in a box, as the sheet carries them: the unit, where the sizes came from, the site check, and the two
        // scope lines this version still owes. The box goes BELOW the last block drawn above it, the same floor the
        // scope lines used: a fixed offset lands it between the schedule's label rows once it has a few rows.
        val notes = listOf(
            "1. DIMENSIONS ARE IN METRES; ELEMENT SIZES ARE IN MILLIMETRES.",
            "2. COLUMN AND FOOTING SIZES AS PER THE DESIGN RESULTS.",
            "3. CHECK ALL DIMENSIONS ON SITE.",
            "4. QUANTITIES AND SIZES COME FROM THE DESIGN RESULTS. NOT A STRUCTURAL SAFETY CONFIRMATION.",
            "5. FOOTINGS ARE DRAWN CONCENTRIC ON THEIR GRID NODES. ECCENTRIC FOOTINGS ARE NOT IN SCOPE.",
            "6. TIE BEAMS ARE NOT SHOWN: NOT DESIGNED IN THIS VERSION."
        )
        val noteTop = scheduleBottom?.let { it - 500.0 } ?: (floorY - 400.0)
        val noteLineH = textH * 1.9
        val noteBoxH = notes.size * noteLineH + textH * 2.6
        val noteBoxW = maxOf(xs.last() - xs.first(), 12000.0)
        exporter.addPolyline(
            listOf(
                xs.first() to noteTop,
                xs.first() + noteBoxW to noteTop,
                xs.first() + noteBoxW to noteTop - noteBoxH,
                xs.first() to noteTop - noteBoxH
            ),
            "TEXT", closed = true
        )
        exporter.addPaperText(xs.first() + 300.0, noteTop - textH * 1.6, "NOTES", textH * 1.1, textH)
        notes.forEachIndexed { i, line ->
            exporter.addPaperText(xs.first() + 300.0, noteTop - textH * 2.6 - i * noteLineH, line, textH * 0.8, textH)
        }

        // North arrow beside the notes: a plan read on site is read against north, and the page draws the same arrow.
        val nx = xs.first() + noteBoxW + 2200.0
        val ny = noteTop - noteBoxH / 2
        exporter.addCircle(nx, ny, 700.0, "TEXT")
        exporter.addPolyline(
            listOf(nx to ny + 520.0, nx - 200.0 to ny - 120.0, nx + 200.0 to ny - 120.0), "TEXT", closed = true
        )
        exporter.addLine2D(nx, ny - 120.0, nx, ny - 480.0, "TEXT")
        exporter.addPaperText(nx - 90.0, ny + 820.0, "N", textH, textH)

        // Frame last: the border and title block clamp to everything drawn above, including the schedule.
        // Flush the queued dimension texts first so their bounds reach the frame; otherwise buildDocument flushes
        // them after the frame is computed and the leftmost chain text lands outside the border.
        exporter.flushDimensionText(textH * 0.85)
        // The chains print in metres and the element sizes in millimetres, so the frame says both. The old frame line
        // said "all dimensions in millimetres" on a sheet whose dimensions had moved to metres: a sheet contradicting
        // itself in two places on the same page.
        // The frame is the paper's. addSheetFrame framed content - a border sized to the drawing, padded, with the title
        // block hung below it - so the sheet had no fixed page and its text was divided by whatever denominator the fit
        // chose. ex.sheet draws the paper, fits the drawing, the notes band and the 90 x 25 mm title block to it, and
        // prints the scale it chose; the three lines it carried are kept as they were.
        exporter.sheet(
            title = title,
            widthMm = xs.last(),
            heightMm = ys.last(),
            line1 = "2D PLAN",
            line2 = "DIMENSIONS IN METRES. ELEMENT SIZES IN MILLIMETRES."
        )
    }

    /** An axis name in a bubble: the circle is what tells a reader the letter names an axis, not a column. */
    private fun bubble(exporter: DxfExporter, cx: Double, cy: Double, label: String, textH: Double) {
        exporter.addCircle(cx, cy, textH * 0.95, "TEXT")
        exporter.addPaperText(cx - textH * 0.32, cy - textH * 0.35, label, textH, textH)
    }

    /** Cross marker for an element whose design call failed: never a guessed rectangle. */
    private fun failedMark(exporter: DxfExporter, cx: Double, cy: Double, mark: String, textH: Double) {
        val a = 400.0
        exporter.addLine2D(cx - a, cy - a, cx + a, cy + a, "FAILED")
        exporter.addLine2D(cx - a, cy + a, cx + a, cy - a, "FAILED")
        // Leader gap so the label does not touch the cross.
        exporter.addPaperText(cx + a + 350.0, cy - textH / 2, "$mark DESIGN FAILED", textH, textH)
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
            // The drawn rectangle is the designed section; when the design moved it from the section he typed, the row
            // prints both rather than letting one stand in for the other.
            val typed = "${fmt(t.widthMm)}x${fmt(t.depthMm)}"
            val typedTxt = if (typed != sizeTxt) " (TYPED $typed)" else ""
            rows += "${t.name} ($marks): DESIGN $sizeTxt$typedTxt, ${placed.size} OFF"
        }
        if (rows.isEmpty()) return
        val rowH = textH * 2.2
        // Two key rows above the type rows, so the block starts high enough not to reach into the drawing.
        var y = yBottom + (rows.size + 2) * rowH
        exporter.addPaperText(x0, y, "LEGEND", textH * 1.2, textH)
        y -= rowH
        // The key comes first: a legend that only lists types leaves the reader to guess what a filled square is.
        val sw = textH * 0.9
        exporter.addHatch("SOLID", 1.0, listOf(x0 to y, x0 + sw to y, x0 + sw to y + sw, x0 to y + sw), "TEXT")
        exporter.addPaperText(x0 + sw + 250.0, y, "COLUMN", textH, textH)
        y -= rowH
        exporter.addPolyline(listOf(x0 to y, x0 + sw to y, x0 + sw to y + sw, x0 to y + sw), "TEXT", closed = true)
        exporter.addPaperText(x0 + sw + 250.0, y, "FOOTING", textH, textH)
        y -= rowH
        for (r in rows) {
            exporter.addPaperText(x0, y, r, textH, textH)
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
        val charW = 0.62 * h
        val cols = listOf(10.0, 22.0, 15.0, 15.0, 13.0)  // width of each column in chars
        val colX = cols.scan(0.0) { acc, c -> acc + c * charW }
        val headerY = belowY - 2.5 * h
        ex.addPaperText(left, headerY, "QUANTITIES SCHEDULE (FROM DESIGN RESULTS)", h * 1.2, textH)
        var y = headerY - 2.0 * h
        // Two lines per header, the unit under the word it belongs to. On one line the three unit labels ran together -
        // "CONCRETE m3FORMWORK m2STEEL kg" - because this sheet measures a string at 0.62 of its height per character
        // and the renderer draws it wider, so an eleven-character label in a fifteen-character column leaves no visible
        // gap. The text height is at the floor already and the table cannot be wider than the frame, so the header takes
        // the second line instead of either.
        val head = listOf("MARK", "TYPE", "CONCRETE", "FORMWORK", "STEEL")
        val unit = listOf("", "", "m3", "m2", "kg")
        head.forEachIndexed { c, t -> ex.addPaperText(left + colX[c], y, t, h, textH) }
        unit.forEachIndexed { c, t -> if (t.isNotEmpty()) ex.addPaperText(left + colX[c], y - 1.5 * h, t, h, textH) }
        y -= 2.1 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        for (r in table.elements) {
            y -= 1.6 * h
            val mark = if (r.designConfirmed) r.mark else r.mark + "*"
            val cells = listOf(mark, r.typeName, fmt1(r.concreteM3), fmt1(r.formworkM2), fmt1(r.bbsSteelKg))
            cells.forEachIndexed { c, t -> ex.addPaperText(left + colX[c], y, t, h, textH) }
        }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        y -= 1.6 * h
        val tot = listOf("TOTAL", "", fmt1(table.totalConcreteM3), fmt1(table.totalFormworkM2), fmt1(table.totalBbsSteelKg))
        tot.forEachIndexed { c, t -> ex.addPaperText(left + colX[c], y, t, h, textH) }
        val unconfirmed = table.elements.filter { !it.designConfirmed }.map { it.mark }
        if (unconfirmed.isNotEmpty()) {
            y -= 2.2 * h
            ex.addPaperText(left, y, "* DESIGN NOT A CONFIRMED PASS: " + unconfirmed.joinToString(", "), h * 0.9, textH)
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
