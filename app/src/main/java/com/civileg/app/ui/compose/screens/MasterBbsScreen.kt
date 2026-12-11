package com.civileg.app.ui.compose.screens

import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.BbsReadFailure
import com.civileg.app.viewmodel.MasterBbsViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MasterBbsScreen(
    projectId: Long,
    projectName: String,
    viewModel: MasterBbsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val allEntries by viewModel.bbsEntries.observeAsState(emptyList())
    val isLoading by viewModel.isLoading.observeAsState(false)
    val beamsWithoutSchedule by viewModel.beamsWithoutSchedule.observeAsState(0)
    val columnsWithoutLap by viewModel.columnsWithoutLap.observeAsState(0)
    val readFailures by viewModel.readFailures.observeAsState(emptyList<BbsReadFailure>())
    val designCount by viewModel.designCount.observeAsState(0)
    val errorMessage by viewModel.errorMessage.observeAsState()

    // BBS generation failures set errorMessage; without a snackbar they were invisible.
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long) }
    }

    LaunchedEffect(projectId) {
        viewModel.loadProjectBbs(projectId)
    }

    val combinedBbs = remember(allEntries) { allEntries }
    val optimization = remember(combinedBbs) { BbsGenerator.optimizeCutting(combinedBbs) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.mbbs_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.cardSpacing)
            ) {
                item {
                    AppText(projectName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    AppText(stringResource(R.string.mbbs_subtitle), style = MaterialTheme.typography.bodyMedium)
                }

                if (beamsWithoutSchedule > 0) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(stringResource(R.string.beam_bbs_unavailable_title), fontWeight = FontWeight.Bold)
                                AppText(stringResource(R.string.beam_bbs_unavailable_body), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (columnsWithoutLap > 0) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(stringResource(R.string.column_bbs_lap_not_issued_title), fontWeight = FontWeight.Bold)
                                AppText(stringResource(R.string.column_bbs_lap_not_issued_body), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (readFailures.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(stringResource(R.string.mbbs_read_failure_title), fontWeight = FontWeight.Bold)
                                AppText(stringResource(R.string.mbbs_read_failure_body), style = MaterialTheme.typography.bodySmall)
                                readFailures.forEach { failure ->
                                    AppText(
                                        "${failure.member} (${failure.type.name.lowercase(Locale.US)}): ${failure.reason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (combinedBbs.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f))) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(12.dp))
                                AppText(optimization, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    items(combinedBbs) { entry ->
                        BbsListItem(entry)
                    }
                } else {
                    // Always one true sentence: an empty table with nothing above it reads as a screen that failed to
                    // load, and "nothing here" must not look like "nothing loaded".
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                            AppText(stringResource(if (designCount == 0) R.string.mbbs_no_data else R.string.mbbs_no_bars), color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BbsListItem(entry: BbsEntry) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                AppText(stringResource(R.string.mbbs_shape, entry.diameter.toString(), entry.shapeCode.toString()), fontWeight = FontWeight.Bold)
                AppText("L = ${entry.totalLengthPerBar.toInt()} mm", fontSize = 12.sp, color = Color.Gray)
            }
            Column(horizontalAlignment = Alignment.End) {
                AppText(stringResource(R.string.mbbs_qty, entry.count), fontWeight = FontWeight.Black)
                AppText("${String.format(Locale.US, "%.1f", entry.totalWeightKg)} kg", fontSize = 11.sp)
            }
        }
    }
}
