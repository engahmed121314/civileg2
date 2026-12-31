package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.FieldNumber
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.utils.*
import java.io.File

@Composable
fun SiteLayoutScreen() {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var plotWidth by remember { mutableStateOf("20") }
    var plotLength by remember { mutableStateOf("30") }
    var soilCapacity by remember { mutableStateOf("200") }
    
    val columns = remember { mutableStateListOf<ColumnLoad>() }
    var recommendation by remember { mutableStateOf<LayoutRecommendation?>(null) }
    var siteError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding, vertical = MaterialTheme.dimens.screenVerticalPadding)) {
        AppText(stringResource(R.string.site_layout_title), style = MaterialTheme.typography.headlineSmall)
        
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = plotWidth, onValueChange = { plotWidth = it }, label = { AppText(stringResource(R.string.plot_width_label_m)) }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = plotLength, onValueChange = { plotLength = it }, label = { AppText(stringResource(R.string.plot_length_label_m)) }, modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(8.dp))
        
        AppButton(
            label = stringResource(R.string.add_column_manual),
            onClick = {
                columns.add(ColumnLoad("C${columns.size + 1}", 2000.0 * columns.size, 2000.0 * columns.size, 1000.0))
            },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Default.Add
        )

        LazyColumn(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            items(columns) { col ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppText(col.id, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Spacer(modifier = Modifier.width(16.dp))
                        AppText("X: ${col.x.toInt()} Y: ${col.y.toInt()} | P: ${col.axialLoad} kN")
                    }
                }
            }
        }

        AppButton(
            label = stringResource(R.string.analyze_generate_axes),
            onClick = {
                try {
                    siteError = null
                    val inputs = readPlotInputs(plotWidth, plotLength, soilCapacity)
                    if (inputs == null) {
                        siteError = plotInputsMissingMessage(plotWidth, plotLength, soilCapacity)
                    } else {
                        recommendation = LayoutOptimizer.analyzeLayout(
                            inputs.widthM,
                            inputs.lengthM,
                            columns,
                            inputs.soilKpa,
                            DesignCode.ECP
                        )
                    }
                } catch (e: Throwable) {
                    siteError = "خطأ في التحليل: ${e.message?.take(100) ?: "Unknown"}"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Default.Analytics,
            containerOverride = MaterialTheme.colorScheme.secondary,
            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
        )

        recommendation?.let { rec ->
            RecommendationCard(rec)
            
            AppButton(
                label = stringResource(R.string.export_autocad_dxf),
                onClick = {
                    try {
                        siteError = null
                        val inputs = readPlotInputs(plotWidth, plotLength, soilCapacity)
                        if (inputs == null) {
                            siteError = plotInputsMissingMessage(plotWidth, plotLength, soilCapacity)
                        } else {
                        val dxfExporter = DxfExporter.forExport(context)
                        val file = dxfExporter.exportSiteLayout(
                            columns,
                            inputs.widthM,
                            inputs.lengthM,
                            inputs.soilKpa,
                            File(context.cacheDir, "Site_Layout.dxf").absolutePath
                        )
                        ExportUtils.openFile(context, file, "application/dxf")
                        }
                    } catch (e: Throwable) {
                        siteError = "خطأ في التصدير: ${e.message?.take(100) ?: "Unknown"}"
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = Icons.Default.FileDownload,
                containerOverride = MaterialTheme.colorScheme.tertiary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
            )
        }

        // Error display
        siteError?.let { err ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                AppText(err, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
    }
}

@Composable
fun RecommendationCard(rec: LayoutRecommendation) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(stringResource(R.string.expert_recommendation), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            AppText(rec.suggestedType, style = MaterialTheme.typography.headlineSmall)
            AppText(rec.description, style = MaterialTheme.typography.bodyMedium)
            
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            
            AppText(stringResource(R.string.site_coverage_overlaps_format, (rec.coverageRatio * 100).toInt(), rec.overlapsFound), style = MaterialTheme.typography.labelLarge)
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Box(modifier = Modifier.fillMaxWidth().height(200.dp).background(Color.White).border(1.dp, Color.Gray)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    rec.axesX.forEach { x ->
                        drawLine(Color.Red, Offset(x.toFloat() * 0.01f, 0f), Offset(x.toFloat() * 0.01f, size.height), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f)))
                    }
                    rec.axesY.forEach { y ->
                        drawLine(Color.Red, Offset(0f, y.toFloat() * 0.01f), Offset(size.width, y.toFloat() * 0.01f), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f)))
                    }
                }
                AppText(stringResource(R.string.site_axes_map_preview), modifier = Modifier.align(Alignment.Center), color = Color.Gray, fontSize = 10.sp)
            }
        }
    }
}

/**
 * The three fields this page designs on, read once.
 *
 * A blank field used to become 20 m of frontage, 30 m of depth and 200 kPa of soil, and the page then drew a site
 * nobody entered and exported it as a DXF. Nothing here supplies a number: if a field does not read, the page says
 * which one and runs nothing. The seeds the fields start with ("20", "30", "200") stay - an engineer can see those and
 * change them - but the moment the number is read it is the field's or it is nothing.
 */
private data class PlotInputs(val widthM: Double, val lengthM: Double, val soilKpa: Double)

private fun readPlotInputs(widthText: String, lengthText: String, soilText: String): PlotInputs? {
    val width = FieldNumber.orNull(widthText) ?: return null
    val length = FieldNumber.orNull(lengthText) ?: return null
    val soil = FieldNumber.orNull(soilText) ?: return null
    return PlotInputs(width, length, soil)
}

/** Which field stopped the page, in the app's language, so the reader knows what to fill in. */
private fun plotInputsMissingMessage(widthText: String, lengthText: String, soilText: String): String {
    val field = when {
        FieldNumber.orNull(widthText) == null -> LocaleHelper.text("عرض قطعة الأرض", "plot width")
        FieldNumber.orNull(lengthText) == null -> LocaleHelper.text("طول قطعة الأرض", "plot length")
        else -> LocaleHelper.text("قدرة تحمل التربة", "soil bearing capacity")
    }
    return LocaleHelper.text(
        "أدخل $field: الصفحة لا تُصمّم ولا تُصدّر على قيمة لم تُدخل",
        "Enter the $field: this page designs and exports nothing on a value that was not entered"
    )
}
