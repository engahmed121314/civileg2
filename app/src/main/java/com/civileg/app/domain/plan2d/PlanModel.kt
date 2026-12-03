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

/** One placed element. [gridI] indexes the X axis line, [gridJ] the Y axis line (0-based). */
data class PlacedElement(
    val id: Int,
    val kind: PlanElementKind,
    val typeId: String,
    val gridI: Int,
    val gridJ: Int
)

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

/**
 * Site inputs for plan quantities. These are not design values: the engine does not know
 * the dig, the blinding or the neck, so the user enters them here.
 * workingSpaceMm = 500 and neckHeightMm = 1000 are app defaults, labelled as such on the
 * plan page and editable. excavationDepthMm = 0 and blindingThicknessMm = 0 mean the user
 * has not asked for those BOQ rows, and the rows stay off the sheet.
 * [neckHeightMm] replaces the old habit of pricing a full clear-height column under every
 * footing: concrete, formwork and the bar schedule for a placed column all use the neck.
 */
data class PlanSiteInputs(
    val excavationDepthMm: Double = 0.0,
    val workingSpaceMm: Double = 500.0,
    val blindingThicknessMm: Double = 0.0,
    val neckHeightMm: Double = 1000.0
) {
    init {
        require(excavationDepthMm >= 0.0) { "Dig depth must not be negative" }
        require(workingSpaceMm >= 0.0) { "Working space must not be negative" }
        require(blindingThicknessMm >= 0.0) { "Blinding thickness must not be negative" }
        require(neckHeightMm > 0.0) { "Neck height must be positive" }
    }
}

data class PlanState(
    val grid: GridSpec = GridSpec.uniform(3, 5000.0, 2, 4000.0),
    val columnTypes: List<ColumnTypeDef> = emptyList(),
    val footingTypes: List<FootingTypeDef> = emptyList(),
    val elements: List<PlacedElement> = emptyList(),
    val nextId: Int = 1,
    val site: PlanSiteInputs = PlanSiteInputs()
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

    fun remove(id: Int): PlanState = copy(elements = elements.filterNot { it.id == id })
}
