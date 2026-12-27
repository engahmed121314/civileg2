package com.civileg.app.domain.plan2d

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
enum class PlanElementKind {
    COLUMN,
    FOOTING,
    /** A beam along X, from the node (i, j) to the node (i + 1, j): one segment of one grid line. */
    BEAM_X,
    /** A beam along Y, from the node (i, j) to the node (i, j + 1). */
    BEAM_Y,
    /** A raft under the whole plot: one for the plan, and it carries no position of its own. */
    RAFT,
    /** A hordi panel over the bay between the lines i and i + 1 and the lines j and j + 1. */
    HORDI;

    /**
     * The prefix of this kind's marks, so two kinds never print the same mark: C1, F1, BX1, BY1, R1, H1.
     *
     * A beam along X and a beam along Y are separate kinds because the plan stores an element as a node and a
     * kind, and the direction is what tells a beam's two ends apart. Two kinds keep that in the row the database
     * already has, with no column and no migration: a row written before they existed carries neither, and reads
     * exactly as it did.
     */
    val markPrefix: String
        get() = when (this) {
            COLUMN -> "C"
            FOOTING -> "F"
            BEAM_X -> "BX"
            BEAM_Y -> "BY"
            RAFT -> "R"
            HORDI -> "H"
        }

    /**
     * True when an element of this kind can sit at (i, j) on [grid].
     *
     * A column and a footing sit on a node; a beam on a segment between two nodes, so it needs the node it runs
     * from AND the one it runs to; a hordi panel needs the bay, so it needs both of the bay's far lines; and a
     * raft needs a plot to cover, which is a grid with at least one bay in it. An empty grid carries nothing.
     */
    fun fitsOnGrid(grid: GridSpec, i: Int, j: Int): Boolean = when (this) {
        COLUMN, FOOTING -> grid.contains(i, j)
        BEAM_X -> grid.contains(i, j) && grid.contains(i + 1, j)
        BEAM_Y -> grid.contains(i, j) && grid.contains(i, j + 1)
        HORDI -> grid.contains(i, j) && grid.contains(i + 1, j + 1)
        RAFT -> grid.contains(i, j)
    }
}

