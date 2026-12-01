package com.civileg.shared.masterbbs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Stateful entry point: collects the ViewModel. Replaces hiltViewModel() + observeAsState(). */
@Composable
fun MasterBbsScreen(
    projectId: Long,
    projectName: String,
    viewModel: MasterBbsViewModel,
    onNavigateBack: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(projectId) { viewModel.loadProjectBbs(projectId) }
    MasterBbsContent(projectName, state, onNavigateBack)
}

/** Stateless content: previewable and testable, same layout as the Android screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterBbsContent(projectName: String, state: MasterBbsUiState, onNavigateBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Project Master BBS", fontWeight = FontWeight.Bold) },
                // Back arrow: Icons.AutoMirrored needs material-icons-extended; text stand-in until icons are shared.
                navigationIcon = { TextButton(onClick = onNavigateBack) { Text("Back") } },
            )
        },
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(projectName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Factory Fabrication List", style = MaterialTheme.typography.bodyMedium)
                }
                if (state.rows.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f))) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(state.optimizationText, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    items(state.rows) { BbsListItem(it) }
                } else {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                            Text(state.errorMessage ?: "No design data found for BBS generation.", color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BbsListItem(row: BbsRow) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Ø${row.diameter} - Shape ${row.shapeCode}", fontWeight = FontWeight.Bold)
                Text("L = ${row.totalLengthPerBarMm.toInt()} mm", fontSize = 12.sp, color = Color.Gray)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Qty: ${row.count}", fontWeight = FontWeight.Black)
                Text("${formatKg(row.totalWeightKg)} kg", fontSize = 11.sp)
            }
        }
    }
}
