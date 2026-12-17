package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices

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
    /** ECP 6-4-2 sidesway condition. Null until the engineer chooses one; the design then reports no verdict. */
    val bracing: ColumnBracing? = null,
    /** End ratios of Eq 6-35, 1 at a fixed end and 10 at a hinged one. Null until both are entered. */
    val alpha1: Double? = null,
    val alpha2: Double? = null
)

/**
 * One storey of the building.
 *
 * Two numbers, both entered. [heightMm] is the height floor to floor: the column's physical length, which the
 * concrete and formwork volumes and the bar lengths use. [structuralDepthMm] is the beam or slab depth at that
 * floor, and clear height = height - depth, which is what the column design uses for slenderness and buckling.
 *
 * Neither is defaulted. A storey whose depth has not been entered has no clear height, and the quantities say
 * so on the element's row rather than substituting a depth or a height nobody typed.
 */
data class Storey(
    val id: Int,
    val heightMm: Double,
    val structuralDepthMm: Double? = null,
    /** The rooms drawn on this storey, in the order they were drawn. A room belongs to one storey. */
    val rooms: List<Room> = emptyList()
) {
    /** Floor to floor minus the structural depth, or null when the depth is missing or leaves nothing clear. */
    val clearHeightMm: Double? get() = structuralDepthMm?.let { heightMm - it }?.takeIf { it > 0.0 }

    /** Adds a room, numbered after the highest one on this storey. */
    fun addRoom(type: RoomType, corners: List<RoomNode>): Storey {
        val id = (rooms.maxOfOrNull { it.id } ?: 0) + 1
        return copy(rooms = rooms + Room(id, type, corners))
    }

    fun removeRoom(id: Int): Storey = copy(rooms = rooms.filterNot { it.id == id })
}

/**
 * The room types a plan carries. A bathroom is one of them, not a separate idea: counting the bathrooms on a
 * storey is counting the rooms of this type.
 */
enum class RoomType { BEDROOM, LIVING, KITCHEN, BATHROOM, CORRIDOR, BALCONY, STORAGE, OTHER }

/**
 * A room's corner: a node on the grid.
 *
 * Rooms are drawn on the axes the engineer entered, so an area is exact from his spans and a room edge can
 * never float in the middle of a bay with a position nobody typed. A partition that needs its own line gets a
 * span of its own.
 */
data class RoomNode(val i: Int, val j: Int)

