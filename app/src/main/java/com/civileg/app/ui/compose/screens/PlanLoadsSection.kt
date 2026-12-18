package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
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
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.plan2d.PlanLoadPath
import com.civileg.app.domain.plan2d.PlanPrefill
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.ui.components.AppText
import java.util.Locale

/**
 * The plan's gravity take-down, on the page that owns the geometry.
 *
 * Every number is shown with what produced it: the floor loads and sections at the top, then each column's
 * tributary area, its dead, its live and the code's factored load, and under it the beams that delivered the
 * load. A take-down that computes silently cannot be checked, and a load nobody can check is the same
 * defect as a load typed by hand.
 *
 * The same take-down is what the quantities are designed on (Plan2DViewModel passes one object to both), so
 * the table and the design cannot disagree. A type is one section for all its elements, so its design runs on
 * the heaviest element of that type, and the footer names which element that was and the load it carried.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanLoadsSection(
    state: PlanState,
    loads: Plan2DViewModel.PlanLoads?,
    projectId: Long,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var openMark by remember(state) { mutableStateOf<String?>(null) }
    val result = loads?.result
    val inputs = loads?.inputs
    val governingColumns = remember(state, loads) {
        result?.let { PlanLoadPath.governingColumnLoads(state, it) }.orEmpty()
    }
    val governingFootings = remember(state, loads) {
        result?.let { PlanLoadPath.governingFootingLoads(state, it) }.orEmpty()
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(
                stringResource(R.string.plan_loads_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (inputs == null || result == null) {
                AppText(
                    stringResource(R.string.plan_loads_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            AppText(
                stringResource(
                    R.string.plan_loads_basis,
                    fmt(inputs.slabThicknessMm),
                    fmt(inputs.slabDeadKnm2),
                    fmt(inputs.slabSelfWeightKnm2),
                    fmt(inputs.slabLiveKnm2),
                    fmt(inputs.beamWidthMm),
                    fmt(inputs.beamDepthMm),
                    fmt(inputs.beamExtraDeadKnm),
                    fmt(inputs.beamExtraLiveKnm),
                    state.storeys.size.toString()
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppText(
                stringResource(R.string.plan_loads_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            result.notes.forEach { note ->
                AppText(
                    stringResource(noteText(note)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (result.columns.isEmpty()) {
                AppText(stringResource(R.string.plan_loads_empty), style = MaterialTheme.typography.bodySmall)
                return@Column
            }

            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppText(stringResource(R.string.plan_loads_col_mark), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_loads_col_area), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_loads_col_dead), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_loads_col_live), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                AppText(stringResource(R.string.plan_loads_col_factored), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            }

            result.columns.forEach { c ->
                val open = openMark == c.mark
                Card(onClick = { openMark = if (open) null else c.mark }, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppText(c.mark, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            AppText(fmt(c.tributaryAreaM2), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            AppText(fmt(c.deadKn), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            AppText(fmt(c.liveKn), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            AppText(fmt(c.factoredKn), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                        if (open) {
                            AppText(
                                stringResource(R.string.plan_loads_sources_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            c.storeys.forEach { s ->
                                AppText(
                                    stringResource(R.string.plan_loads_storey_row, s.storeyId, fmt(s.deadKn), fmt(s.liveKn)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            c.deliveries.forEach { d ->
                                AppText(
                                    stringResource(
                                        R.string.plan_loads_source_row,
                                        d.beamMark,
                                        fmt(d.lengthMm / 1000.0),
                                        fmt(d.deadKn),
                                        fmt(d.liveKn)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AppText(
                                stringResource(R.string.plan_loads_service_row, fmt(c.serviceKn)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            // The hand-off: the column page opens with these two loads already in its fields,
                            // so the number the table shows is the number the design runs on.
                            TextButton(onClick = {
                                PlanPrefill.putColumn(PlanPrefill.Column(projectId, c.mark, c.deadKn, c.liveKn))
                                onOpenPage("project/$projectId/column")
                            }) {
                                AppText(stringResource(R.string.plan_loads_open_column), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            if (result.footings.isNotEmpty()) {
                HorizontalDivider()
                AppText(
                    stringResource(R.string.plan_loads_footing_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                result.footings.forEach { f ->
                    AppText(
                        stringResource(
                            R.string.plan_loads_footing_row,
                            f.mark,
                            f.columnMark,
                            fmt(f.serviceKn),
                            fmt(f.factoredKn)
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = {
                        PlanPrefill.putFooting(PlanPrefill.Footing(projectId, f.mark, f.serviceKn, f.factoredKn))
                        onOpenPage("project/$projectId/footing")
                    }) {
                        AppText(stringResource(R.string.plan_loads_open_footing), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            HorizontalDivider()
            AppText(
                stringResource(R.string.plan_loads_design_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            governingColumns.values.forEach { t ->
                AppText(
                    stringResource(R.string.plan_loads_governing_column, t.typeId, t.mark, fmt(t.factoredKn)),
                    style = MaterialTheme.typography.bodySmall
                )
                // The slenderness inputs the design ran on, printed as they are: a condition or a ratio the
                // engineer has not entered says so instead of being shown as a value the app chose.
                state.columnType(t.typeId)?.let { type ->
                    AppText(
                        stringResource(
                            R.string.plan_loads_column_slenderness,
                            type.bracing?.let { stringResource(bracingText(it)) }
                                ?: stringResource(R.string.plan_loads_not_set),
                            type.alpha1?.let { fmt(it) } ?: stringResource(R.string.plan_loads_not_set),
                            type.alpha2?.let { fmt(it) } ?: stringResource(R.string.plan_loads_not_set)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            governingFootings.values.forEach { t ->
                AppText(
                    stringResource(R.string.plan_loads_governing_footing, t.typeId, t.mark, fmt(t.factoredKn), fmt(t.serviceKn)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            AppText(
                stringResource(R.string.plan_loads_basis_used),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppText(
                stringResource(R.string.plan_loads_column_verdict_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun bracingText(bracing: ColumnBracing): Int = when (bracing) {
    ColumnBracing.Braced -> R.string.plan_loads_braced
    ColumnBracing.Unbraced -> R.string.plan_loads_unbraced
}

private fun noteText(note: PlanLoadPath.Note): Int = when (note) {
    PlanLoadPath.Note.NO_GRID -> R.string.plan_loads_no_grid
    PlanLoadPath.Note.NO_STOREY -> R.string.plan_loads_no_storey
    PlanLoadPath.Note.NO_COLUMN -> R.string.plan_loads_no_column
    PlanLoadPath.Note.NO_COLUMN_TYPE -> R.string.plan_loads_no_column_type
    PlanLoadPath.Note.BAY_WITHOUT_COLUMN -> R.string.plan_loads_note_bay
    PlanLoadPath.Note.FOOTING_WITHOUT_COLUMN -> R.string.plan_loads_note_footing
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
