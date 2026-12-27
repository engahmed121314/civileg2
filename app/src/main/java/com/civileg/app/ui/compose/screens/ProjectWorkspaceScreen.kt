// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.db.Design
import com.civileg.app.utils.flattenStoredResult
import com.civileg.app.utils.SavedInputs
import com.civileg.app.utils.SavedNotes
import com.civileg.app.utils.savedInputs
import com.civileg.app.utils.savedNotes
import com.civileg.app.db.DesignAssessment
import com.civileg.app.db.DesignType
import com.civileg.app.db.assessment
import com.civileg.app.ui.components.AppText
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** One page that takes the project id in its route. */
data class ProjectWorkspaceEntry(val titleResId: Int, val route: String)

/** Type label from the same strings the Home screen uses for each design type (Arabic or English by app language). */
@Composable
internal fun designTypeLabel(design: Design): String = stringResource(
    when (design.type) {
        DesignType.BEAM -> R.string.design_type_beam
        DesignType.COLUMN -> R.string.design_type_column
        DesignType.SLAB -> R.string.design_type_slab
        DesignType.FOOTING -> R.string.design_type_footing
        DesignType.STAIRCASE -> R.string.design_type_staircase
        DesignType.RETAINING_WALL -> R.string.design_type_retaining_wall
        DesignType.WATER_TANK -> R.string.design_type_water_tank
        DesignType.SEISMIC -> R.string.design_type_seismic
        DesignType.STEEL_MEMBER -> R.string.design_type_steel_member
        DesignType.PILE -> R.string.design_type_pile
        DesignType.STEEL_WAREHOUSE -> R.string.design_type_steel_warehouse
        DesignType.FRAME_ANALYSIS -> R.string.design_type_frame_analysis
        DesignType.PILE_FOUNDATION -> R.string.design_type_pile_foundation
        DesignType.FLAT_SLAB -> R.string.design_type_flat_slab
        DesignType.SHEAR_WALL -> R.string.design_type_shear_wall
        DesignType.CONCRETE_MIX -> R.string.design_type_concrete_mix
        DesignType.SOIL_BEARING -> R.string.design_type_soil_bearing
        DesignType.WIND_LOAD -> R.string.design_type_wind_load
        DesignType.WAFFLE_SLAB -> R.string.home_waffle_slab
        DesignType.HORDI_SLAB -> R.string.home_hordi_slab
        DesignType.COMBINED_FOOTING -> R.string.project_page_type_combined_footing
    }
)

/**
 * What the saved design's recorded check result says, read by the app's own stored-assessment reader
 * (db/DesignAssessment.kt): checks passed, or a listed check failed. Anything else (unfinished checks, a type with no
 * recorded result) prints no status text at all, no placeholder.
 */
@Composable
internal fun designStatusLabel(design: Design): String? = when (design.assessment()) {
    DesignAssessment.PASS -> stringResource(R.string.project_page_status_safe)
    DesignAssessment.FAIL -> stringResource(R.string.project_page_status_failed)
    DesignAssessment.NOT_ATTEMPTED -> stringResource(R.string.slab_no_design_produced)
    DesignAssessment.INCOMPLETE, DesignAssessment.NOT_TRACKED -> null
}

