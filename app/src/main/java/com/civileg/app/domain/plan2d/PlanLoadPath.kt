package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode

/**
 * The gravity take-down of one plan: slab panel to the beams on its edges, each beam to the two columns at
 * its ends, and each column down to the footing under it.
 *
 * Nothing here designs anything. Every number it produces is an input an existing page already takes: the
 * column page's dead and live loads, the footing page's factored and service loads. The design itself stays
 * in the engines those pages call.
 *
 * Geometry comes from the plan and nothing else. A slab panel is a bay whose four corners all carry a
 * column; a beam is a run between two adjacent columns on one axis. That is the same derived-per-bay model
 * Plan2DSection already builds for the section drawing, so no element appears here that the plan does not
 * show, and no size is invented: sections and heights are the engineer's.
 *
 * The method is stated and simple, and the result carries the sentence that says so:
 * - a panel shares its load by 45-degree lines from its corners (two-way), or wholly to its two long edges
 *   when the long span exceeds twice the short one (one-way);
 * - a beam carries its share of the panels beside it, its own weight below the slab, and the extra dead and
 *   live load the engineer put on it (walls and the like);
 * - each beam gives half its load to each end column, and a column adds its own weight on every storey.
 * Continuity moments, pattern loading, openings and walls carried directly by slabs are not included.
 */
object PlanLoadPath {

    /** A reason the take-down could not run, or a bay it had to leave out. */
    enum class Note { NO_GRID, NO_STOREY, NO_COLUMN, NO_COLUMN_TYPE, BAY_WITHOUT_COLUMN, FOOTING_WITHOUT_COLUMN }

    /**
     * The floor loads and sections the take-down runs on. Every one is entered by the engineer: the two slab
     * loads and the two beam loads are the project's stored values, the sections are the plan's own types.
     */
    data class Inputs(
        val slabThicknessMm: Double,
        /** Dead load on the slab beyond its own weight: screed, finishes, partitions. kN/m2 */
        val slabSuperimposedDeadKnm2: Double,
        val slabLiveKnm2: Double,
        val beamWidthMm: Double,
        val beamDepthMm: Double,
        /** Dead load on a beam beyond the slab it carries: walls and the like. kN/m */
        val beamExtraDeadKnm: Double,
        val beamExtraLiveKnm: Double,
        val concreteUnitWeightKnm3: Double = 25.0,
        val code: DesignCode = DesignCode.ECP
    ) {
        init {
            require(slabThicknessMm > 0.0) { "slab thickness must be positive" }
            require(slabSuperimposedDeadKnm2 >= 0.0) { "slab dead load cannot be negative" }
            require(slabLiveKnm2 >= 0.0) { "slab live load cannot be negative" }
            require(beamWidthMm > 0.0) { "beam width must be positive" }
            require(beamDepthMm > 0.0) { "beam depth must be positive" }
            require(beamExtraDeadKnm >= 0.0) { "beam dead load cannot be negative" }
            require(beamExtraLiveKnm >= 0.0) { "beam live load cannot be negative" }
            require(concreteUnitWeightKnm3 > 0.0) { "concrete unit weight must be positive" }
        }

        /** The slab's own weight, kN/m2, from the thickness the engineer is using. */
        val slabSelfWeightKnm2: Double get() = slabThicknessMm / 1000.0 * concreteUnitWeightKnm3

        /** Everything dead on the slab: its own weight plus the superimposed load. */
        val slabDeadKnm2: Double get() = slabSelfWeightKnm2 + slabSuperimposedDeadKnm2

        /** The beam's own weight per metre, taken over the depth below the slab. */
        val beamSelfWeightKnm: Double
            get() = beamWidthMm / 1000.0 * ((beamDepthMm - slabThicknessMm).coerceAtLeast(0.0) / 1000.0) * concreteUnitWeightKnm3

        /** Everything dead on a beam per metre beyond the slab it carries. */
        val beamDeadKnm: Double get() = beamSelfWeightKnm + beamExtraDeadKnm

        /** Everything live on a beam per metre beyond the slab it carries. */
        val beamLiveKnm: Double get() = beamExtraLiveKnm
    }

    /** One beam the take-down derived: a run between two adjacent columns on one storey. */
    data class BeamRow(
        val mark: String,
        val storeyId: Int,
        val fromI: Int,
        val fromJ: Int,
        val toI: Int,
        val toJ: Int,
        val lengthMm: Double,
        val slabDeadKn: Double,
        val slabLiveKn: Double,
        val deadKn: Double,
        val liveKn: Double
    )

