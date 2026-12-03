package com.civileg.app.domain.plan2d

import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.DxfExporter

/**
 * Writes the plan as DXF: grid lines with axis labels and span dimensions, column
 * outlines, footing outlines and marks. English-only text. Element sizes come from the
 * design results already computed in [PlanQuantities]; nothing is re-derived here.
 *
 * Footings are drawn centred on their grid node, as the engine designs them.
 */
class PlanDxfBuilder(
    private val state: PlanState,
    private val columnSizes: Map<String, Pair<Double, Double>>,
    private val footingSizes: Map<String, Pair<Double, Double>>,
    private val title: String = "PLAN - COLUMNS AND FOOTINGS",
    /** When present, a quantities schedule is drawn below the plan so the sheet equals the table. */
    private val quantities: PlanQuantities.PlanQuantityTable? = null
) : DxfDrawable {

    override fun exportToDxf(exporter: DxfExporter) {
        val xs = state.grid.xLines
        val ys = state.grid.yLines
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

        // Span dimensions below the plan (X) and left of the plan (Y)
        for (i in 0 until xs.size - 1) {
            exporter.addDimensionH(xs[i], xs[i + 1], ys.first() - ext - 600.0, fmt(xs[i + 1] - xs[i]), "DIMS")
        }
        for (j in 0 until ys.size - 1) {
            exporter.addDimensionV(ys[j], ys[j + 1], xs.first() - ext - 900.0, fmt(ys[j + 1] - ys[j]), "DIMS")
        }

        // Footings first so column outlines draw over them
        for (e in state.elements.filter { it.kind == PlanElementKind.FOOTING }) {
            val size = footingSizes[e.typeId] ?: continue
            val (len, wid) = size
            val cx = xs[e.gridI]; val cy = ys[e.gridJ]
            exporter.addPolyline(rect(cx, cy, len, wid), "FOOTINGS", closed = true)
            exporter.addText(cx - len / 2 + 50.0, cy - wid / 2 - textH - 50.0,
                "${state.markOf(e)} ${fmt(len)}x${fmt(wid)}", textH, "TEXT")
        }
        for (e in state.elements.filter { it.kind == PlanElementKind.COLUMN }) {
            val size = columnSizes[e.typeId] ?: continue
            val (w, d) = size
            val cx = xs[e.gridI]; val cy = ys[e.gridJ]
            exporter.addPolyline(rect(cx, cy, w, d), "COLUMNS", closed = true)
            exporter.addText(cx + w / 2 + 50.0, cy + d / 2 + 50.0,
                "${state.markOf(e)} ${fmt(w)}x${fmt(d)}", textH, "TEXT")
        }

        exporter.addText(xs.first(), ys.last() + ext + 500.0, title, textH * 1.5, "TEXT")
        exporter.addText(xs.first(), ys.last() + ext + 250.0,
            "QUANTITIES AND SIZES FROM DESIGN RESULTS. NOT A STRUCTURAL SAFETY CONFIRMATION.", textH * 0.8, "TEXT")

        quantities?.let { quantitiesSchedule(exporter, it, xs.first(), ys.first() - ext - 600.0, textH) }

        // Frame last: the border and title block clamp to everything drawn above, including the schedule.
        exporter.addSheetFrame(xs.last(), ys.last(), title, subtitle = "2D PLAN")
    }

    /**
     * One row per placed element (mark, type, concrete m3, formwork m2, net BBS steel kg) plus a
     * totals row, drawn below the span dimensions. Numbers come straight from the table; a mark
     * whose design is not a confirmed pass is listed with an asterisk and named under the table.
     */
    private fun quantitiesSchedule(
        ex: DxfExporter,
        table: PlanQuantities.PlanQuantityTable,
        left: Double,
        belowY: Double,
        textH: Double
    ) {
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