/**
 * The opened project: header, its saved designs, and the pages that take this project's id.
 * It computes nothing and does not duplicate any page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectWorkspaceScreen(
    projectName: String,
    projectId: Long,
    designs: List<Design>,
    onOpen: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val pages = listOf(
        ProjectWorkspaceEntry(R.string.site_title, "project/$projectId/site"),
        ProjectWorkspaceEntry(R.string.results_summary, "project_summary/$projectId"),
        ProjectWorkspaceEntry(R.string.execution_logs_title, "execution_log/$projectId"),
        ProjectWorkspaceEntry(R.string.mbbs_title, "master_bbs/$projectId"),
        ProjectWorkspaceEntry(R.string.quantity_surveying, "project/$projectId/boq"),
        ProjectWorkspaceEntry(R.string.home_column, "project/$projectId/column"),
        ProjectWorkspaceEntry(R.string.home_beam, "project/$projectId/beam"),
        ProjectWorkspaceEntry(R.string.home_slab, "project/$projectId/slab"),
        ProjectWorkspaceEntry(R.string.home_footing, "project/$projectId/footing"),
        ProjectWorkspaceEntry(R.string.home_stair, "project/$projectId/stairs"),
        ProjectWorkspaceEntry(R.string.home_retaining_wall, "project/$projectId/retaining_wall"),
        ProjectWorkspaceEntry(R.string.home_tank, "project/$projectId/tank"),
        ProjectWorkspaceEntry(R.string.home_seismic, "project/$projectId/seismic"),
        ProjectWorkspaceEntry(R.string.home_frame, "project/$projectId/frame_analysis")
    )
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val listState = rememberLazyListState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(projectName, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                val last = designs.maxByOrNull { it.createdAt }
                AppText(
                    if (last == null) stringResource(R.string.project_page_no_designs)
                    else stringResource(
                        R.string.project_page_count_line,
                        LocalContext.current.resources.getQuantityString(R.plurals.project_page_designs, designs.size, designs.size),
                        dateFormat.format(last.createdAt)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (designs.isNotEmpty()) {
                item {
                    AppText(
                        stringResource(R.string.project_page_saved_designs),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(designs, key = { "d" + it.id }) { design ->
                    Card(onClick = { onOpen("design_result/${design.id}") }, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(design.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                AppText(designTypeLabel(design), style = MaterialTheme.typography.bodySmall)
                                AppText(
                                    listOfNotNull(designStatusLabel(design), dateFormat.format(design.createdAt)).joinToString("  |  "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
            item {
                AppText(
                    stringResource(R.string.project_page_pages),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(pages, key = { it.route }) { entry ->
                Card(onClick = { onOpen(entry.route) }, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppText(
                            stringResource(entry.titleResId),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
    }
}

/** Read-only view of what was saved on a Design row. No calculation, drawing or export. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoredDesignScreen(design: Design?, onNavigateBack: () -> Unit) {
    val rows = remember(design?.id) { design?.let { flattenStoredResult(it.results) } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        AppText(design?.name ?: "", fontWeight = FontWeight.Bold)
                        if (design != null) AppText(designTypeLabel(design), style = MaterialTheme.typography.labelMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                AppText(
                    stringResource(R.string.stored_result_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppText(
                    stringResource(R.string.stored_result_field_names_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (design != null) {
                item {
                    AppText(
                        listOfNotNull(designStatusLabel(design), design.codeUsed.takeIf { it.isNotBlank() }).joinToString("  |  "),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (design != null && rows == null) {
                item { AppText(stringResource(R.string.stored_result_unreadable), color = MaterialTheme.colorScheme.error) }
            }
            rows?.let { list ->
                items(list.size) { i ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppText(list[i].first, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AppText(list[i].second, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider()
                }
            }

            // The inputs the result was computed from, from the same row. Everything the two sections need is derived
            // inside the item that draws them: a LazyColumn's content lambda is not a composable scope, so remember()
            // and stringResource() belong in the item, not beside it.
            if (design != null) {
                item {
                    when (val saved = remember(design.id, design.inputData) {
                        savedInputs(design.type, design.inputData)
                    }) {
                        SavedInputs.None -> Unit
                        SavedInputs.Unreadable -> AppText(
                            stringResource(R.string.stored_inputs_unreadable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        is SavedInputs.Rows -> Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            AppText(
                                stringResource(R.string.stored_inputs_section),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            AppText(
                                stringResource(R.string.stored_inputs_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            saved.rows.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AppText(label, modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    AppText(value, modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
            // The notes the design raised, in the language they were raised in. A row saved before the notes were
            // stored says nothing here rather than claiming the design raised none, and a row that cannot be read
            // says that instead.
            if (design != null) {
                item {
                    when (val notes = remember(design.id, design.results) { savedNotes(design.results) }) {
                        SavedNotes.NotStored -> Unit
                        SavedNotes.Unreadable -> AppText(
                            stringResource(R.string.stored_notes_unreadable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        SavedNotes.NoneRaised -> AppText(
                            stringResource(R.string.stored_notes_none_raised),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        is SavedNotes.Notes -> Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            AppText(
                                stringResource(R.string.stored_notes_section),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            notes.notes.forEach { note ->
                                val label = stringResource(
                                    when {
                                        note.governing && note.isArabic -> R.string.stored_notes_governing_ar
                                        note.governing -> R.string.stored_notes_governing_en
                                        note.isArabic -> R.string.stored_notes_warning_ar
                                        else -> R.string.stored_notes_warning_en
                                    }
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AppText(label, modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    AppText(note.text, modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }

        }
    }
}