    /** What one beam delivered to one column. */
    data class Delivery(
        val beamMark: String,
        val storeyId: Int,
        val lengthMm: Double,
        val deadKn: Double,
        val liveKn: Double
    )

    /** One storey of a column's load. */
    data class StoreyLoad(val storeyId: Int, val heightMm: Double, val deadKn: Double, val liveKn: Double)

    /** A column's load over the whole building, with what delivered it. */
    data class ColumnLoad(
        val mark: String,
        val gridI: Int,
        val gridJ: Int,
        val tributaryAreaM2: Double,
        val deadKn: Double,
        val liveKn: Double,
        /** The code's own pair applied to this column's dead and live parts. */
        val factoredKn: Double,
        /** The factored load typed on the column's type, which the plan's own design still uses. Null with no type. */
        val typedPuKn: Double?,
        val storeys: List<StoreyLoad>,
        val deliveries: List<Delivery>
    ) {
        val serviceKn: Double get() = deadKn + liveKn
    }

    /** The load a footing receives from the column standing on its node. */
    data class FootingLoad(
        val mark: String,
        val columnMark: String,
        val gridI: Int,
        val gridJ: Int,
        val serviceKn: Double,
        val factoredKn: Double,
        /** The factored and service loads typed on the footing's type, which the plan's own design still uses. */
        val typedPuKn: Double?,
        val typedServiceKn: Double?
    )

    data class Result(
        val columns: List<ColumnLoad>,
        val footings: List<FootingLoad>,
        val beams: List<BeamRow>,
        val notes: List<Note>
    ) {
        val isEmpty: Boolean get() = columns.isEmpty() && beams.isEmpty() && footings.isEmpty()
    }

