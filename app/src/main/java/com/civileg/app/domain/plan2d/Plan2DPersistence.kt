package com.civileg.app.domain.plan2d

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
        val nextId: Int,
        val elements: List<ElementRow>,
        val layers: List<PlanLayer> = PlanLayers.defaults()
    )

    /** One placed element as it is stored: no design values, only the identity and where it sits. */
    data class ElementRow(
        val elementId: Int,
        val kind: PlanElementKind,
        val typeId: String,
        val gridI: Int,
        val gridJ: Int,
        val toI: Int = gridI,
        val toJ: Int = gridJ,
        val designId: Long? = null
    )

    fun snapshotOf(state: PlanState): Snapshot = Snapshot(
        gridXSpansMm = state.grid.xSpansMm,
        gridYSpansMm = state.grid.ySpansMm,
        columnTypes = state.columnTypes,
        footingTypes = state.footingTypes,
        nextId = state.nextId,
        elements = state.elements.map {
            ElementRow(it.id, it.kind, it.typeId, it.gridI, it.gridJ, it.toI, it.toJ, it.designId)
        },
        layers = PlanLayers.byKind(state.layers).values.toList()
    )

    /**
     * Rebuilds the plan. Throws [IllegalArgumentException] when the stored spans are not a usable grid,
     * which the caller must treat as an unreadable row rather than an empty plan: an empty plan that is then
     * saved over the top would destroy what the row still holds.
     */
    fun stateOf(snapshot: Snapshot): PlanState {
        val grid = GridSpec(snapshot.gridXSpansMm, snapshot.gridYSpansMm)
        val elements = snapshot.elements.map {
            PlacedElement(it.elementId, it.kind, it.typeId, it.gridI, it.gridJ, it.toI, it.toJ, it.designId)
        }
        // A stored next id that sits behind the elements it wrote must not hand out an id already in use:
        // a mark is found by element id, so two elements sharing an id would corrupt the marks.
        val highestId = elements.maxOfOrNull { it.id } ?: 0
        return PlanState(
            grid = grid,
            columnTypes = snapshot.columnTypes,
            footingTypes = snapshot.footingTypes,
            elements = elements,
            nextId = maxOf(snapshot.nextId, highestId + 1),
            layers = PlanLayers.byKind(snapshot.layers).values.toList()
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
