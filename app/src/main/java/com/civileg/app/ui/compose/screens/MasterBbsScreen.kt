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
import com.civileg.app.domain.calculations.utils.MasterBbsPlan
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
    val beamsNotInSchedule by viewModel.beamsNotInSchedule.observeAsState(false)
    val skipped by viewModel.skipped.observeAsState(emptyList())
    val emptyState by viewModel.emptyState.observeAsState(MasterBbsPlan.EmptyState.NONE)
    val columnsWithoutLap by viewModel.columnsWithoutLap.observeAsState(0)
    val loadFailed by viewModel.loadFailed.observeAsState(false)

    // A load that failed is reported in the page's own words. The view model carries a flag, not an exception, so no
    // library message can reach the reader.
    val loadFailedText = stringResource(R.string.mbbs_load_failed)
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(loadFailed) {
        if (loadFailed) snackbarHostState.showSnackbar(loadFailedText, duration = SnackbarDuration.Long)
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

                if (beamsNotInSchedule) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(stringResource(R.string.mbbs_beam_excluded_title), fontWeight = FontWeight.Bold)
                                AppText(stringResource(R.string.mbbs_beam_excluded_body), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (skipped.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(stringResource(R.string.mbbs_skipped_title), fontWeight = FontWeight.Bold)
                                // One line per design, each with the reason it is not in the table above. A record that
                                // could not be read never reads like a design that is simply out of scope, and no
                                // exception text is printed anywhere: the reason is a code and the sentence is ours.
                                for (s in skipped) {
                                    AppText(
                                        "${s.name}: ${stringResource(skipReasonText(s.reason))}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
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
                    // The condition used to be `designCount == 0 || beamsWithoutSchedule == 0`, which was false for a
                    // project with a single beam in it - the case the app is used in - so the page printed nothing at
                    // all: no rows and no message. It now lives in MasterBbsPlan.emptyState, where it distinguishes a
                    // project with no designs from one where none contributes.
                    val message = when (emptyState) {
                        MasterBbsPlan.EmptyState.NO_DESIGNS -> R.string.mbbs_no_data
                        MasterBbsPlan.EmptyState.NO_ROWS -> R.string.mbbs_no_schedule_rows
                        MasterBbsPlan.EmptyState.NONE -> null
                    }
                    if (message != null) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                                AppText(stringResource(message), color = Color.Gray)
                            }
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

/** The sentence a skipped design is named with, one per reason, so a fault never reads like a scope note. */
private fun skipReasonText(reason: MasterBbsPlan.SkipReason): Int = when (reason) {
    MasterBbsPlan.SkipReason.UNREADABLE -> R.string.mbbs_skip_unreadable
    MasterBbsPlan.SkipReason.REFUSED -> R.string.mbbs_skip_refused
    MasterBbsPlan.SkipReason.FAILED -> R.string.mbbs_skip_failed
    MasterBbsPlan.SkipReason.NOT_SCHEDULED -> R.string.mbbs_skip_not_scheduled
    MasterBbsPlan.SkipReason.BEAM_NOT_ISSUED -> R.string.mbbs_skip_beam_not_issued
    MasterBbsPlan.SkipReason.NO_ROWS -> R.string.mbbs_skip_no_rows
}
