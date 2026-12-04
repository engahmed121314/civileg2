package com.civileg.app.domain.plan2d

/**
 * Maps a [PlanState] to the rows the database stores and back, and nothing else.
 *
 * Pure on purpose: no Room, no Gson, no Android type appears here, so the round trip can be compiled and
 * run on its own. The repository owns the JSON encoding of the grid and the type definitions and hands this
 * object typed values; this object never sees a string.
 *
 * Three values are carried through untouched because they cannot be recomputed from the elements that
 * survive: [Snapshot.nextId] and the two mark high-waters. Without them a reopened plan would hand a new
 * element an id a deleted element already used, or a new column the mark a deleted column already carried.
 */
object Plan2DPersistence {

    /** The whole plan as one header plus its element rows, before any of it is written. */
    data class Snapshot(
        val gridXSpansMm: List<Double>,
        val gridYSpansMm: List<Double>,
        val columnTypes: List<ColumnTypeDef>,
        val footingTypes: List<FootingTypeDef>,
        val nextId: Int,
        val columnMarkHighWater: Int,
        val footingMarkHighWater: Int,
        val elements: List<ElementRow>
    )

    /** One placed element as it is stored: no design values, only the identity and where it sits. */
    data class ElementRow(
        val elementId: Int,
        val kind: PlanElementKind,
        val typeId: String,
        val gridI: Int,
        val gridJ: Int,
        val number: Int
    )

    fun snapshotOf(state: PlanState): Snapshot = Snapshot(
        gridXSpansMm = state.grid.xSpansMm,
        gridYSpansMm = state.grid.ySpansMm,
        columnTypes = state.columnTypes,
        footingTypes = state.footingTypes,
        nextId = state.nextId,
        columnMarkHighWater = highWaterOf(state, PlanElementKind.COLUMN),
        footingMarkHighWater = highWaterOf(state, PlanElementKind.FOOTING),
        elements = state.elements.map {
            ElementRow(it.id, it.kind, it.typeId, it.gridI, it.gridJ, it.number)
        }
    )

    /**
     * Rebuilds the plan. Throws [IllegalArgumentException] when the stored spans are not a usable grid,
     * which the caller must treat as an unreadable row rather than an empty plan: an empty plan that is then
     * saved over the top would destroy what the row still holds.
     */
    fun stateOf(snapshot: Snapshot): PlanState {
        val grid = GridSpec(snapshot.gridXSpansMm, snapshot.gridYSpansMm)
        val elements = snapshot.elements.map {
            PlacedElement(it.elementId, it.kind, it.typeId, it.gridI, it.gridJ, it.number)
        }
        // A row written before the counters existed, or written by hand, must not hand out an id or a mark
        // that is already in use.
        val highestId = elements.maxOfOrNull { it.id } ?: 0
        val highWater = HashMap<PlanElementKind, Int>()
        for (kind in enumValues<PlanElementKind>()) {
            val stored = when (kind) {
                PlanElementKind.COLUMN -> snapshot.columnMarkHighWater
                PlanElementKind.FOOTING -> snapshot.footingMarkHighWater
            }
            val inUse = elements.filter { it.kind == kind }.maxOfOrNull { it.number } ?: 0
            val high = maxOf(stored, inUse)
            if (high > 0) highWater[kind] = high
        }
        return PlanState(
            grid = grid,
            columnTypes = snapshot.columnTypes,
            footingTypes = snapshot.footingTypes,
            elements = elements,
            nextId = maxOf(snapshot.nextId, highestId + 1),
            markHighWater = highWater
        )
    }

    private fun highWaterOf(state: PlanState, kind: PlanElementKind): Int = maxOf(
        state.markHighWater[kind] ?: 0,
        state.elements.filter { it.kind == kind }.maxOfOrNull { it.number } ?: 0
    )
}