data class ColumnTypeDef(
    val id: String,
    val name: String,
    val widthMm: Double,
    val depthMm: Double,
    /** Factored axial load, kN, as the column design page expects it. */
    val puKn: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

/**
 * A beam type: exactly the inputs the beam page asks for, in that page's units.
 *
 * Nothing here is designed. The type is the address the plan keeps, so the beam page can be opened on it and a
 * quantity row can name it; the design comes from the engine when the page or the quantities ask for it.
 */
data class BeamTypeDef(
    val id: String,
    val name: String,
    val widthMm: Double,
    val depthMm: Double,
    /**
     * There is deliberately no span here. A beam's span is the length of the grid-line segment it is placed on,
     * which the plan knows exactly; a second copy typed on the type would be a second source for one length, and
     * the two would part company the moment either changed. The page reads the span from the segment it was
     * opened on. A beam type opened without a segment has no span, and the page asks for one.
     */
    /** Service dead and live load, kN/m, as the beam page takes them. */
    val deadLoadKnPerM: Double,
    val liveLoadKnPerM: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

/** A slab type: the inputs the slab page asks for. Spans in metres, thickness in mm, loads in kN/m2. */
data class SlabTypeDef(
    val id: String,
    val name: String,
    val shortSpanM: Double,
    val longSpanM: Double,
    val thicknessMm: Double,
    val deadLoadKnPerM2: Double,
    val liveLoadKnPerM2: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

/** A raft type: the inputs the raft page asks for. Plan dimensions and thickness in mm, bearing in kPa. */
data class RaftTypeDef(
    val id: String,
    val name: String,
    val lengthMm: Double,
    val widthMm: Double,
    val thicknessMm: Double,
    val soilBearingKpa: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
)

/**
 * A hordi (ribbed) slab type: the inputs the hordi page asks for. Rib and thickness in mm, span in mm, moment in
 * kN.m and shear in kN, which is how that page states them.
 */
data class HordiTypeDef(
    val id: String,
    val name: String,
    val spanMm: Double,
    val ribWidthMm: Double,
    val ribSpacingMm: Double,
    val totalThicknessMm: Double,
    val toppingThicknessMm: Double,
    val designMomentKnM: Double,
    val designShearKn: Double,
    val fcuMpa: Double,
    val fyMpa: Double,
    val code: DesignCode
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

/**
 * How many elements of one kind a plan holds, for the page's counter.
 *
 * The count is of the plan's own elements, so it can never disagree with the drawing or the quantities: all three
 * read the same list.
 */
data class ElementCount(val kind: PlanElementKind, val count: Int)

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

    /**
     * True when two rooms share floor area.
     *
     * Two rooms over the same bay each add their own area, and a storey's area is the sum of its rooms, so an
     * overlap is a wrong number reaching every reader downstream: the storey's area, and the bathrooms count of a
     * bay counted twice. Nothing on the page could show it either, because both rooms are drawn and both areas are
     * printed, and the total simply reads high.
     *
     * Sharing a boundary is not an overlap: two rooms side by side share an edge and a corner node, which is what a
     * plan is made of. A room that shares only a corner node with another is not an overlap either.
     *
     * False when either room has a corner that is not on the grid: a room that cannot be measured cannot be tested
     * for overlap, and saying "no overlap" about a shape with no position would be a guess.
     */
    fun roomsOverlap(a: Room, b: Room): Boolean {
        val pa = points(a) ?: return false
        val pb = points(b) ?: return false
        if (pa.size < 3 || pb.size < 3) return false
        // An edge of one crossing an edge of the other is an overlap wherever the crossing is.
        for (i in pa.indices) {
            val a1 = pa[i]; val a2 = pa[(i + 1) % pa.size]
            for (j in pb.indices) {
                val b1 = pb[j]; val b2 = pb[(j + 1) % pb.size]
                if (properlyCross(a1, a2, b1, b2)) return true
            }
        }
        // No crossing: one room can still sit wholly inside the other, which no edge test sees.
        if (pa.any { strictlyInside(it, pb) } || pb.any { strictlyInside(it, pa) }) return true
        // Edges that lie on top of each other never cross, and a room over another room shares all of them. Two rooms
        // side by side share an edge too, so the shared line alone decides nothing: a point a micron off it is inside
        // both rooms only when the two cover the same ground.
        for (i in pa.indices) {
            val a1 = pa[i]; val a2 = pa[(i + 1) % pa.size]
            for (j in pb.indices) {
                val b1 = pb[j]; val b2 = pb[(j + 1) % pb.size]
                val mid = sharedSegmentMidpoint(a1, a2, b1, b2) ?: continue
                val dx = a2.first - a1.first
                val dy = a2.second - a1.second
                val len = kotlin.math.hypot(dx, dy)
                if (len == 0.0) continue
                val nx = -dy / len * EPSILON_MM
                val ny = dx / len * EPSILON_MM
                for (sign in doubleArrayOf(1.0, -1.0)) {
                    val probe = mid.first + nx * sign to mid.second + ny * sign
                    if (inside(probe, pa) && inside(probe, pb)) return true
                }
            }
        }
        return false
    }

    /**
     * The midpoint of the part two segments share when they lie on one line, or null when they do not share a length.
     *
     * A single shared point - two rooms meeting at a corner node - is not a shared length and returns null.
     */
    private fun sharedSegmentMidpoint(
        a1: Pair<Double, Double>, a2: Pair<Double, Double>,
        b1: Pair<Double, Double>, b2: Pair<Double, Double>
    ): Pair<Double, Double>? {
        if (side(a1, a2, b1) != 0.0 || side(a1, a2, b2) != 0.0) return null
        val along = { p: Pair<Double, Double> ->
            if (kotlin.math.abs(a2.first - a1.first) >= kotlin.math.abs(a2.second - a1.second))
                p.first else p.second
        }
        val lo = maxOf(minOf(along(a1), along(a2)), minOf(along(b1), along(b2)))
        val hi = minOf(maxOf(along(a1), along(a2)), maxOf(along(b1), along(b2)))
        if (hi - lo <= EPSILON_MM) return null
        val mid = (lo + hi) / 2.0
        val vertical = kotlin.math.abs(a2.first - a1.first) < kotlin.math.abs(a2.second - a1.second)
        return if (vertical) a1.first to mid else mid to a1.second
    }

    /** True when the point is inside the polygon, boundary or not: the probe points are deliberately off every edge. */
    private fun inside(p: Pair<Double, Double>, poly: List<Pair<Double, Double>>): Boolean {
        var inside = false
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            if ((a.second > p.second) != (b.second > p.second)) {
                val x = a.first + (p.second - a.second) * (b.first - a.first) / (b.second - a.second)
                if (p.first < x) inside = !inside
            }
        }
        return inside
    }

    /** The room's corners in mm, or null when one of them is not on the grid. */
    private fun points(room: Room): List<Pair<Double, Double>>? {
        if (room.corners.any { !contains(it.i, it.j) }) return null
        return room.corners.map { xLines[it.i] to yLines[it.j] }
    }

    /** True when the two segments cross at a point that is interior to both, so touching ends do not count. */
    private fun properlyCross(
        a1: Pair<Double, Double>, a2: Pair<Double, Double>,
        b1: Pair<Double, Double>, b2: Pair<Double, Double>
    ): Boolean {
        val d1 = side(b1, b2, a1); val d2 = side(b1, b2, a2)
        val d3 = side(a1, a2, b1); val d4 = side(a1, a2, b2)
        return ((d1 > 0.0 && d2 < 0.0) || (d1 < 0.0 && d2 > 0.0)) &&
            ((d3 > 0.0 && d4 < 0.0) || (d3 < 0.0 && d4 > 0.0))
    }

    /** Which side of the line p-q the point r is on: positive, negative, or zero when the three are in line. */
    private fun side(p: Pair<Double, Double>, q: Pair<Double, Double>, r: Pair<Double, Double>): Double =
        (q.first - p.first) * (r.second - p.second) - (q.second - p.second) * (r.first - p.first)

    /** True when the point is inside the polygon and not on its boundary. */
    private fun strictlyInside(p: Pair<Double, Double>, poly: List<Pair<Double, Double>>): Boolean {
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            if (side(a, b, p) == 0.0 &&
                p.first >= minOf(a.first, b.first) && p.first <= maxOf(a.first, b.first) &&
                p.second >= minOf(a.second, b.second) && p.second <= maxOf(a.second, b.second)
            ) return false
        }
        var inside = false
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            if ((a.second > p.second) != (b.second > p.second)) {
                val x = a.first + (p.second - a.second) * (b.first - a.first) / (b.second - a.second)
                if (p.first < x) inside = !inside
            }
        }
        return inside
    }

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
        /** A probe distance in mm: small enough to sit inside a bay, large enough to be exact in a double. */
        private const val EPSILON_MM = 0.001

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
    /** The beam, slab, raft and hordi types the plan carries. Empty on a plan saved before they existed. */
    val beamTypes: List<BeamTypeDef> = emptyList(),
    val slabTypes: List<SlabTypeDef> = emptyList(),
    val raftTypes: List<RaftTypeDef> = emptyList(),
    val hordiTypes: List<HordiTypeDef> = emptyList(),
    val elements: List<PlacedElement> = emptyList(),
    /**
     * The saved design behind each placed element: element id to the id of the row the element's page wrote.
     *
     * The page designs and saves; the plan only remembers which design belongs to which block, so the block can show
     * that design instead of running an engine of its own. An element with no entry has not been designed yet, and its
     * block says so rather than showing a number nobody computed.
     */
    val elementDesigns: Map<Int, Long> = emptyMap(),
    val nextId: Int = 1,
    /**
     * The id the next storey takes. It is a high-water mark rather than a count: a removed storey's id is never
     * handed out again, so a storey that still carries that id on a saved drawing cannot come back as another one.
     */
    val nextStoreyId: Int = 1
) {
    fun columnType(id: String) = columnTypes.firstOrNull { it.id == id }
    fun footingType(id: String) = footingTypes.firstOrNull { it.id == id }
    fun beamType(id: String) = beamTypes.firstOrNull { it.id == id }
    fun slabType(id: String) = slabTypes.firstOrNull { it.id == id }
    fun raftType(id: String) = raftTypes.firstOrNull { it.id == id }
    fun hordiType(id: String) = hordiTypes.firstOrNull { it.id == id }

    /** Marks follow placement order per kind: C1, C2 ... F1, F2 ... BX1 ... R1 ... H1 ... */
    fun markOf(e: PlacedElement): String {
        val n = elements.filter { it.kind == e.kind }.indexOfFirst { it.id == e.id } + 1
        return e.kind.markPrefix + n
    }

    /**
     * Places an element of [kind] at (i, j); one element per kind per position.
     *
     * The position means what the kind says it means: a node for a column or a footing, the first node of the
     * segment for a beam, the near corner of the bay for a hordi panel, and any node for a raft, which covers the
     * plot and is one for the plan. Returns this unchanged when the position does not exist on the grid, when a
     * type of that kind was never entered, or when the position already carries that kind.
     */
    fun place(kind: PlanElementKind, typeId: String, i: Int, j: Int): PlanState {
        if (!kind.fitsOnGrid(grid, i, j)) return this
        if (elements.any { it.kind == kind && it.gridI == i && it.gridJ == j }) return this
        // One raft covers the plot. A second would double every raft quantity and mean nothing on the drawing.
        if (kind == PlanElementKind.RAFT && elements.any { it.kind == PlanElementKind.RAFT }) return this
        if (!hasType(kind, typeId)) return this
        return copy(elements = elements + PlacedElement(nextId, kind, typeId, i, j), nextId = nextId + 1)
    }

    /** True when this plan carries a type of [kind] under [typeId]. */
    fun hasType(kind: PlanElementKind, typeId: String): Boolean = when (kind) {
        PlanElementKind.COLUMN -> columnType(typeId) != null
        PlanElementKind.FOOTING -> footingType(typeId) != null
        PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> beamType(typeId) != null
        PlanElementKind.RAFT -> raftType(typeId) != null
        PlanElementKind.HORDI -> hordiType(typeId) != null
    }

    /** The element of [kind] at (i, j), or null: what a tap on a drawn element removes or opens. */
    fun elementAt(kind: PlanElementKind, i: Int, j: Int): PlacedElement? =
        elements.firstOrNull { it.kind == kind && it.gridI == i && it.gridJ == j }

    /** How many elements of each kind the plan holds, in the order the kinds are declared, kinds with none left out. */
    fun counts(): List<ElementCount> =
        PlanElementKind.values()
            .map { k -> ElementCount(k, elements.count { it.kind == k }) }
            .filter { it.count > 0 }

    /** How many elements of [kind] the plan holds. */
    fun countOf(kind: PlanElementKind): Int = elements.count { it.kind == kind }

    fun remove(id: Int): PlanState = copy(
        elements = elements.filterNot { it.id == id },
        // The block is gone, so the design that belonged to it goes with it: a link left behind would attach the next
        // element that took the id to a design of something else.
        elementDesigns = elementDesigns - id
    )

    /** Records that the element [elementId] was designed and saved as [designId]. */
    fun linkDesign(elementId: Int, designId: Long): PlanState =
        if (elements.none { it.id == elementId }) this
        else copy(elementDesigns = elementDesigns + (elementId to designId))

    /**
     * The plan with a new grid, and only the elements that still sit on it.
     *
     * A smaller grid cannot hold the elements that were on the lines it no longer has, so they go. What they are is
     * [GridChange.removedMarks], and the page says which ones: an element that disappears because the engineer retyped
     * the bays must not vanish without a word, which is a different thing from the engineer deleting it.
     */
    fun withGrid(grid: GridSpec): GridChange {
        // A beam needs the node it runs TO as well, and a hordi panel needs the bay's far corner: a smaller grid can
        // strand an element whose own node still exists, and it goes with the rest rather than hanging off a line
        // that is no longer there.
        val removed = elements.filter { !it.kind.fitsOnGrid(grid, it.gridI, it.gridJ) }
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
        // Two rooms over the same floor area would each add their area to the storey's total, so the total would read
        // high with nothing on the page to show it. Sharing an edge or a corner node is not an overlap.
        val candidate = Room(0, type, corners)
        if (active.rooms.any { grid.roomsOverlap(it, candidate) }) return this
        return copy(storeys = storeys.map { if (it.id == active.id) it.addRoom(type, corners) else it })
    }

    fun removeRoom(id: Int): PlanState {
        val active = storey(activeStoreyId) ?: return this
        return copy(storeys = storeys.map { if (it.id == active.id) it.removeRoom(id) else it })
    }

    /** The room's area in m2, computed from the grid rather than stored. */
    fun roomAreaM2(room: Room): Double = grid.roomAreaM2(room)

    /** True when two rooms share floor area. See [GridSpec.roomsOverlap]. */
    fun roomsOverlap(a: Room, b: Room): Boolean = grid.roomsOverlap(a, b)

    /**
     * The room on the active storey that would share floor area with a room drawn through [corners], or null.
     *
     * [addRoom] refuses such a room, and a refusal the engineer cannot see is worse than no refusal at all: he taps
     * four corners and nothing happens. This is what the page names the room it refused with, so the refusal reads
     * as a decision rather than as a page that did not hear him.
     */
    fun conflictingRoom(corners: List<RoomNode>): Room? {
        val active = storey(activeStoreyId) ?: return null
        if (corners.size < 3) return null
        val candidate = Room(0, RoomType.OTHER, corners)
        return active.rooms.firstOrNull { grid.roomsOverlap(it, candidate) }
    }

    /** The length of bay [i], mm: the X span between line i and line i + 1. Zero when the bay does not exist. */
    fun bayLengthMm(i: Int): Double = grid.xSpansMm.getOrNull(i) ?: 0.0

    /** The width of bay [j], mm: the Y span between line j and line j + 1. Zero when the bay does not exist. */
    fun bayWidthMm(j: Int): Double = grid.ySpansMm.getOrNull(j) ?: 0.0

    /** The area of the bay (i, j) in m2, from the spans on its two sides. Zero when the bay does not exist. */
    fun bayAreaM2(i: Int, j: Int): Double = bayLengthMm(i) * bayWidthMm(j) / 1_000_000.0

    /**
     * The length of the segment a beam of [kind] sits on, mm.
     *
     * A beam's span is the grid, not a number typed on its type: the segment it was placed on is the length it
     * physically spans, and it is what the page is filled with and what its quantity is measured from.
     */
    fun beamLengthMm(e: PlacedElement): Double = when (e.kind) {
        PlanElementKind.BEAM_X -> bayLengthMm(e.gridI)
        PlanElementKind.BEAM_Y -> bayWidthMm(e.gridJ)
        else -> 0.0
    }

    /** The plot's area in m2, from the outer grid lines. Zero when there is no grid. */
    val plotAreaM2: Double
        get() {
            val x = grid.xLines.lastOrNull() ?: return 0.0
            val y = grid.yLines.lastOrNull() ?: return 0.0
            return x * y / 1_000_000.0
        }

    /** The plot's perimeter in m, from the outer grid lines. Zero when there is no grid. */
    val plotPerimeterM: Double
        get() {
            val x = grid.xLines.lastOrNull() ?: return 0.0
            val y = grid.yLines.lastOrNull() ?: return 0.0
            return 2.0 * (x + y) / 1000.0
        }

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
