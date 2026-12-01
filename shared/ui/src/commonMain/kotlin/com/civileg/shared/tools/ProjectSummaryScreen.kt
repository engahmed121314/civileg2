package com.civileg.shared.tools

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.civileg.shared.charts.PieChart
import com.civileg.shared.charts.PieSlice
import com.civileg.shared.charts.VordiplomColors
import com.civileg.shared.design.components.AppText
import com.civileg.shared.design.responsive.dimens

/** UI model mapped from the engine's ProjectSummary by the platform adapter (keeps this screen free of engine/Room types). */
data class ProjectSummaryUi(
    val totalCost: Double,
    val totalConcrete: Double,
    val totalSteel: Double,
    val designCount: Int,
    val pricedDesignCount: Int,
    val costBreakdown: Map<String, Double>,
    val costEfficiencyIndex: Double,
)

/**
 * Multiplatform ProjectSummaryScreen. Differences from the Android screen, all deliberate seams:
 *  - PDF export is a callback (`onExportPdf`); Android wires the existing ViewModel/iText path, iOS later wires CoreGraphics.
 *  - errorMessage is a plain value (StateFlow collected by the caller), no LiveData/LocalContext.
 *  - the pie chart is the shared Canvas PieChart (no AndroidView/MPAndroidChart).
 *  - the Android pie animated (animateY 1000) and drew value labels on slices; this one shows static slices + legend with percents.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSummaryScreen(
    summary: ProjectSummaryUi,
    projectName: String,
    errorMessage: String?,
    onExportPdf: () -> Unit,
    onNavigateBack: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long) }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText("Project Executive Summary", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = onExportPdf) { Icon(Icons.Default.PictureAsPdf, null) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize()
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding, vertical = MaterialTheme.dimens.screenVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.sectionSpacing),
        ) {
            AppText(projectName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            SummaryKPIRow(summary)
            AppText("Cost Breakdown by Element", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            PieChart(
                slices = summary.costBreakdown.map { PieSlice(it.key, it.value) },
                modifier = Modifier.fillMaxWidth().height(300.dp),
                colors = VordiplomColors,
            )
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.2f))) {
                Column(modifier = Modifier.padding(16.dp)) {
                    AppText("Efficiency Insights", fontWeight = FontWeight.Bold)
                    AppText("Construction IQ Index: ${formatFixed(summary.costEfficiencyIndex, 2)}", style = MaterialTheme.typography.bodyMedium)
                    AppText("Potential waste savings identified: 5-8% via optimized BBS.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

@Composable
fun SummaryKPIRow(summary: ProjectSummaryUi) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KPICard("Total Cost", formatFixed(summary.totalCost, 0, grouping = true), "EGP", Modifier.weight(1f))
            KPICard("Concrete", formatFixed(summary.totalConcrete, 1), "m³", Modifier.weight(1f))
            KPICard("Steel", formatFixed(summary.totalSteel, 0, grouping = true), "kg", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val steelDensity = if (summary.totalConcrete > 0) summary.totalSteel / summary.totalConcrete else 0.0
            KPICard("Steel Density", formatFixed(steelDensity, 1), "kg/m³", Modifier.weight(1f))
            KPICard("Design Count", "${summary.designCount}", "Elements", Modifier.weight(1f))
            KPICard(
                "Avg Cost/Priced Elem",
                "${if (summary.pricedDesignCount > 0) (summary.totalCost / summary.pricedDesignCount).toInt() else 0}",
                "EGP, ${summary.pricedDesignCount}/${summary.designCount} priced",
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun KPICard(label: String, value: String, unit: String, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(label, style = MaterialTheme.typography.labelSmall)
            AppText(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
            AppText(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
