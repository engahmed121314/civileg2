package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.plan2d.PlanElementReport
import com.civileg.app.domain.plan2d.PlanLoadPath
import com.civileg.app.domain.plan2d.PlanQuantities
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.ui.components.AppText
import java.util.Locale

/**
 * The full element table: element, dimensions, reinforcement, safety ratio, cost, and the flags.
 *
 * Every number is the design's own - the section it designed, the bars it placed, the checks it ran, the
 * three quantities priced at the rates the engineer typed. Nothing here computes a design and nothing here
 * prints a zero where a number does not exist: a missing ratio prints as a dash and a missing rate prints the
 * cost as unpriced.
 */
@Composable
fun PlanElementTable(
    state: PlanState,
    table: PlanQuantities.PlanQuantityTable,
    currency: String,
    projectId: Long,
    loads: PlanLoadPath.Result?,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // The row that is open in the detail. The section's own tap will drive the same state when the drawing
    // reports which element was pressed; the table is the entry that exists today.
    var openMark by remember(table) { mutableStateOf<String?>(null) }
    val pricedTotal = table.elements.mapNotNull { it.cost }.takeIf { it.isNotEmpty() }?.sum()
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(
                stringResource(R.string.plan_table_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            AppText(
                stringResource(
                    R.string.plan_table_thresholds,
                    fmt(PlanElementReport.SAFETY_ALERT_RATIO * 100.0),
                    fmt(PlanElementReport.STEEL_ALERT_KG_PER_M3),
                    fmt(PlanElementReport.LOAD_ALERT_SHARE_OF_FCU * 100.0)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppText(stringResource(R.string.plan_table_col_element), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_table_col_size), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_table_col_bars), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.4f))
                AppText(stringResource(R.string.plan_table_col_ratio), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_table_col_cost), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            }
            table.elements.forEach { row ->
                val risks = elementRisks(state, row)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openMark = row.mark }
                        .padding(vertical = 2.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppText("${row.mark} ${row.typeName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        AppText(
                            row.widthMm?.let { w -> row.depthMm?.let { d -> "${fmt0(w)}x${fmt0(d)}" } } ?: "-",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        AppText(row.reinforcement.ifBlank { "-" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.4f))
                        AppText(
                            row.utilization?.let { fmt(it) } ?: "-",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        AppText(
                            row.cost?.let { fmt0(it) } ?: stringResource(R.string.plan_table_unpriced),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // The strings are resolved before the join: joinToString is not inline, so a composable
                    // call inside its lambda would not compile.
                    val riskLabels = risks.map { stringResource(riskText(it)) }
                    if (riskLabels.isNotEmpty()) {
                        AppText(
                            riskLabels.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                HorizontalDivider()
            }
            openMark?.let { mark ->
                PlanElementDetail(
                    mark = mark,
                    state = state,
                    table = table,
                    loads = loads,
                    currency = currency,
                    projectId = projectId,
                    onOpenPage = onOpenPage,
                    onClose = { openMark = null }
                )
            }
            AppText(
                if (pricedTotal == null) {
                    stringResource(R.string.plan_table_total_unpriced)
                } else {
                    stringResource(R.string.plan_table_total, fmt0(pricedTotal), currency)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun riskText(risk: PlanElementReport.Risk): Int = when (risk) {
    PlanElementReport.Risk.LOW_SAFETY -> R.string.plan_risk_low_safety
    PlanElementReport.Risk.HIGH_STEEL -> R.string.plan_risk_high_steel
    PlanElementReport.Risk.HIGH_LOAD -> R.string.plan_risk_high_load
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)