    fun compute(state: PlanState, inputs: Inputs): Result {
        val xs = state.grid.xLines
        val ys = state.grid.yLines
        if (xs.isEmpty() || ys.isEmpty()) {
            return Result(columns = emptyList(), footings = emptyList(), beams = emptyList(), notes = listOf(Note.NO_GRID))
        }

        val placed = state.elements.filter { it.kind == PlanElementKind.COLUMN }
        if (placed.isEmpty()) {
            return Result(columns = emptyList(), footings = emptyList(), beams = emptyList(), notes = listOf(Note.NO_COLUMN))
        }
        if (state.storeys.isEmpty()) {
            return Result(columns = emptyList(), footings = emptyList(), beams = emptyList(), notes = listOf(Note.NO_STOREY))
        }

        val notes = ArrayList<Note>()
        val onNode: Set<Pair<Int, Int>> = placed.map { it.gridI to it.gridJ }.toSet()

        // Beam keys: one run per storey, per pair of adjacent columns. horizontal = runs along X.
        val slabDead = HashMap<BeamKey, Double>()
        val slabLive = HashMap<BeamKey, Double>()
        fun addShare(key: BeamKey, dead: Double, live: Double) {
            slabDead[key] = (slabDead[key] ?: 0.0) + dead
            slabLive[key] = (slabLive[key] ?: 0.0) + live
        }

        for (st in state.storeys) {
            for (i in 0 until xs.size - 1) {
                for (j in 0 until ys.size - 1) {
                    val corners = listOf(i to j, i + 1 to j, i to j + 1, i + 1 to j + 1)
                    if (corners.any { it !in onNode }) {
                        if (Note.BAY_WITHOUT_COLUMN !in notes) notes += Note.BAY_WITHOUT_COLUMN
                        continue
                    }
                    val lx = xs[i + 1] - xs[i]
                    val ly = ys[j + 1] - ys[j]
                    if (lx <= 0.0 || ly <= 0.0) continue
                    val areaM2 = lx * ly / 1_000_000.0
                    val oneWay = ly > 2.0 * lx
                    // Two-way: 45-degree lines. Each long edge takes a trapezoid, each short edge a triangle.
                    val shareLongEdge = if (oneWay) areaM2 / 2.0 else (2.0 * ly - lx) * lx / 4.0 / 1_000_000.0
                    val shareShortEdge = if (oneWay) 0.0 else lx * lx / 4.0 / 1_000_000.0
                    val dArea = inputs.slabDeadKnm2
                    val lArea = inputs.slabLiveKnm2
                    // Long edges are the beams running along Y, at x = i and x = i + 1.
                    addShare(BeamKey(st.id, i, j, false), dArea * shareLongEdge, lArea * shareLongEdge)
                    addShare(BeamKey(st.id, i + 1, j, false), dArea * shareLongEdge, lArea * shareLongEdge)
                    // Short edges are the beams running along X, at y = j and y = j + 1.
                    addShare(BeamKey(st.id, i, j, true), dArea * shareShortEdge, lArea * shareShortEdge)
                    addShare(BeamKey(st.id, i, j + 1, true), dArea * shareShortEdge, lArea * shareShortEdge)
                }
            }
        }

        // Every adjacent pair of columns is a beam, whether or not a panel leans on it: a run between two
        // columns carries its own weight and whatever the engineer put on it.
        val beams = ArrayList<BeamRow>()
        for (st in state.storeys) {
            for (j in ys.indices) {
                for (i in 0 until xs.size - 1) {
                    if ((i to j) !in onNode || ((i + 1) to j) !in onNode) continue
                    beams += beamRow(inputs, st, i, j, i + 1, j, xs[i + 1] - xs[i], slabDead, slabLive, beams.size + 1)
                }
            }
            for (i in xs.indices) {
                for (j in 0 until ys.size - 1) {
                    if ((i to j) !in onNode || (i to (j + 1)) !in onNode) continue
                    beams += beamRow(inputs, st, i, j, i, j + 1, ys[j + 1] - ys[j], slabDead, slabLive, beams.size + 1)
                }
            }
        }

        // Each beam gives half its load to each end column.
        val deliveries = HashMap<Pair<Int, Int>, MutableList<Delivery>>()
        for (b in beams) {
            for ((i, j) in listOf(b.fromI to b.fromJ, b.toI to b.toJ)) {
                val list = deliveries.getOrPut(i to j) { ArrayList() }
                list.add(Delivery(b.mark, b.storeyId, b.lengthMm, b.deadKn / 2.0, b.liveKn / 2.0))
            }
        }

        val deadFactor = inputs.code.getDeadLoadFactor()
        val liveFactor = inputs.code.getLiveLoadFactor()
        val columns = ArrayList<ColumnLoad>()
        for (e in placed) {
            val type = state.columnType(e.typeId)
            if (type == null) {
                if (Note.NO_COLUMN_TYPE !in notes) notes += Note.NO_COLUMN_TYPE
                continue
            }
            val storeys = ArrayList<StoreyLoad>()
            for (st in state.storeys) {
                val selfKn = type.widthMm / 1000.0 * type.depthMm / 1000.0 * st.heightMm / 1000.0 * inputs.concreteUnitWeightKnm3
                storeys += StoreyLoad(st.id, st.heightMm, selfKn, 0.0)
            }
            // What the beams delivered to this node, per storey.
            val perStoreyDead = HashMap<Int, Double>()
            val perStoreyLive = HashMap<Int, Double>()
            for (d in deliveries[e.gridI to e.gridJ].orEmpty()) {
                perStoreyDead[d.storeyId] = (perStoreyDead[d.storeyId] ?: 0.0) + d.deadKn
                perStoreyLive[d.storeyId] = (perStoreyLive[d.storeyId] ?: 0.0) + d.liveKn
            }
            val withBeams = storeys.map { s ->
                StoreyLoad(
                    s.storeyId,
                    s.heightMm,
                    s.deadKn + (perStoreyDead[s.storeyId] ?: 0.0),
                    (perStoreyLive[s.storeyId] ?: 0.0)
                )
            }
            val dead = withBeams.sumOf { it.deadKn }
            val live = withBeams.sumOf { it.liveKn }
            columns += ColumnLoad(
                mark = state.markOf(e),
                gridI = e.gridI,
                gridJ = e.gridJ,
                tributaryAreaM2 = tributaryArea(state, e.gridI, e.gridJ),
                deadKn = dead,
                liveKn = live,
                factoredKn = deadFactor * dead + liveFactor * live,
                typedPuKn = type.puKn,
                storeys = withBeams,
                deliveries = deliveries[e.gridI to e.gridJ].orEmpty()
            )
        }

        // Each footing takes the column standing on its node.
        val byNode = columns.associateBy { it.gridI to it.gridJ }
        val footings = ArrayList<FootingLoad>()
        for (f in state.elements.filter { it.kind == PlanElementKind.FOOTING }) {
            val c = byNode[f.gridI to f.gridJ]
            if (c == null) {
                if (Note.FOOTING_WITHOUT_COLUMN !in notes) notes += Note.FOOTING_WITHOUT_COLUMN
                continue
            }
            val ft = state.footingType(f.typeId)
            footings += FootingLoad(
                mark = state.markOf(f),
                columnMark = c.mark,
                gridI = f.gridI,
                gridJ = f.gridJ,
                serviceKn = c.serviceKn,
                factoredKn = c.factoredKn,
                typedPuKn = ft?.pKn,
                typedServiceKn = ft?.serviceKn
            )
        }

        return Result(columns, footings, beams, notes)
    }

