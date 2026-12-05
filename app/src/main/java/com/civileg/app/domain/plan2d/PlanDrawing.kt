package com.civileg.app.domain.plan2d

/**
 * What the 2D plan drawing has to show, worked out once from the plan and the design sizes.
 *
 * Pure on purpose: no Compose, no Android, no DXF type appears here, so the same drawing description can
 * feed the page and the exported sheet and the two cannot drift apart. Nothing is invented: a size comes
 * from the design result map, an element whose type has no designed size is marked as failed rather than
 * drawn at a guessed size, and a column with no footing is named instead of quietly disappearing.
 *
 * Marks are the plan's own marks ([PlanState.markOf]), so the drawing, the quantities table and the bill
 * all speak the same names.
 */
object PlanDrawing {

    /** One bay between two grid lines, with the number that dimensions it. */
    data class SpanDim(val fromMm: Double, val toMm: Double, val text: String) {
        val lengthMm: Double get() = toMm - fromMm
    }

    /** One placed element as it is drawn: where its node is, what size the design gave it, what it is called. */
    data class Element(
        val mark: String,
        val kind: PlanElementKind,
        val typeName: String,
        val gridI: Int,
        val gridJ: Int,
        val centreXMm: Double,
        val centreYMm: Double,
        /** Designed width x depth (column) or length x width (footing), mm; null when the design gave none. */
        val sizeMm: Pair<Double, Double>?,
        /** Label for the exported sheet: mark, type and size, or mark and DESIGN FAILED. */
        val label: String,
        val confirmed: Boolean,
        /** The placed element's own id, so a tap can name the element it hit. */
        val elementId: Int = 0,
        /** The design this element is drawn from; null when it has none yet. */
        val designId: Long? = null
    ) {
        /**
         * The only text the page puts on an element: its mark.
         *
         * The page labels every element with its mark alone and leaves the type, the size and the count to
         * the legend under the drawing. A plan of 49 nodes has no room for "F12 2200x2200" at every footing
         * without the labels running into the axis names, and the mark is what the quantities table and the
         * bill use anyway. The exported sheet still writes mark, type and size on each element.
         */
        val pageLabel: String get() = mark
    }

    /**
     * The element a tap on node ([i], [j]) means, or null when that node is empty.
     *
     * A node can carry a column and a footing at once, and both are drawn there. The footing wins, because the
     * footing is the element whose page a tap is asking for when the two overlap: its outline is the larger of
     * the two on the drawing and it is drawn under the column. The order is fixed here rather than left to the
     * caller, so the page and any later hit test cannot disagree about which element was tapped.
     */
    fun elementAt(drawing: Drawing, i: Int, j: Int): Element? =
        drawing.elements.firstOrNull { it.kind == PlanElementKind.FOOTING && it.gridI == i && it.gridJ == j }
            ?: drawing.elements.firstOrNull { it.gridI == i && it.gridJ == j }

    /** One legend row per type actually placed, the way the sheet lists them. */
    data class LegendRow(
        val kind: PlanElementKind,
        val typeName: String,
        val marks: List<String>,
        val sizeText: String,
        val count: Int
    )

    data class Drawing(
        val xLinesMm: List<Double>,
        val yLinesMm: List<Double>,
        /** Axis names: A, B, C on X and 1, 2, 3 on Y. */
        val xLabels: List<String>,
        val yLabels: List<String>,
        val xSpans: List<SpanDim>,
        val ySpans: List<SpanDim>,
        /** Distance between the first and the last line on each axis; zero when there is a single line. */
        val xOverallMm: Double,
        val yOverallMm: Double,
        val elements: List<Element>,
        val legend: List<LegendRow>,
        /** Marks of columns whose node carries no footing, so the page can say which stand alone. */
        val columnsWithoutFooting: List<String>,
        /** Marks whose design result is not a confirmed pass. */
        val unconfirmedMarks: List<String>,
        /** Drawing extents in mm, including the grid overshoot and any element larger than the grid. */
        val minXMm: Double,
        val maxXMm: Double,
        val minYMm: Double,
        val maxYMm: Double
    ) {
        val widthMm: Double get() = (maxXMm - minXMm).coerceAtLeast(1.0)
        val heightMm: Double get() = (maxYMm - minYMm).coerceAtLeast(1.0)
    }

