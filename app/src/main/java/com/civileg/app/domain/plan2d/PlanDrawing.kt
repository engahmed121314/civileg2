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
        /**
         * A beam's two ends in mm, from the node it starts on to the node it ends on; null for a kind that is not a
         * line. The segment IS the beam's span, so the drawing and the page read one length.
         */
        val segmentMm: Pair<Pair<Double, Double>, Pair<Double, Double>>? = null,
        /**
         * The rectangle a hordi panel covers (its bay) or a raft covers (the plot), in mm as (minX, minY) to
         * (maxX, maxY); null for a kind that is not an area.
         */
        val outlineMm: Pair<Pair<Double, Double>, Pair<Double, Double>>? = null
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
     * One legend row per type actually placed, the way the sheet lists them.
     *
     * [sizeText] is the size the design result gives, which is the size the board draws. [typedText] is the size the
     * engineer typed into the type, carried only when the two differ: a rectangle drawn at one size under a type he
     * entered at another is a number that contradicts the one he typed, and the board says which is which instead of
     * showing one of them silently. Null when they agree, so a row never repeats the same size twice.
     */
    data class LegendRow(
        val kind: PlanElementKind,
        val typeName: String,
        val marks: List<String>,
        val sizeText: String,
        val count: Int,
        val typedText: String? = null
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

    /** How far the grid lines run past the outermost line, in mm, as the sheet draws them. */
    const val GRID_OVERHANG_MM = 2500.0

    fun of(
        state: PlanState,
        columnSizes: Map<String, Pair<Double, Double>>,
        footingSizes: Map<String, Pair<Double, Double>>,
        unconfirmedMarks: Set<String> = emptySet()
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
            val confirmed = mark !in unconfirmedMarks
            when (e.kind) {
                PlanElementKind.COLUMN, PlanElementKind.FOOTING -> {
                    val size = if (e.kind == PlanElementKind.COLUMN) columnSizes[e.typeId] else footingSizes[e.typeId]
                    val typeName = if (e.kind == PlanElementKind.COLUMN) state.columnType(e.typeId)?.name else state.footingType(e.typeId)?.name
                    val name = typeName ?: e.typeId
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
                        confirmed = confirmed && size != null
                    )
                }
                // A beam is the segment between two nodes, and the segment is its span. No design has run on it from
                // here, so it is drawn at the section he entered and it is not marked as a confirmed design.
                PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> {
                    val bt = state.beamType(e.typeId)
                    val from = xs[e.gridI] to ys[e.gridJ]
                    val to = if (e.kind == PlanElementKind.BEAM_X) xs[e.gridI + 1] to ys[e.gridJ]
                    else xs[e.gridI] to ys[e.gridJ + 1]
                    val name = bt?.name ?: e.typeId
                    Element(
                        mark = mark, kind = e.kind, typeName = name,
                        gridI = e.gridI, gridJ = e.gridJ,
                        centreXMm = (from.first + to.first) / 2.0,
                        centreYMm = (from.second + to.second) / 2.0,
                        sizeMm = bt?.let { it.widthMm to it.depthMm },
                        label = if (bt == null) "$mark DESIGN FAILED"
                        else "$mark $name ${fmt(bt.widthMm)}x${fmt(bt.depthMm)}",
                        confirmed = false,
                        segmentMm = from to to
                    )
                }
                // A hordi panel is its bay; a raft is the plot. Both are areas, and the number on them is the
                // thickness the type carries.
                PlanElementKind.HORDI, PlanElementKind.RAFT -> {
                    val name = if (e.kind == PlanElementKind.HORDI) state.hordiType(e.typeId)?.name
                    else state.raftType(e.typeId)?.name
                    val thickness = if (e.kind == PlanElementKind.HORDI) state.hordiType(e.typeId)?.totalThicknessMm
                    else state.raftType(e.typeId)?.thicknessMm
                    val lo = if (e.kind == PlanElementKind.HORDI) xs[e.gridI] to ys[e.gridJ] else xs.first() to ys.first()
                    val hi = if (e.kind == PlanElementKind.HORDI) xs[e.gridI + 1] to ys[e.gridJ + 1]
                    else xs.last() to ys.last()
                    Element(
                        mark = mark, kind = e.kind, typeName = name ?: e.typeId,
                        gridI = e.gridI, gridJ = e.gridJ,
                        centreXMm = (lo.first + hi.first) / 2.0,
                        centreYMm = (lo.second + hi.second) / 2.0,
                        sizeMm = null,
                        label = if (thickness == null) "$mark DESIGN FAILED"
                        else "$mark ${name ?: e.typeId} t=${fmt(thickness)}",
                        confirmed = false,
                        outlineMm = lo to hi
                    )
                }
            }
        }

        // An axis with no spans has no lines: there is nothing to hang an overhang on, so the extents start at the
        // origin and the elements below widen them. A drawing of an empty grid is empty, not a dot at (0, 0).
        var minX = (xs.firstOrNull() ?: 0.0) - GRID_OVERHANG_MM
        var maxX = (xs.lastOrNull() ?: 0.0) + GRID_OVERHANG_MM
        var minY = (ys.firstOrNull() ?: 0.0) - GRID_OVERHANG_MM
        var maxY = (ys.lastOrNull() ?: 0.0) + GRID_OVERHANG_MM
        for (e in elements) {
            val s = e.sizeMm ?: continue
            // A beam and a panel lie inside the grid they are drawn on; only a node element can reach past it.
            if (e.segmentMm != null || e.outlineMm != null) continue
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
            legend = legend(state, columnSizes, footingSizes),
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

    /** A length as the drawing prints it: whole millimetres. Element sizes and marks keep this. */
    fun fmt(mm: Double): String = Math.round(mm).toString()

    /**
     * A dimension as the board prints it: metres to two decimals, as the site plan he gave us reads.
     *
     * The model stays in millimetres - every span, size and volume is computed in them - and only the label on the
     * dimension chain changes. A board read on site is read in metres, and "4.00" beside a bay is a dimension an
     * engineer can check against a tape; "4000" beside it makes him do the division.
     */
    fun dimText(mm: Double): String = String.format(java.util.Locale.US, "%.2f", mm / 1000.0)

    private fun spans(lines: List<Double>): List<SpanDim> =
        (0 until (lines.size - 1).coerceAtLeast(0)).map { i ->
            SpanDim(lines[i], lines[i + 1], dimText(lines[i + 1] - lines[i]))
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
            val sizeText = if (size == null) "DESIGN FAILED" else "${fmt(size.first)}x${fmt(size.second)}"
            val typed = "${fmt(t.widthMm)}x${fmt(t.depthMm)}"
            rows += LegendRow(
                PlanElementKind.COLUMN, t.name,
                placed.map { state.markOf(it) },
                sizeText,
                placed.size,
                // The board draws the designed section. When the design moved it away from the section he typed, the row
                // says so: the two numbers are different facts and one must not stand in for the other in silence.
                typedText = typed.takeIf { it != sizeText }
            )
        }
        for (t in state.beamTypes) {
            val placed = state.elements.filter {
                (it.kind == PlanElementKind.BEAM_X || it.kind == PlanElementKind.BEAM_Y) && it.typeId == t.id
            }
            if (placed.isEmpty()) continue
            // A beam's length is the segments it sits on, so the row carries the total the plan measures. The type
            // carries no span, so there is no second length it could disagree with.
            val lengthM = placed.sumOf { state.beamLengthMm(it) } / 1000.0
            rows += LegendRow(
                PlanElementKind.BEAM_X, t.name,
                placed.map { state.markOf(it) },
                "${fmt(t.widthMm)}x${fmt(t.depthMm)}, " + String.format(java.util.Locale.US, "%.2f", lengthM) + " m",
                placed.size
            )
        }
        for (t in state.hordiTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.HORDI && it.typeId == t.id }
            if (placed.isEmpty()) continue
            val areaM2 = placed.sumOf { state.bayAreaM2(it.gridI, it.gridJ) }
            rows += LegendRow(
                PlanElementKind.HORDI, t.name,
                placed.map { state.markOf(it) },
                "t=" + fmt(t.totalThicknessMm) + ", " + String.format(java.util.Locale.US, "%.2f", areaM2) + " m2",
                placed.size
            )
        }
        for (t in state.raftTypes) {
            val placed = state.elements.filter { it.kind == PlanElementKind.RAFT && it.typeId == t.id }
            if (placed.isEmpty()) continue
            rows += LegendRow(
                PlanElementKind.RAFT, t.name,
                placed.map { state.markOf(it) },
                "t=" + fmt(t.thicknessMm) + ", " + String.format(java.util.Locale.US, "%.2f", state.plotAreaM2) + " m2",
                placed.size
            )
        }
        return rows
    }
}
