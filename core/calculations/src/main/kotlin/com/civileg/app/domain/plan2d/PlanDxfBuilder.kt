package com.civileg.app.domain.plan2d

import com.civileg.core.text.Math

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
    private val title: String = "PLAN - COLUMNS AND FOOTINGS"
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
    }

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
