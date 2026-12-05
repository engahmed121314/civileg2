package com.civileg.app.domain.plan2d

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
        val xs = state.grid.xLines
        val ys = state.grid.yLines
        val ext = 1500.0
        val textH = 150.0

        // Bands below the plan, top to bottom: the footings' own dimensions (placed per element, inside these),
        // the span dimensions, the overall dimensions, the far-end axis letters, the schedule, then the notes.
        // Each band is derived from the one above it, so an annotation cannot be dropped into a band that
        // belongs to another one: the axis letters go below the deepest dimension chain, not under the grid
        // ends where a bottom-row footing draws its own dimension.
        val gridBottom = ys.first() - ext
        val spanDimY = gridBottom - 600.0
        val overallDimY = gridBottom - 1200.0
        val farEndLabelY = overallDimY - 300.0
        val scheduleTopY = farEndLabelY - 150.0

        // The sheet draws what the plan shows, not the whole plan: a layer hidden on the page is hidden on the
        // sheet, from the same list the page draws. What the schedule counts is a separate question and it is
        // answered on the sheet's face, below.
        val drawn = PlanLayers.visibleElements(state.elements, state.layers)
        val hidden = PlanLayers.hiddenKinds(state.layers)

        // Grid lines and labels on BOTH ends of every axis (X axes A, B, C ...; Y axes 1, 2, 3 ...), so a
        // printed sheet can be read from either side. The lettering is PlanDrawing's, the same call the page
        // uses, so the sheet and the screen cannot end up naming the same line differently.
        xs.forEachIndexed { i, x ->
            exporter.addLine2D(x, gridBottom, x, ys.last() + ext, "GRID")
            val letter = PlanDrawing.axisLabel(i)
            exporter.addText(x - textH / 2, ys.last() + ext + 100.0, letter, textH, "TEXT")
            // Far end: below the last horizontal dimension chain, so neither a footing's own dimension nor a
            // span dimension can land on it.
            exporter.addText(x - textH / 2, farEndLabelY, letter, textH, "TEXT")
        }
        // The far-end numbers clear the right-hand footing dimensions as well as the grid line ends:
        // a wide footing on the last column puts its own dimension further out than the overhang does.
        val widestRight = drawn.filter { it.kind == PlanElementKind.FOOTING }
            .mapNotNull { e -> footingSizes[e.typeId]?.let { xs[e.gridI] + it.first / 2 + 900.0 } }
            .maxOrNull() ?: 0.0
        val farEndX = maxOf(xs.last() + ext + 900.0, widestRight)
        ys.forEachIndexed { j, y ->
            exporter.addLine2D(xs.first() - ext, y, xs.last() + ext, y, "GRID")
            val number = (j + 1).toString()
            exporter.addText(xs.first() - ext - 400.0, y - textH / 2, number, textH, "TEXT")
            exporter.addText(farEndX, y - textH / 2, number, textH, "TEXT")
        }

        // Span dimensions below the plan (X) and left of the plan (Y).
        // offset = 500: the exporter sizes the dimension number at 28% of the offset, so 500 keeps
        // the numbers at the axis-label size (~140 mm) instead of the unreadable 17 mm the default 60 gives.
        for (i in 0 until xs.size - 1) {
            exporter.addDimensionH(xs[i], xs[i + 1], spanDimY, fmt(xs[i + 1] - xs[i]), "DIMS", offset = 500.0)
        }
        for (j in 0 until ys.size - 1) {
            exporter.addDimensionV(ys[j], ys[j + 1], xs.first() - ext - 900.0, fmt(ys[j + 1] - ys[j]), "DIMS", offset = 500.0)
        }

        // Overall dimensions outside the span dimensions; each total is the sum of the spans.
        if (xs.size > 1) {
            exporter.addDimensionH(xs.first(), xs.last(), overallDimY, fmt(xs.last() - xs.first()), "DIMS", offset = 500.0)
        }
        if (ys.size > 1) {
            exporter.addDimensionV(ys.first(), ys.last(), xs.first() - ext - 1500.0, fmt(ys.last() - ys.first()), "DIMS", offset = 500.0)
        }

        // Footings first so column outlines draw over them
        for (e in drawn.filter { it.kind == PlanElementKind.FOOTING }) {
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
        for (e in drawn.filter { it.kind == PlanElementKind.COLUMN }) {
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
        for (e in drawn) {
            val size = if (e.kind == PlanElementKind.FOOTING) footingSizes[e.typeId] else columnSizes[e.typeId]
            if (size != null) contentTop = maxOf(contentTop, ys[e.gridJ] + size.second / 2)
        }
        // The legend is built from the same drawn list the geometry came from: a legend row for a type that is
        // not on the drawing would be a count the reader cannot find.
        legend(exporter, drawn, xs.first(), contentTop + 300.0, textH)

        exporter.addText(xs.first(), ys.last() + ext + 500.0, title, textH * 1.5, "TEXT")
        exporter.addText(xs.first(), ys.last() + ext + 250.0,
            "QUANTITIES AND SIZES FROM DESIGN RESULTS. NOT A STRUCTURAL SAFETY CONFIRMATION.", textH * 0.8, "TEXT")

        val scheduleBottom = quantities?.let { quantitiesSchedule(exporter, it, xs.first(), scheduleTopY, textH) }

        // Scope notes, stated on the sheet rather than silently assumed. When the schedule is drawn the notes go
        // BELOW its last row: a fixed offset lands them between the schedule's label rows once it has a few rows.
        // They are laid out as one list so a note that is present only sometimes cannot land on top of another.
        val note1Y = scheduleBottom?.let { it - 350.0 } ?: (farEndLabelY - 400.0)
        val notes = ArrayList<String>()
        notes.add("FOOTINGS DRAWN CONCENTRIC ON THEIR GRID NODES. ECCENTRIC FOOTINGS NOT IN SCOPE.")
        notes.add("TIE BEAMS NOT SHOWN: NOT DESIGNED IN THIS VERSION.")
        // A hidden layer is left off the drawing, so the sheet says which ones and that the schedule still
        // counts them: a schedule whose numbers cannot be found on the drawing has to explain itself.
        if (hidden.isNotEmpty()) {
            notes.add(
                "LAYERS HIDDEN ON THE PLAN, NOT DRAWN: " + hidden.joinToString(", ") { kindName(it) } +
                    ". THE SCHEDULE COUNTS THE WHOLE PLAN."
            )
        }
        // A column standing on a node with no footing is named on the sheet, from the same query the page
        // uses (PlanDrawing.columnsWithoutFooting). Nothing is assumed about why it has none.
        val standingAlone = PlanDrawing.of(state, columnSizes, footingSizes, unconfirmedMarks).columnsWithoutFooting
        if (standingAlone.isNotEmpty()) {
            notes.add(
                "COLUMNS WITHOUT A FOOTING: " + standingAlone.joinToString(", ") +
                    " (NO FOOTING PLACED ON THOSE NODES)."
            )
        }
        notes.forEachIndexed { i, line ->
            exporter.addText(xs.first(), note1Y - i * 250.0, line, textH * 0.8, "TEXT")
        }

        // Frame last: the border and title block clamp to everything drawn above, including the schedule.
        // Flush the queued dimension texts first so their bounds reach the frame; otherwise buildDocument flushes
        // them after the frame is computed and the leftmost chain text lands outside the border.
        exporter.flushDimensionText(textH * 0.85)
        exporter.addSheetFrame(xs.last(), ys.last(), title, subtitle = "2D PLAN")
    }

    /**
     * A kind as the sheet names it in prose. Exhaustive on purpose: a kind added to the plan has to be named
     * here before this file compiles, so a new layer cannot reach the sheet as an unnamed omission.
     */
    private fun kindName(kind: PlanElementKind): String = when (kind) {
        PlanElementKind.COLUMN -> "COLUMNS"
        PlanElementKind.FOOTING -> "FOOTINGS"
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
    private fun legend(exporter: DxfExporter, elements: List<PlacedElement>, x0: Double, yBottom: Double, textH: Double) {
        val rows = ArrayList<String>()
        for (t in state.footingTypes) {
            val placed = elements.filter { it.kind == PlanElementKind.FOOTING && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val marks = placed.joinToString(", ") { state.markOf(it) }
            val size = footingSizes[t.id]
            val sizeTxt = if (size != null) "${fmt(size.first)}x${fmt(size.second)}" else "DESIGN FAILED"
            rows += "${t.name} ($marks): $sizeTxt, ${placed.size} OFF"
        }
        for (t in state.columnTypes) {
            val placed = elements.filter { it.kind == PlanElementKind.COLUMN && it.typeId == t.id }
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
        val charW = 0.62 * h
        val cols = listOf(10.0, 22.0, 15.0, 15.0, 13.0)  // width of each column in chars
        val colX = cols.scan(0.0) { acc, c -> acc + c * charW }
        val headerY = belowY - 2.5 * h
        ex.addText(left, headerY, "QUANTITIES SCHEDULE (FROM DESIGN RESULTS)", h * 1.2, "TEXT")
        var y = headerY - 2.0 * h
        val head = listOf("MARK", "TYPE", "CONCRETE m3", "FORMWORK m2", "STEEL kg")
        head.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        for (r in table.elements) {
            y -= 1.6 * h
            val mark = if (r.designConfirmed) r.mark else r.mark + "*"
            val cells = listOf(mark, r.typeName, fmt1(r.concreteM3), fmt1(r.formworkM2), fmt1(r.bbsSteelKg))
            cells.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
        }
        y -= 0.6 * h
        ex.addLine2D(left, y, left + colX.last(), y, "TABLE")
        y -= 1.6 * h
        val tot = listOf("TOTAL", "", fmt1(table.totalConcreteM3), fmt1(table.totalFormworkM2), fmt1(table.totalBbsSteelKg))
        tot.forEachIndexed { c, t -> ex.addText(left + colX[c], y, t, h, "TEXT") }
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

    private fun fmt(v: Double): String = Math.round(v).toString()
}
