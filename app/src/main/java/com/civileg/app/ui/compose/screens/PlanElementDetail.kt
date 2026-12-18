package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.civileg.app.R
import com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanElementReport
import com.civileg.app.domain.plan2d.PlanLoadPath
import com.civileg.app.domain.plan2d.PlanPrefill
import com.civileg.app.domain.plan2d.PlanQuantities
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.ui.components.AppText
import java.util.Locale

/**
 * One element's full detail, opened from the section: the section the design chose, the reinforcement it
 * placed, the ratio it reported, what it costs, the load it was designed on and the cases it was run for.
 *
 * Everything is read from the design's own row and the element's type. Nothing is computed here and no number
 * is invented: a value the design did not produce prints as a dash, and an element with no row says it has no
 * design yet rather than showing a detail of zeros.
 */
@Composable
fun PlanElementDetail(
    mark: String,
    state: PlanState,
    table: PlanQuantities.PlanQuantityTable,
    loads: PlanLoadPath.Result?,
    currency: String,
    projectId: Long,
    onOpenPage: (String) -> Unit,
    onClose: () -> Unit
) {
    val element = state.elements.firstOrNull { state.markOf(it) == mark }
    val row = table.elements.firstOrNull { it.mark == mark }
    val columnType = element?.takeIf { it.kind == PlanElementKind.COLUMN }?.let { state.columnType(it.typeId) }
    val footingType = element?.takeIf { it.kind == PlanElementKind.FOOTING }?.let { state.footingType(it.typeId) }
    val isColumn = element?.kind == PlanElementKind.COLUMN

    Dialog(onDismissRequest = onClose) {
        Card {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppText(
                    stringResource(R.string.plan_detail_title, mark, row?.typeName ?: ""),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (row == null) {
                    AppText(stringResource(R.string.plan_detail_no_design), style = MaterialTheme.typography.bodyMedium)
                } else {
                    // The same flags the table marks, from the same function: the detail must not show fewer
                    // flags than the row it was opened from.
                    val risks = elementRisks(state, row)
                    detailRow(stringResource(R.string.plan_detail_size), row.widthMm?.let { w -> row.depthMm?.let { d -> "${fmt0(w)} x ${fmt0(d)} mm" } } ?: "-")
                    detailRow(stringResource(R.string.plan_detail_bars), row.reinforcement.ifBlank { "-" })
                    detailRow(stringResource(R.string.plan_detail_ratio), row.utilization?.let { fmt(it) } ?: "-")
                    detailRow(stringResource(R.string.plan_detail_cost), row.cost?.let { "${fmt0(it)} $currency" } ?: stringResource(R.string.plan_table_unpriced))
                    detailRow(stringResource(R.string.plan_detail_concrete), "${fmt(row.concreteM3)} m3")
                    detailRow(stringResource(R.string.plan_detail_formwork), "${fmt(row.formworkM2)} m2")
                    detailRow(stringResource(R.string.plan_detail_steel), "${fmt(row.bbsSteelKg)} kg")
                    // The engine's own refusal, in the reader's words: the keys it named are the inputs the
                    // page is waiting for, not a failed check. The string itself travels to the renderer as it is.
                    row.refusal?.let { raw ->
                        val keys = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        val labels = keys.map { key ->
                            when (key) {
                                ColumnSlendernessInputs.KEY_BRACING -> stringResource(R.string.column_bracing)
                                ColumnSlendernessInputs.KEY_END_CONDITION -> stringResource(R.string.column_end_condition)
                                else -> key
                            }
                        }
                        if (labels.isNotEmpty()) {
                            detailRow(stringResource(R.string.plan_detail_refusal), labels.joinToString(", "))
                        }
                    }
                    if (risks.isNotEmpty()) {
                        val labels = risks.map { stringResource(riskLabel(it)) }
                        detailRow(stringResource(R.string.plan_detail_flags), labels.joinToString(" · "))
                    }
                    HorizontalDivider()
                    detailRow(stringResource(R.string.plan_detail_load), "${fmt(row.designLoadKn)} kN")
                    row.governingMark?.let { governing ->
                        detailRow(stringResource(R.string.plan_detail_governing), governing)
                    }
                    row.designServiceKn?.let { service ->
                        detailRow(stringResource(R.string.plan_detail_service), "${fmt(service)} kN")
                    }
                    // The cases the design was run for: the code, and for a column the slenderness inputs it
                    // used. A null stays "not set" - it is what the engine read.
                    columnType?.let { type ->
                        detailRow(stringResource(R.string.plan_detail_code), type.code.name)
                        detailRow(
                            stringResource(R.string.plan_detail_slenderness),
                            stringResource(
                                R.string.plan_loads_column_slenderness,
                                type.bracing?.name ?: stringResource(R.string.plan_loads_not_set),
                                type.alpha1?.let { fmt(it) } ?: stringResource(R.string.plan_loads_not_set),
                                type.alpha2?.let { fmt(it) } ?: stringResource(R.string.plan_loads_not_set)
                            )
                        )
                    }
                    footingType?.let { type ->
                        detailRow(stringResource(R.string.plan_detail_code), type.code.name)
                        detailRow(stringResource(R.string.plan_detail_soil), "${fmt(type.soilKpa)} kPa")
                    }
                    detailRow(stringResource(R.string.plan_detail_storeys), state.storeys.size.toString())
                }
                HorizontalDivider()
                TextButton(onClick = {
                    if (isColumn) {
                        val column = loads?.columns?.firstOrNull { it.mark == mark }
                        if (column != null) {
                            PlanPrefill.putColumn(PlanPrefill.Column(projectId, column.mark, column.deadKn, column.liveKn))
                        }
                        onOpenPage("project/$projectId/column")
                    } else {
                        val footing = loads?.footings?.firstOrNull { it.mark == mark }
                        if (footing != null) {
                            PlanPrefill.putFooting(PlanPrefill.Footing(projectId, footing.mark, footing.serviceKn, footing.factoredKn))
                        }
                        onOpenPage("project/$projectId/footing")
                    }
                    onClose()
                }) {
                    AppText(
                        stringResource(if (isColumn) R.string.plan_loads_open_column else R.string.plan_loads_open_footing),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                TextButton(onClick = onClose) {
                    AppText(stringResource(R.string.plan_detail_close), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun detailRow(label: String, value: String) {
    androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxWidth()) {
        AppText(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        AppText(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

private fun riskLabel(risk: PlanElementReport.Risk): Int = when (risk) {
    PlanElementReport.Risk.LOW_SAFETY -> R.string.plan_risk_low_safety
    PlanElementReport.Risk.HIGH_STEEL -> R.string.plan_risk_high_steel
    PlanElementReport.Risk.HIGH_LOAD -> R.string.plan_risk_high_load
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)