    /**
     * The load a type is designed on: the heaviest element of that type on the plan.
     *
     * A type is one section for every element that uses it, so one design has to cover the worst of them. The
     * page prints which element that was, so the number the design ran on has a name and a position on the plan.
     */
    data class TypeLoad(
        val typeId: String,
        /** The element that governs: the heaviest one of this type. */
        val mark: String,
        val factoredKn: Double,
        val serviceKn: Double
    )

    /** The governing column load per column type, from the take-down. */
    fun governingColumnLoads(state: PlanState, result: Result): Map<String, TypeLoad> {
        val byNode = result.columns.associateBy { it.gridI to it.gridJ }
        val out = LinkedHashMap<String, TypeLoad>()
        for (e in state.elements.filter { it.kind == PlanElementKind.COLUMN }) {
            val c = byNode[e.gridI to e.gridJ] ?: continue
            val current = out[e.typeId]
            if (current == null || c.factoredKn > current.factoredKn) {
                out[e.typeId] = TypeLoad(e.typeId, c.mark, c.factoredKn, c.serviceKn)
            }
        }
        return out
    }

    /** The governing footing load per footing type, from the take-down. */
    fun governingFootingLoads(state: PlanState, result: Result): Map<String, TypeLoad> {
        val byNode = result.footings.associateBy { it.gridI to it.gridJ }
        val out = LinkedHashMap<String, TypeLoad>()
        for (e in state.elements.filter { it.kind == PlanElementKind.FOOTING }) {
            val f = byNode[e.gridI to e.gridJ] ?: continue
            val current = out[e.typeId]
            if (current == null || f.factoredKn > current.factoredKn) {
                out[e.typeId] = TypeLoad(e.typeId, f.mark, f.factoredKn, f.serviceKn)
            }
        }
        return out
    }

    private data class BeamKey(val storeyId: Int, val i: Int, val j: Int, val horizontal: Boolean)

    private fun beamRow(
        inputs: Inputs,
        st: Storey,
        fromI: Int,
        fromJ: Int,
        toI: Int,
        toJ: Int,
        lengthMm: Double,
        slabDead: Map<BeamKey, Double>,
        slabLive: Map<BeamKey, Double>,
        markNumber: Int
    ): BeamRow {
        // The panel shares were accumulated under the beam's starting node and its direction.
        val key = BeamKey(st.id, minOf(fromI, toI), minOf(fromJ, toJ), fromJ == toJ)
        val dSlab = slabDead[key] ?: 0.0
        val lSlab = slabLive[key] ?: 0.0
        val lengthM = lengthMm / 1000.0
        return BeamRow(
            mark = "B$markNumber",
            storeyId = st.id,
            fromI = fromI,
            fromJ = fromJ,
            toI = toI,
            toJ = toJ,
            lengthMm = lengthMm,
            slabDeadKn = dSlab,
            slabLiveKn = lSlab,
            deadKn = dSlab + inputs.beamDeadKnm * lengthM,
            liveKn = lSlab + inputs.beamLiveKnm * lengthM
        )
    }

    /** The area a column stands on: half the span to each neighbour, on both axes. */
    fun tributaryArea(state: PlanState, i: Int, j: Int): Double {
        val xs = state.grid.xSpansMm
        val ys = state.grid.ySpansMm
        var xMm = 0.0
        if (i - 1 >= 0 && i - 1 < xs.size) xMm += xs[i - 1] / 2.0
        if (i >= 0 && i < xs.size) xMm += xs[i] / 2.0
        var yMm = 0.0
        if (j - 1 >= 0 && j - 1 < ys.size) yMm += ys[j - 1] / 2.0
        if (j >= 0 && j < ys.size) yMm += ys[j] / 2.0
        return xMm * yMm / 1_000_000.0
    }
}
