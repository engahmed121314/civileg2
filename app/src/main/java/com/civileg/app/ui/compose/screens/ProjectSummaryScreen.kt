package com.civileg.app.ui.compose.screens

import androidx.compose.ui.res.stringResource
import com.civileg.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.domain.entities.ProjectSummary
import com.civileg.app.viewmodel.ProjectViewModel
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.utils.ColorTemplate
import java.util.Locale
import com.civileg.app.utils.LocaleHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSummaryScreen(
    summary: ProjectSummary,
    projectName: String,
    projectId: Long,
    viewModel: ProjectViewModel,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.psum_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.exportProjectSummaryToPdf(context, projectId, projectName)
                        }
                    ) {
                        Icon(Icons.Default.PictureAsPdf, null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding, vertical = MaterialTheme.dimens.screenVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.sectionSpacing)
        ) {
            AppText(projectName, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            
            SummaryKPIRow(summary)
            
            AppText(stringResource(R.string.psum_cost_breakdown), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            
            Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                AndroidView(factory = { context ->
                    PieChart(context).apply {
                        description.isEnabled = false
                        legend.isEnabled = true
                        legend.textColor = android.graphics.Color.GRAY
                        setEntryLabelColor(android.graphics.Color.BLACK)
                        animateY(1000)
                    }
                }, update = { chart ->
                    val entries = summary.costBreakdown.map { PieEntry(it.value.toFloat(), it.key) }
                    val dataSet = PieDataSet(entries, "")
                    dataSet.colors = ColorTemplate.VORDIPLOM_COLORS.toList()
                    dataSet.valueTextSize = 12f
                    chart.data = PieData(dataSet)
                    chart.invalidate()
                })
            }
        }
    }
}

@Composable
fun SummaryKPIRow(summary: ProjectSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The exclusion belongs in the label, not the unit line: a total that leaves out a whole element has
            // to say so where the number is, because that number goes into a valuation.
            KPICard(
                if (summary.partialCostNote != null)
                    LocaleHelper.text(
                        "تكلفة جزئية: بدون حديد البلاطة المسطحة (لم تصدر)",
                        "Partial cost: flat-slab steel excluded (not issued)"
                    )
                else stringResource(R.string.psum_total_cost),
                "${String.format(Locale.US, "%,.0f", summary.totalCost)}",
                "EGP",
                Modifier.weight(1f)
            )
            KPICard(stringResource(R.string.psum_concrete), "${String.format(Locale.US, "%.1f", summary.totalConcrete)}", "m³", Modifier.weight(1f))
            KPICard(
                if (summary.partialCostNote != null || summary.provisionalDesignCount > 0)
                    LocaleHelper.text("حديد (جزئي)", "Steel (partial)")
                else stringResource(R.string.psum_steel),
                "${String.format(Locale.US, "%,.0f", summary.totalSteel)}",
                when {
                    summary.provisionalDesignCount > 0 -> LocaleHelper.text(
                        "كجم، بدون ${summary.provisionalDesignCount} تصميم مبدئي",
                        "kg, excl. ${summary.provisionalDesignCount} provisional design(s)"
                    )
                    summary.partialCostNote != null -> LocaleHelper.text("كجم، بدون البلاطة المسطحة", "kg, excl. flat slab")
                    else -> "kg"
                },
                Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val steelDensity = if (summary.totalConcrete > 0) summary.totalSteel / summary.totalConcrete else 0.0
            KPICard(stringResource(R.string.psum_steel_density), "${String.format(Locale.US, "%.1f", steelDensity)}", "kg/m³", Modifier.weight(1f))
            KPICard(stringResource(R.string.psum_design_count), "${summary.designCount}", stringResource(R.string.psum_elements), Modifier.weight(1f))
            KPICard(stringResource(R.string.psum_avg_cost), "${if(summary.pricedDesignCount > 0) (summary.totalCost/summary.pricedDesignCount).toInt() else 0}", stringResource(R.string.psum_priced_fmt, summary.pricedDesignCount, summary.designCount), Modifier.weight(1f))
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