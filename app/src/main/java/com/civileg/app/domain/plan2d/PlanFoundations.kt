package com.civileg.app.domain.plan2d

/**
 * Which footing stands under which column, read from the plan and from nothing else.
 *
 * The pairing rule is the node. A column and a footing are both anchored to a grid node - [PlanElementKind.fitsOnGrid]
 * answers NODE for both - and [PlanState.place] refuses a second element of the same kind on a node, so a node carries at
 * most one column and at most one footing. A column's footing is therefore the footing placed on the column's own node:
 * an identity, not a distance. Nothing here searches for the nearest footing, measures an offset, or overlaps two
 * rectangles, because a rule like that has cases it cannot decide and would answer them with a design that belongs to a
 * different column.
 *
 * What the rule does say, and the tab prints:
 *
 * - a column whose node carries a footing has that footing;
 * - a column whose node carries none has none, and says so - visibly empty rather than filled with a neighbour's design;
 * - a footing on a node with no column belongs to no column and is not shown here at all.
 *
 * This is the same identity [PlanDrawing] uses for its `columnsWithoutFooting`, so the drawing and the tab cannot disagree
 * about which column stands on what.
 */

/** One column and the footing under it, or the fact that its node carries none. */
data class ColumnFooting(
    val columnMark: String,
    val columnElementId: Int,
    val columnTypeId: String,
    /** The footing placed on the column's node, or null when that node carries none. */
    val footingElementId: Int?,
    val footingMark: String?,
    val footingTypeId: String?,
    /**
     * The footing type's two numbers as its page takes them: the factored and the service column load. Empty when the
     * column has no footing, or when the plan does not carry the type the footing was placed with.
     */
    val loads: List<LoadValue>
) {
    val hasFooting: Boolean get() = footingElementId != null
}

/**
 * Every column on the plan with the footing under it, in placement order.
 *
 * A column is the row because the question the tab answers is the engineer's: this column, what does it stand on.
 */
fun PlanState.foundations(): List<ColumnFooting> = elements
    .filter { it.kind == PlanElementKind.COLUMN }
    .map { column ->
        // The footing on this column's own node. Both kinds are node-anchored and one per node, so this is an identity.
        val footing = elements.firstOrNull {
            it.kind == PlanElementKind.FOOTING && it.gridI == column.gridI && it.gridJ == column.gridJ
        }
        val type = footing?.let { footingType(it.typeId) }
        ColumnFooting(
            columnMark = markOf(column),
            columnElementId = column.id,
            columnTypeId = column.typeId,
            footingElementId = footing?.id,
            footingMark = footing?.let { markOf(it) },
            footingTypeId = footing?.typeId,
            loads = type?.let {
                listOf(
                    LoadValue(LoadField.FOOTING_P, it.pKn),
                    LoadValue(LoadField.FOOTING_SERVICE, it.serviceKn)
                )
            }.orEmpty()
        )
    }
