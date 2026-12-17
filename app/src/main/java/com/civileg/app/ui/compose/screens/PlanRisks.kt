package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanElementReport
import com.civileg.app.domain.plan2d.PlanQuantities
import com.civileg.app.domain.plan2d.PlanState

/**
 * The flags for one element, from the numbers its design produced and the strength of the type it belongs to.
 *
 * One function for the table, the detail and the drawing, so the three cannot mark different elements: a flag
 * the table shows is the flag the drawing marks. It computes nothing of its own - the comparisons live in
 * PlanElementReport, with their thresholds.
 */
internal fun elementRisks(state: PlanState, row: PlanQuantities.ElementRow): List<PlanElementReport.Risk> {
    val element = state.elements.firstOrNull { state.markOf(it) == row.mark }
    val fcu = when (element?.kind) {
        PlanElementKind.COLUMN -> state.columnType(element.typeId)?.fcuMpa
        PlanElementKind.FOOTING -> state.footingType(element.typeId)?.fcuMpa
        null -> null
    } ?: 0.0
    val width = row.widthMm
    val depth = row.depthMm
    val loadShare = if (width != null && depth != null) {
        PlanElementReport.loadShareOfFcu(row.designLoadKn, width, depth, fcu)
    } else {
        null
    }
    return PlanElementReport.risks(
        row.utilization,
        PlanElementReport.steelPerM3(row.bbsSteelKg, row.concreteM3),
        loadShare
    )
}

/** Every marked element's flags, keyed by mark, for the drawing. Empty entries are left out. */
internal fun riskMarksOf(state: PlanState, table: PlanQuantities.PlanQuantityTable): Map<String, List<PlanElementReport.Risk>> =
    table.elements
        .associate { row -> row.mark to elementRisks(state, row) }
        .filterValues { it.isNotEmpty() }
