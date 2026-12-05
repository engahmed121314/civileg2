package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode

/**
 * Slice 0 of the 2D plan: a rectangular grid on which column and isolated-footing
 * types are placed. This model only stores what the user entered. It performs no
 * design arithmetic: every design value comes from the existing calculation engine
 * (see [PlanQuantities]).
 *
 * Units: mm for lengths, kN for loads, MPa for strengths, kPa for soil capacity.
 */
enum class PlanElementKind { COLUMN, FOOTING }

data class ColumnTypeDef(
    val id: String,
    val name: String,
    val widthMm: Double,
    val depthMm: Double,
    /** Factored axial load, kN, as the column design page expects it. */
    val puKn: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode,
    val clearHeightMm: Double = 3000.0
)

data class FootingTypeDef(
    val id: String,
    val name: String,
    /** Factored column load, kN. */
    val pKn: Double,
    /** Unfactored (service) column load, kN. The engine requires it for single-column footings. */
    val serviceKn: Double,
    val soilKpa: Double,
    val colBMm: Double,
    val colTMm: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

/**
 * One placed element, occupying a footprint on the grid.
 *
 * [gridI] and [gridJ] are the node it starts at (X axis line and Y axis line, 0-based); [toI] and [toJ] are
 * the node it ends at. A column or a footing is a point, so its end node is its start node and the defaults
 * keep every existing caller correct. A beam or a wall runs from one node to another, a slab or a stair
 * covers a rectangle of nodes, and an opening sits inside the run of the wall it belongs to.
 *
 * [designId] is the design row this element is drawn from, in the designs table; null means the element has
 * no design result yet, and the plan then draws it as a plain marker with its mark rather than guessing a
 * size. The plan never holds a second copy of the design's inputs.
 */
data class PlacedElement(
    val id: Int,
    val kind: PlanElementKind,
    val typeId: String,
    val gridI: Int,
    val gridJ: Int,
    val toI: Int = gridI,
    val toJ: Int = gridJ,
    val designId: Long? = null
) {
    /** A point element: a column or a footing, occupying one node. */
    val isPoint: Boolean get() = toI == gridI && toJ == gridJ
}

/** Spans between consecutive grid lines. Lines are at the running sum, starting at 0. */
data class GridSpec(
    val xSpansMm: List<Double>,
    val ySpansMm: List<Double>
) {
    init {
        require(xSpansMm.all { it > 0.0 }) { "X spans must be positive" }
        require(ySpansMm.all { it > 0.0 }) { "Y spans must be positive" }
    }

    val xLines: List<Double> get() = lines(xSpansMm)
    val yLines: List<Double> get() = lines(ySpansMm)

    fun contains(i: Int, j: Int): Boolean = i in xLines.indices && j in yLines.indices

    private fun lines(spans: List<Double>): List<Double> {
        val out = ArrayList<Double>(spans.size + 1)
        var acc = 0.0
        out.add(acc)
        for (s in spans) { acc += s; out.add(acc) }
        return out
    }

    companion object {
        fun uniform(countX: Int, spanXmm: Double, countY: Int, spanYmm: Double) =
            GridSpec(List(countX) { spanXmm }, List(countY) { spanYmm })
    }
}

data class PlanState(
    val grid: GridSpec = GridSpec.uniform(3, 5000.0, 2, 4000.0),
    val columnTypes: List<ColumnTypeDef> = emptyList(),
    val footingTypes: List<FootingTypeDef> = emptyList(),
    val elements: List<PlacedElement> = emptyList(),
    val nextId: Int = 1,
    /**
     * Which layers the plan shows and how each is hatched. Part of the plan, not of the view: a plan reopened
     * tomorrow looks the way it was left. The drawing reads this list and draws nothing for a hidden kind.
     */
    val layers: List<PlanLayer> = PlanLayers.defaults()
) {
    fun columnType(id: String) = columnTypes.firstOrNull { it.id == id }
    fun footingType(id: String) = footingTypes.firstOrNull { it.id == id }

    /** Marks follow placement order per kind: C1, C2 ... and F1, F2 ... */
    fun markOf(e: PlacedElement): String {
        val prefix = if (e.kind == PlanElementKind.COLUMN) "C" else "F"
        val n = elements.filter { it.kind == e.kind }.indexOfFirst { it.id == e.id } + 1
        return "$prefix$n"
    }

    /** Places an element on a grid node; one element per kind per node. Returns this when the node is invalid or taken. */
    fun place(kind: PlanElementKind, typeId: String, i: Int, j: Int): PlanState {
        if (!grid.contains(i, j)) return this
        if (elements.any { it.kind == kind && it.gridI == i && it.gridJ == j }) return this
        val known = if (kind == PlanElementKind.COLUMN) columnType(typeId) != null else footingType(typeId) != null
        if (!known) return this
        return copy(elements = elements + PlacedElement(nextId, kind, typeId, i, j), nextId = nextId + 1)
    }

    /**
     * Places an element over a footprint that may span several nodes. A point element goes through [place],
     * so nothing about columns and footings changes. A run or a rectangle is refused unless both ends are on
     * the grid, and a footprint that overlaps an element of the same kind is refused rather than stacked on it.
     */
    fun placeFootprint(
        kind: PlanElementKind,
        typeId: String,
        fromI: Int, fromJ: Int, toI: Int, toJ: Int,
        designId: Long? = null
    ): PlanState {
        if (!grid.contains(fromI, fromJ) || !grid.contains(toI, toJ)) return this
        val i0 = minOf(fromI, toI); val i1 = maxOf(fromI, toI)
        val j0 = minOf(fromJ, toJ); val j1 = maxOf(fromJ, toJ)
        if (i0 == i1 && j0 == j1) return place(kind, typeId, i0, j0)
        val known = if (kind == PlanElementKind.COLUMN) columnType(typeId) != null else footingType(typeId) != null
        if (!known) return this
        val overlaps = elements.any { e ->
            e.kind == kind && !(e.toI < i0 || e.gridI > i1 || e.toJ < j0 || e.gridJ > j1)
        }
        if (overlaps) return this
        return copy(
            elements = elements + PlacedElement(nextId, kind, typeId, i0, j0, i1, j1, designId),
            nextId = nextId + 1
        )
    }

    fun remove(id: Int): PlanState = copy(elements = elements.filterNot { it.id == id })

    /** True when a footing is placed on the node (i, j). */
    fun hasFootingAt(i: Int, j: Int): Boolean =
        elements.any { it.kind == PlanElementKind.FOOTING && it.gridI == i && it.gridJ == j }

    /** True when a column is placed on the node (i, j). */
    fun hasColumnAt(i: Int, j: Int): Boolean =
        elements.any { it.kind == PlanElementKind.COLUMN && it.gridI == i && it.gridJ == j }

    /**
     * The columns whose node carries no footing: the ones the drawing has to name instead of
     * quietly showing a column standing alone.
     */
    fun columnsWithoutFooting(): List<PlacedElement> =
        elements.filter { it.kind == PlanElementKind.COLUMN && !hasFootingAt(it.gridI, it.gridJ) }

    /**
     * Places [footingTypeId] under every column that has no footing yet, and changes nothing else.
     *
     * A footing on the same node as a column is a footing under that column. Nothing is placed on a
     * node without a column, an existing footing keeps its own type, and a node is never given a
     * second footing. Returns this unchanged when the type is not one the user defined, so a call
     * can never place a type that was never entered. Sizes are not decided here: they come from the
     * design result, as they do for every other element.
     */
    fun distributeFootings(footingTypeId: String): PlanState {
        if (footingType(footingTypeId) == null) return this
        var out = this
        for (c in elements.filter { it.kind == PlanElementKind.COLUMN }) {
            if (out.hasFootingAt(c.gridI, c.gridJ)) continue
            out = out.place(PlanElementKind.FOOTING, footingTypeId, c.gridI, c.gridJ)
        }
        return out
    }

    /**
     * Places [columnTypeId] on every grid intersection that has no column yet, and changes nothing else.
     *
     * Returns this unchanged when the type is not one the user defined. Existing columns and footings
     * are left exactly as they are, so this can be used on a partly placed layout.
     */
    fun fillColumns(columnTypeId: String): PlanState {
        if (columnType(columnTypeId) == null) return this
        var out = this
        for (i in grid.xLines.indices) {
            for (j in grid.yLines.indices) {
                if (out.hasColumnAt(i, j)) continue
                out = out.place(PlanElementKind.COLUMN, columnTypeId, i, j)
            }
        }
        return out
    }
}