    /** How far the grid lines run past the outermost line, in mm, as the sheet draws them. */
    const val GRID_OVERHANG_MM = 2500.0

    fun of(
        state: PlanState,
        columnSizes: Map<String, Pair<Double, Double>>,
        footingSizes: Map<String, Pair<Double, Double>>,
        unconfirmedMarks: Set<String> = emptySet(),
        /** The plan's layers. An element whose kind is hidden is not drawn and not listed in the legend. */
        layers: List<PlanLayer> = state.layers
    ): Drawing {
        val xs = state.grid.xLines
        val ys = state.grid.yLines

        val elements = state.elements.filter { PlanLayers.isVisible(layers, it.kind) }.map { e ->
            val mark = state.markOf(e)
            val size = if (e.kind == PlanElementKind.COLUMN) columnSizes[e.typeId] else footingSizes[e.typeId]
            val typeName = if (e.kind == PlanElementKind.COLUMN) state.columnType(e.typeId)?.name else state.footingType(e.typeId)?.name
            val name = typeName ?: e.typeId
            val confirmed = mark !in unconfirmedMarks
            Element(
                mark = mark,
                kind = e.kind,
                typeName = name,
                gridI = e.gridI,
                gridJ = e.gridJ,
                centreXMm = xs[e.gridI],
                centreYMm = ys[e.gridJ],
                sizeMm = size,
                label = if (size == null) "$mark DESIGN FAILED"
                else "$mark $name ${fmt(size.first)}x${fmt(size.second)}" + if (confirmed) "" else "*",
                confirmed = confirmed && size != null,
                elementId = e.id,
                designId = e.designId
            )
        }

        var minX = xs.first() - GRID_OVERHANG_MM
        var maxX = xs.last() + GRID_OVERHANG_MM
        var minY = ys.first() - GRID_OVERHANG_MM
        var maxY = ys.last() + GRID_OVERHANG_MM
        for (e in elements) {
            val s = e.sizeMm ?: continue
            minX = minOf(minX, e.centreXMm - s.first / 2)
            maxX = maxOf(maxX, e.centreXMm + s.first / 2)
            minY = minOf(minY, e.centreYMm - s.second / 2)
            maxY = maxOf(maxY, e.centreYMm + s.second / 2)
        }

        return Drawing(
            xLinesMm = xs,
            yLinesMm = ys,
            xLabels = xs.indices.map { axisLabel(it) },
            yLabels = ys.indices.map { (it + 1).toString() },
            xSpans = spans(xs),
            ySpans = spans(ys),
            xOverallMm = xs.last() - xs.first(),
            yOverallMm = ys.last() - ys.first(),
            elements = elements,
            // A hidden kind is not listed either: the legend names what the page draws, and a row for a
            // layer that is switched off would put a count under a drawing that shows none of it.
            legend = legend(state, columnSizes, footingSizes).filter { PlanLayers.isVisible(layers, it.kind) },
            columnsWithoutFooting = state.columnsWithoutFooting().map { state.markOf(it) },
            unconfirmedMarks = elements.filter { !it.confirmed && it.sizeMm != null }.map { it.mark },
            minXMm = minX, maxXMm = maxX, minYMm = minY, maxYMm = maxY
        )
    }

