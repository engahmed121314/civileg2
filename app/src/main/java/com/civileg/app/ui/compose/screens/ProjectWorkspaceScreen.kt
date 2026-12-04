package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.ui.components.AppText

/** One page that takes the project id in its route. */
data class ProjectWorkspaceEntry(val titleResId: Int, val route: String)

/**
 * Entry point for an opened project. Lists only pages that are reached by a project-id route;
 * it does not compute anything and does not duplicate any page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectWorkspaceScreen(
    projectName: String,
    projectId: Long,
    onOpen: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val entries = listOf(
        ProjectWorkspaceEntry(R.string.results_summary, "project_summary/$projectId"),
        ProjectWorkspaceEntry(R.string.execution_logs_title, "execution_log/$projectId"),
        ProjectWorkspaceEntry(R.string.mbbs_title, "master_bbs/$projectId")
    )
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
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(entries, key = { it.route }) { entry ->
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