/** A room: its type and the corners it is closed through. The area comes from the grid, never from a stored number. */
data class Room(val id: Int, val type: RoomType, val corners: List<RoomNode>)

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

    /**
     * True when the engineer has not entered the plot's grid yet.
     *
     * A plan starts with no grid rather than with an invented one. Three 5000 bays and two 4000 bays were a default
     * nobody typed, and a drawing of a plot that is not his is worse than a drawing with nothing on it: the numbers on
     * this page dimension what he entered, or they mean nothing. Nothing can be placed until a grid exists, and the
     * page says so where the drawing would be.
     */
    val isEmpty: Boolean get() = xSpansMm.isEmpty() || ySpansMm.isEmpty()

    fun contains(i: Int, j: Int): Boolean = i in xLines.indices && j in yLines.indices

    /**
     * The area of a room in m2, by the shoelace formula over the grid lines its corners sit on.
     *
     * Zero when the room is not a closed polygon of three or more corners or when a corner is not on the grid:
     * there is no area to report for a shape that is not on his axes, and a made-up one would be worse.
     */
    fun roomAreaM2(room: Room): Double {
        if (room.corners.size < 3) return 0.0
        var twiceArea = 0.0
        for (k in room.corners.indices) {
            val a = room.corners[k]
            val b = room.corners[(k + 1) % room.corners.size]
            if (!contains(a.i, a.j) || !contains(b.i, b.j)) return 0.0
            twiceArea += xLines[a.i] * yLines[b.j] - xLines[b.i] * yLines[a.j]
        }
        return kotlin.math.abs(twiceArea) / 2.0 / 1_000_000.0
    }

    /**
     * The grid lines the spans describe. No spans means no lines: the single 0.0 that a naive running sum would
     * produce is a node nobody entered, and a fabricated node becomes a column placed on a drawing.
     */
    private fun lines(spans: List<Double>): List<Double> {
        if (spans.isEmpty()) return emptyList()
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
    /** No grid until he enters one: see [GridSpec.isEmpty]. */
    val grid: GridSpec = GridSpec(emptyList(), emptyList()),
    /**
     * The building's storeys, defined once. A fresh plan has none: a column's height is the storeys it runs
     * through, and until the engineer enters them there is no height to compute with.
     */
    val storeys: List<Storey> = emptyList(),
    /** The storey the plan is drawn for. Rooms belong to a storey; the columns run through all of them. */
    val activeStoreyId: Int? = null,
    /**
     * The unit prices he typed for this plan, and nothing else. Every rate is null until he enters one, and a
     * rate that is null leaves its line NOT PRICED rather than substituting a rate built into the app: a cost
     * the engineer did not put a price behind is a number that reads as his and is not.
     */
    val prices: MaterialPrices = MaterialPrices(),
    val columnTypes: List<ColumnTypeDef> = emptyList(),
    val footingTypes: List<FootingTypeDef> = emptyList(),
    val elements: List<PlacedElement> = emptyList(),
    val nextId: Int = 1,
    /**
     * The id the next storey takes. It is a high-water mark rather than a count: a removed storey's id is never
     * handed out again, so a storey that still carries that id on a saved drawing cannot come back as another one.
     */
    val nextStoreyId: Int = 1
) {
    fun columnType(id: String) = columnTypes.firstOrNull { it.id == id }
    fun footingType(id: String) = footingTypes.firstOrNull { it.id == id }

    /** Marks follow placement order per kind: C1, C2 ... and F1, F2 ... */
    fun markOf(e: PlacedElement): String {
        val prefix = if (e.kind == PlanElementKind.COLUMN) "C" else "F"
        val n = elements.filter { it.kind == e.kind }.indexOfFirst { it.id == e.id } + 1
        return "$prefix$n"
    }

    /**
     * Places one footing of [typeId] under every column that has none.
     *
     * A footing type in the list did nothing until every node was tapped again, so the legend went on saying the
     * columns had no footing while a footing sat on the page. One press puts one under each column that lacks one;
     * the caller counts the difference and says how many it placed.
     */
    fun withFootingsUnderColumns(typeId: String): PlanState {
        if (footingType(typeId) == null) return this
        var s = this
        for (c in elements.filter { it.kind == PlanElementKind.COLUMN }) {
            val has = s.elements.any {
                it.kind == PlanElementKind.FOOTING && it.gridI == c.gridI && it.gridJ == c.gridJ
            }
            if (!has) s = s.place(PlanElementKind.FOOTING, typeId, c.gridI, c.gridJ)
        }
        return s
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

    /**
     * The plan with a new grid, and only the elements that still sit on it.
     *
     * A smaller grid cannot hold the elements that were on the lines it no longer has, so they go. What they are is
     * [GridChange.removedMarks], and the page says which ones: an element that disappears because the engineer retyped
     * the bays must not vanish without a word, which is a different thing from the engineer deleting it.
     */
    fun withGrid(grid: GridSpec): GridChange {
        val removed = elements.filter { !grid.contains(it.gridI, it.gridJ) }
        return GridChange(
            state = copy(grid = grid, elements = elements - removed.toSet()),
            removedMarks = removed.map { markOf(it) }
        )
    }

    /** The plan after a grid change, and the marks the change removed. */
    data class GridChange(val state: PlanState, val removedMarks: List<String>)

    /** Adds a storey, numbered from the high-water mark so a removed storey's id is never reused. */
    fun addStorey(heightMm: Double, structuralDepthMm: Double?): PlanState {
        val id = nextStoreyId
        return copy(
            storeys = storeys + Storey(id, heightMm, structuralDepthMm),
            activeStoreyId = activeStoreyId ?: id,
            nextStoreyId = id + 1
        )
    }

    /** Removes a storey; when it was the active one, the first storey left takes over. */
    fun removeStorey(id: Int): PlanState {
        val left = storeys.filterNot { it.id == id }
        return copy(
            storeys = left,
            activeStoreyId = if (activeStoreyId == id) left.firstOrNull()?.id else activeStoreyId
        )
    }

    fun selectStorey(id: Int): PlanState = if (storeys.any { it.id == id }) copy(activeStoreyId = id) else this

    fun storey(id: Int?): Storey? = storeys.firstOrNull { it.id == id }

    /** The rooms of the storey the plan is drawn for. */
    val rooms: List<Room> get() = storey(activeStoreyId)?.rooms.orEmpty()

    /**
     * The rooms whose every corner still sits on the grid.
     *
     * A grid the engineer retypes can leave a room with a corner on a line that no longer exists. Such a room is
     * not drawn and its area is not claimed, because a corner off the axes has no position to draw at and an
     * area for it would be a guess. The room is kept, not deleted: the page reports it rather than losing it.
     */
    val roomsOnGrid: List<Room> get() = rooms.filter { r -> r.corners.all { grid.contains(it.i, it.j) } }

    /** The rooms of the active storey whose corners no longer sit on the grid, so the page can say so. */
    val roomsOffGrid: List<Room> get() = rooms - roomsOnGrid.toSet()

    /** True when every corner of the room still sits on the grid, so the room can be drawn and its area claimed. */
    fun isOnGrid(room: Room): Boolean = room.corners.all { grid.contains(it.i, it.j) }

    /**
     * The rooms a grid change left stranded, each with the number it carries on its storey.
     *
     * A room the drawing cannot show is still the engineer's room: it is kept, and the page names it by the number and
     * the type he gave it, with its own delete beside it. A count alone told him something was wrong and left him no
     * way to find which room, and a row printing an area of 0.00 for a room nobody could measure read as a measured
     * fact. This is the list the page names them from.
     */
    fun strandedRooms(): List<Pair<Int, Room>> =
        rooms.mapIndexedNotNull { index, room -> if (isOnGrid(room)) null else (index + 1) to room }

    /**
     * Adds a room to the active storey.
     *
     * Refused, returning this unchanged, when there is no active storey, when fewer than three corners are
     * given, when two corners are the same node, or when a corner is not on the grid: a room whose area would
     * be a guess is not added at all.
     */
    fun addRoom(type: RoomType, corners: List<RoomNode>): PlanState {
        val active = storey(activeStoreyId) ?: return this
        if (corners.size < 3) return this
        if (corners.map { it.i to it.j }.toSet().size != corners.size) return this
        if (corners.any { !grid.contains(it.i, it.j) }) return this
        return copy(storeys = storeys.map { if (it.id == active.id) it.addRoom(type, corners) else it })
    }

    fun removeRoom(id: Int): PlanState {
        val active = storey(activeStoreyId) ?: return this
        return copy(storeys = storeys.map { if (it.id == active.id) it.removeRoom(id) else it })
    }

    /** The room's area in m2, computed from the grid rather than stored. */
    fun roomAreaM2(room: Room): Double = grid.roomAreaM2(room)

    /** The building's height: the sum of the storey heights, because a column runs through every storey. */
    val totalHeightMm: Double get() = storeys.sumOf { it.heightMm }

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