    /**
     * The scale, in pixels per millimetre, at which the whole drawing fits a [widthPx] x [heightPx] box
     * with [marginPx] left clear on every side for the axis names and the dimension chains.
     */
    fun fitScale(drawing: Drawing, widthPx: Float, heightPx: Float, marginPx: Float): Float {
        val usableW = (widthPx - 2 * marginPx).coerceAtLeast(1f)
        val usableH = (heightPx - 2 * marginPx).coerceAtLeast(1f)
        return minOf(usableW / drawing.widthMm.toFloat(), usableH / drawing.heightMm.toFloat())
    }

    /**
     * Average width of a character as a fraction of the text height, for the Android default font.
     * Deliberately generous: the page uses it to decide whether a label fits, so overestimating the
     * width thins labels too early rather than letting them overlap.
     */
    const val CHAR_WIDTH_FACTOR = 0.6f

    fun textWidthPx(text: String, textSizePx: Float): Float = text.length * CHAR_WIDTH_FACTOR * textSizePx

    /**
     * Whether an element label fits between two neighbouring nodes. Labels are drawn only when they do;
     * below that the legend under the drawing still names every type, its marks and its size.
     */
    fun elementLabelsFit(drawing: Drawing, minBayPx: Float, textSizePx: Float): Boolean {
        val widest = drawing.elements.maxOfOrNull { textWidthPx(it.pageLabel, textSizePx) } ?: return false
        return minBayPx >= widest * 1.15f
    }

    /**
     * Whether a footing's box is big enough to hold its own mark inside it, clear of the border.
     *
     * At a 7x7 fit a 2200 footing is about 42 px and holds "F49"; a small footing does not, and then the
     * page leaves the mark off and the legend carries it. A mark that has to touch the box edge reads as
     * part of the border, which is worse than no mark.
     */
    fun footingMarkFits(boxWidthPx: Float, boxHeightPx: Float, mark: String, textSizePx: Float): Boolean {
        if (boxHeightPx < textSizePx * 1.4f) return false
        return boxWidthPx >= textWidthPx(mark, textSizePx) + 4f
    }

    /** Whether a bay's dimension number fits inside the bay on screen. */
    fun dimensionLabelsFit(drawing: Drawing, minBayPx: Float, textSizePx: Float): Boolean {
        val widest = (drawing.xSpans + drawing.ySpans).maxOfOrNull { textWidthPx(it.text, textSizePx) } ?: return false
        return minBayPx >= widest + 8f
    }

    /** Axis name for a line index: A, B ... Z, AA, AB ... */
    fun axisLabel(i: Int): String {
        var n = i
        val sb = StringBuilder()
        do {
            sb.insert(0, ('A' + n % 26))
            n = n / 26 - 1
        } while (n >= 0)
        return sb.toString()
    }

    /** A length as the drawing prints it: whole millimetres. */
    fun fmt(mm: Double): String = Math.round(mm).toString()

    private fun spans(lines: List<Double>): List<SpanDim> =
        (0 until (lines.size - 1).coerceAtLeast(0)).map { i ->
            SpanDim(lines[i], lines[i + 1], fmt(lines[i + 1] - lines[i]))
        }

    private fun legend(
        state: PlanState,
        columnSizes: Map<String, Pair<Double, Double>>,
        footingSizes: Map<String, Pair<Double, Double>>
    ): List<LegendRow> {
        val rows = ArrayList<LegendRow>()
        for (t in state.footingTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.FOOTING && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val size = footingSizes[t.id]
            rows += LegendRow(
                PlanElementKind.FOOTING, t.name,
                placed.map { state.markOf(it) },
                if (size == null) "DESIGN FAILED" else "${fmt(size.first)}x${fmt(size.second)}",
                placed.size
            )
        }
        for (t in state.columnTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.COLUMN && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val size = columnSizes[t.id]
            rows += LegendRow(
                PlanElementKind.COLUMN, t.name,
                placed.map { state.markOf(it) },
                if (size == null) "DESIGN FAILED" else "${fmt(size.first)}x${fmt(size.second)}",
                placed.size
            )
        }
        return rows
    }
}
