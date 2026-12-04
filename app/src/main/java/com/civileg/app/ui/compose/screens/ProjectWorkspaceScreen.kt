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
import com.civileg.app.ui.components.AppText
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** One page that takes the project id in its route. */
data class ProjectWorkspaceEntry(val titleResId: Int, val route: String)

/** "BEAM" -> "Beam", "RETAINING_WALL" -> "Retaining wall". Plain label for the stored design type. */
internal fun designTypeLabel(design: Design): String =
    design.type.name.replace('_', ' ').lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }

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
                                    stringResource(
                                        if (design.isSafe) R.string.project_page_marked_safe else R.string.project_page_not_marked_safe
                                    ) + "  |  " + dateFormat.format(design.createdAt),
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

/** Flattens the saved results JSON into (label, value) rows. Nothing is recomputed or reformatted beyond naming. */
internal fun flattenStoredResult(json: String, maxRows: Int = 400): List<Pair<String, String>>? {
    val root: Any = try {
        val t = json.trim()
        if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
    } catch (e: Exception) {
        return null
    }
    val rows = ArrayList<Pair<String, String>>()
    fun humanize(k: String) = k.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ')
        .lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
    fun walk(value: Any?, label: String) {
        if (rows.size >= maxRows) return
        when (value) {
            is JSONObject -> value.keys().asSequence().toList().forEach { k ->
                walk(value.opt(k), if (label.isEmpty()) humanize(k) else "$label / ${humanize(k)}")
            }
            is JSONArray -> {
                if (value.length() == 0) rows.add(label to "-")
                else for (i in 0 until value.length()) walk(value.opt(i), "$label [${i + 1}]")
            }
            null, JSONObject.NULL -> rows.add(label to "-")
            else -> rows.add(label to value.toString())
        }
    }
    walk(root, "")
    return rows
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
            }
            if (design != null) {
                item {
                    AppText(
                        stringResource(
                            if (design.isSafe) R.string.project_page_marked_safe else R.string.project_page_not_marked_safe
                        ) + "  |  " + design.codeUsed,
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
        }
    }
}
