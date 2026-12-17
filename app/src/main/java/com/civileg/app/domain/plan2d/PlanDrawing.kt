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
        /** The flags the design's own numbers produced for this element; empty when none. */
        val risks: List<PlanElementReport.Risk> = emptyList(),
        /**
         * The safety ratio the design reported for this element, from the same row the table prints. Null when the
         * design produced none - an element that was never assessed has no ratio, and a zero drawn there would be
         * a number the design never formed.
         */
        val utilization: Double? = null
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

        /** The ratio as the drawing prints it, to two decimals, or null when the design reported none. */
        val ratioText: String? get() = utilization?.let { ratioFmt(it) }
    }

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
        val maxYMm: Double,
        /** The rooms of the storey being drawn, under the structure. Empty when none is drawn. */
        val rooms: List<RoomShape> = emptyList()
    ) {
        /** Marks carrying a flag, so the page and the sheet can name them under the drawing. */
        val riskMarks: List<String> get() = elements.filter { it.risks.isNotEmpty() }.map { it.mark }
        val widthMm: Double get() = (maxXMm - minXMm).coerceAtLeast(1.0)
        val heightMm: Double get() = (maxYMm - minYMm).coerceAtLeast(1.0)
    }

    /** One room as the page and the sheet draw it: the polygon in mm and the label at its centre. */
    data class RoomShape(val label: String, val pointsMm: List<Pair<Double, Double>>, val areaM2: Double)

    /**
     * A room's label: its number on the storey, its type and its area.
     *
     * English on purpose and shared by the page and the sheet, like every other label the drawing carries, so the
     * two cannot disagree; the room list under the drawing is the localized one.
     */
    fun roomLabel(index: Int, room: Room, areaM2: Double): String =
        "ROOM ${index + 1} ${room.type.name} " +
            String.format(java.util.Locale.US, "%.2f", areaM2) + " m2"

    /**
     * What a mark with no size says: that it was never assessed, in the engine's own words, or that the design failed.
     *
     * The distinction is the whole point. "DESIGN FAILED" is a verdict about a design that ran and did not pass;
     * "NOT ASSESSED" is a statement that no design could be made because inputs were missing, and it names them.
     * Telling an engineer his section failed when the page is waiting for two numbers is an accusation, and it is
     * the one this drawing used to make.
     */
    /**
     * The legend's size cell for one type: its size, with the engine's refusal appended when the design behind that
     * size was never assessed, and the not-assessed wording alone when there is no size at all.
     */
    fun legendSizeText(marks: List<String>, size: Pair<Double, Double>?, refusals: Map<String, String>): String {
        val refusal = marks.firstNotNullOfOrNull { refusals[it]?.takeIf { r -> r.isNotBlank() } }
        return when {
            size != null && refusal != null -> "${fmt(size.first)}x${fmt(size.second)} NOT ASSESSED ($refusal)"
            size != null -> "${fmt(size.first)}x${fmt(size.second)}"
            else -> refusedOrFailed(marks.firstOrNull().orEmpty(), refusals)
        }
    }

    fun refusedOrFailed(mark: String, refusals: Map<String, String>): String {
        val refusal = refusals[mark]?.takeIf { it.isNotBlank() }
        return if (refusal != null) "$mark NOT ASSESSED ($refusal)" else "$mark DESIGN FAILED"
    }

    /** How far the grid lines run past the outermost line, in mm, as the sheet draws them. */
    const val GRID_OVERHANG_MM = 2500.0

    fun of(
        state: PlanState,
        columnSizes: Map<String, Pair<Double, Double>>,
        footingSizes: Map<String, Pair<Double, Double>>,
        unconfirmedMarks: Set<String> = emptySet(),
        /** Flags per element mark, from PlanElementReport. Empty when the page has no design rows yet. */
        risks: Map<String, List<PlanElementReport.Risk>> = emptyMap(),
        /**
         * The engine's own refusal per element mark, from PlanQuantities.ElementRow.refusal: present only where the
         * design was NOT ASSESSED for inputs it did not get. A design that was assessed and failed a check carries
         * none, and that element keeps the failure wording, because a failed verdict is not a missing input.
         */
        refusals: Map<String, String> = emptyMap(),
        /**
         * The safety ratio per element mark, from the same rows the table prints (PlanQuantities.ElementRow
         * .utilization). The drawing reads it; it never recomputes a ratio of its own, so the number on the plan and
         * the number in the table cannot become two answers to one question.
         */
        utilizations: Map<String, Double?> = emptyMap()
    ): Drawing {
        val xs = state.grid.xLines
        val ys = state.grid.yLines

        // No grid entered yet: there is nothing to draw, nothing to dimension and nothing to place on. A drawing of an
        // invented bay is what this page used to open with, and it read as the engineer's own plot.
        if (xs.isEmpty() || ys.isEmpty()) {
            return Drawing(
                xLinesMm = emptyList(), yLinesMm = emptyList(),
                xLabels = emptyList(), yLabels = emptyList(),
                xSpans = emptyList(), ySpans = emptyList(),
                xOverallMm = 0.0, yOverallMm = 0.0,
                elements = emptyList(), legend = emptyList(),
                columnsWithoutFooting = emptyList(), unconfirmedMarks = emptyList(),
                minXMm = 0.0, maxXMm = 0.0, minYMm = 0.0, maxYMm = 0.0
            )
        }

        val elements = state.elements.map { e ->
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
                // A refusal wins over the size, because the size is real and the design behind it was never
                // assessed: printing the section alone would read as a designed member. The refusal is the engine's
                // own string, so the sheet says exactly what the design said.
                label = when {
                    refusals[mark]?.isNotBlank() == true && size != null ->
                        "$mark $name ${fmt(size.first)}x${fmt(size.second)} NOT ASSESSED (${refusals[mark]})"
                    size == null -> refusedOrFailed(mark, refusals)
                    else -> "$mark $name ${fmt(size.first)}x${fmt(size.second)}" + if (confirmed) "" else "*"
                },
                confirmed = confirmed && size != null,
                risks = risks[mark].orEmpty(),
                utilization = utilizations[mark]
            )
        }

        // An axis with no spans has no lines: there is nothing to hang an overhang on, so the extents start at the
        // origin and the elements below widen them. A drawing of an empty grid is empty, not a dot at (0, 0).
        var minX = (xs.firstOrNull() ?: 0.0) - GRID_OVERHANG_MM
        var maxX = (xs.lastOrNull() ?: 0.0) + GRID_OVERHANG_MM
        var minY = (ys.firstOrNull() ?: 0.0) - GRID_OVERHANG_MM
        var maxY = (ys.lastOrNull() ?: 0.0) + GRID_OVERHANG_MM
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
            xOverallMm = (xs.lastOrNull() ?: 0.0) - (xs.firstOrNull() ?: 0.0),
            yOverallMm = (ys.lastOrNull() ?: 0.0) - (ys.firstOrNull() ?: 0.0),
            elements = elements,
            legend = legend(state, columnSizes, footingSizes, refusals),
            columnsWithoutFooting = state.columnsWithoutFooting().map { state.markOf(it) },
            unconfirmedMarks = elements.filter { !it.confirmed && it.sizeMm != null }.map { it.mark },
            minXMm = minX, maxXMm = maxX, minYMm = minY, maxYMm = maxY,
            rooms = state.roomsOnGrid.mapIndexed { i, room ->
                RoomShape(
                    label = roomLabel(i, room, state.roomAreaM2(room)),
                    pointsMm = room.corners.map { xs[it.i] to ys[it.j] },
                    areaM2 = state.roomAreaM2(room)
                )
            }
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

    /** A ratio to two decimals, in the same locale-independent form as every other number the drawing prints. */
    fun ratioFmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

    private fun spans(lines: List<Double>): List<SpanDim> =
        (0 until (lines.size - 1).coerceAtLeast(0)).map { i ->
            SpanDim(lines[i], lines[i + 1], fmt(lines[i + 1] - lines[i]))
        }

    private fun legend(
        state: PlanState,
        columnSizes: Map<String, Pair<Double, Double>>,
        footingSizes: Map<String, Pair<Double, Double>>,
        refusals: Map<String, String> = emptyMap()
    ): List<LegendRow> {
        val rows = ArrayList<LegendRow>()
        for (t in state.footingTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.FOOTING && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val size = footingSizes[t.id]
            val marks = placed.map { state.markOf(it) }
            rows += LegendRow(
                PlanElementKind.FOOTING, t.name,
                marks,
                legendSizeText(marks, size, refusals),
                placed.size
            )
        }
        for (t in state.columnTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.COLUMN && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val size = columnSizes[t.id]
            val marks = placed.map { state.markOf(it) }
            rows += LegendRow(
                PlanElementKind.COLUMN, t.name,
                marks,
                legendSizeText(marks, size, refusals),
                placed.size
            )
        }
        return rows
    }
}
