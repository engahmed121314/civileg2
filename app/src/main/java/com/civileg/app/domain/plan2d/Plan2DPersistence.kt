package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.MaterialPrices

/**
 * Maps a [PlanState] to the rows the database stores and back, and nothing else.
 *
 * Pure on purpose: no Room, no Gson, no Android type appears here, so the round trip can be compiled and
 * run on its own. The repository owns the JSON encoding of the grid and the type definitions and hands this
 * object typed values; this object never sees a string.
 *
 * Nothing derived is stored. A mark is not a value on [PlacedElement]; it is the element's position among the
 * elements of its kind, which [PlanState.markOf] computes, so this mapping stores only the identity and the
 * node. The one value carried through untouched is [Snapshot.nextId]: it cannot be recomputed from the
 * elements that survive, and without it a reopened plan would hand a new element an id a deleted element
 * already used.
 */
object Plan2DPersistence {

    /** The whole plan as one header plus its element rows, before any of it is written. */
    data class Snapshot(
        val gridXSpansMm: List<Double>,
        val gridYSpansMm: List<Double>,
        val columnTypes: List<ColumnTypeDef>,
        val footingTypes: List<FootingTypeDef>,
        /** The beam, slab, raft and hordi types. Empty on a plan saved before the plan carried them. */
        /** Element id to the saved design that belongs to it. Absent on a payload written before it existed. */
        val elementDesigns: Map<Int, Long> = emptyMap(),
        val beamTypes: List<BeamTypeDef> = emptyList(),
        val slabTypes: List<SlabTypeDef> = emptyList(),
        val raftTypes: List<RaftTypeDef> = emptyList(),
        val hordiTypes: List<HordiTypeDef> = emptyList(),
        val nextId: Int,
        val elements: List<ElementRow>,
        /** The building's storeys; empty on a plan saved before storeys existed. */
        val storeys: List<Storey> = emptyList(),
        val activeStoreyId: Int? = null,
        /** The next storey id. Zero on a plan saved before storeys carried one, and then rebuilt from the storeys. */
        val nextStoreyId: Int = 0,
        /** The unit prices he typed. A plan saved before the page priced anything reads as unpriced. */
        val prices: MaterialPrices = MaterialPrices()
    )

    /** One placed element as it is stored: no design values, only the identity and where it sits. */
    data class ElementRow(
        val elementId: Int,
        val kind: PlanElementKind,
        val typeId: String,
        val gridI: Int,
        val gridJ: Int
    )

    fun snapshotOf(state: PlanState): Snapshot = Snapshot(
        gridXSpansMm = state.grid.xSpansMm,
        gridYSpansMm = state.grid.ySpansMm,
        columnTypes = state.columnTypes,
        footingTypes = state.footingTypes,
        elementDesigns = state.elementDesigns,
        beamTypes = state.beamTypes,
        slabTypes = state.slabTypes,
        raftTypes = state.raftTypes,
        hordiTypes = state.hordiTypes,
        nextId = state.nextId,
        elements = state.elements.map {
            ElementRow(it.id, it.kind, it.typeId, it.gridI, it.gridJ)
        },
        storeys = state.storeys,
        activeStoreyId = state.activeStoreyId,
        nextStoreyId = state.nextStoreyId,
        prices = state.prices
    )

    /**
     * Rebuilds the plan. Throws [IllegalArgumentException] when the stored spans are not a usable grid,
     * which the caller must treat as an unreadable row rather than an empty plan: an empty plan that is then
     * saved over the top would destroy what the row still holds.
     */
    fun stateOf(snapshot: Snapshot): PlanState {
        val grid = GridSpec(snapshot.gridXSpansMm, snapshot.gridYSpansMm)
        val elements = snapshot.elements.map {
            PlacedElement(it.elementId, it.kind, it.typeId, it.gridI, it.gridJ)
        }
        // A stored next id that sits behind the elements it wrote must not hand out an id already in use:
        // a mark is found by element id, so two elements sharing an id would corrupt the marks.
        val highestId = elements.maxOfOrNull { it.id } ?: 0
        return PlanState(
            grid = grid,
            columnTypes = snapshot.columnTypes,
            footingTypes = snapshot.footingTypes,
            elementDesigns = snapshot.elementDesigns,
            beamTypes = snapshot.beamTypes,
            slabTypes = snapshot.slabTypes,
            raftTypes = snapshot.raftTypes,
            hordiTypes = snapshot.hordiTypes,
            storeys = snapshot.storeys,
            // An active id that names no storey would draw a plan of nothing; the first storey takes over.
            activeStoreyId = snapshot.activeStoreyId?.takeIf { id -> snapshot.storeys.any { it.id == id } }
                ?: snapshot.storeys.firstOrNull()?.id,
            elements = elements,
            nextId = maxOf(snapshot.nextId, highestId + 1),
            // A stored high-water mark that sits behind the storeys it wrote must not hand out an id already in use.
            nextStoreyId = maxOf(snapshot.nextStoreyId, (snapshot.storeys.maxOfOrNull { it.id } ?: 0) + 1),
            prices = snapshot.prices
        )
    }

    /**
     * The mark number to write with each element, in the same order as [Snapshot.elements].
     *
     * The tables keep a NOT NULL markNumber column and a unique index on (projectId, kind, markNumber), and
     * that migration is fixed, so a number has to be written even though the model derives marks from order.
     * This writes exactly the mark the app shows today: the element's 1-based position among its own kind,
     * which is what [PlanState.markOf] prints.
     */
    fun markNumbersOf(snapshot: Snapshot): List<Int> {
        val placedSoFar = HashMap<PlanElementKind, Int>()
        return snapshot.elements.map { row ->
            val n = (placedSoFar[row.kind] ?: 0) + 1
            placedSoFar[row.kind] = n
            n
        }
    }
}
