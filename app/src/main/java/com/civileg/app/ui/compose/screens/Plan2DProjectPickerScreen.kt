// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Opens the 2D plan of a project.
 *
 * The plan belongs to a project, so the screen asks which one first and never falls back to a project of
 * its own choosing: an empty list offers to create one instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan2DProjectPickerScreen(
    onOpenProject: (Long) -> Unit,
    onNavigateBack: () -> Unit = {},
    viewModel: Plan2DProjectPickerViewModel = hiltViewModel()
) {
    val projects by viewModel.projects.collectAsState()
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.plan2d_pick_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.plan2d_pick_hint), style = MaterialTheme.typography.bodySmall)

            if (projects.isEmpty()) {
                Text(stringResource(R.string.plan2d_pick_empty), style = MaterialTheme.typography.bodyMedium)
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(projects, key = { it.id }) { project ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenProject(project.id) }
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                project.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (project.location.isNotBlank()) {
                                Text(project.location, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Text(stringResource(R.string.plan2d_pick_create_title), style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.plan2d_pick_new_name)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = newName.isNotBlank() && !creating,
                    onClick = {
                        creating = true
                        scope.launch {
                            val id = viewModel.createProject(newName)
                            // The insert runs on the database's dispatcher. Navigation is the screen's, and a
                            // NavController may only be driven from the main thread: returning from withContext is
                            // not a guarantee of being back on it, and the page-artifact harness resumes this
                            // continuation on a background worker. NavController threw "Method setCurrentState must
                            // be called on the main thread" at the navigate call in MainActivity and the app died
                            // before the plan page was composed, so the press did nothing but crash.
                            withContext(Dispatchers.Main.immediate) {
                                newName = ""
                                creating = false
                                onOpenProject(id)
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.plan2d_pick_create))
                }
            }
        }
    }
}
