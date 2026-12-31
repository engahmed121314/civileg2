package com.civileg.app.ui.compose.screens

import android.content.Context
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.theme.AppFontSize
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.domain.calculations.aci.SteelFlexuralResult
import com.civileg.app.domain.calculations.ecp.BoltDesignResult
import com.civileg.app.domain.calculations.ecp.BlockShearResult
import com.civileg.app.domain.calculations.ecp.EcpWeldJoint
import com.civileg.app.domain.calculations.ecp.EcpFilletWeld
import com.civileg.app.domain.calculations.ecp.SteelConnectionDesign
import com.civileg.app.domain.calculations.ecp.SteelBasePlateDesign
import com.civileg.app.domain.calculations.steel.SteelCodeEdition
import com.civileg.app.domain.calculations.ecp.WeldDesignResult
import com.civileg.app.domain.entities.*
import com.civileg.app.ui.compose.components.PremiumDesignSystem
import com.civileg.app.ui.compose.components.PremiumSectionHeader
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.EngineWarningsCard
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen as AppInteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalSteelDrawing
import com.civileg.app.ui.compose.components.drawings.ProfessionalWarehouseDrawing
import com.civileg.app.domain.calculations.steel.SteelNoteArabic
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.ConnectionReportNotes
import com.civileg.app.utils.captureToAndroidBitmap
import com.civileg.app.viewmodel.SteelViewModel
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.utils.ColorTemplate
import java.io.File
import java.util.*
import kotlin.math.*
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.utils.LocaleHelper

/**
 * The three chips on this page name the steel editions the page computes, from the one function the steel reports
 * read, so a chip and the report behind it cannot say two different things. Index-aligned with DesignCode.entries.
 */
private val steelCodeChipLabels: List<String> = DesignCode.entries.map { SteelCodeEdition.of(it) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelDesignScreen(
    viewModel: SteelViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val result by viewModel.result.observeAsState()
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    val warehouseResult by viewModel.warehouseResult.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.steel_warehouse_tab),
        stringResource(R.string.steel_sections_tab),
        stringResource(R.string.steel_connections_tab),
        stringResource(R.string.steel_baseplate_tab),
        stringResource(R.string.steel_structure_tab)
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.home_steel), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    Box {
                        var showMenu by remember { mutableStateOf(false) }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.steel_drawing_menu))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { AppText(stringResource(R.string.reset)) },
                                onClick = { showMenu = false; viewModel.resetResult() },
                                leadingIcon = { Icon(Icons.Default.Refresh, null) }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = { AppText(title) }
                    )
                }
            }

            when (selectedTabIndex) {
                0 -> SteelWarehouseTab(viewModel, warehouseResult, isLoading)
                1 -> SteelSectionTab(viewModel, result, isLoading)
                2 -> ConnectionDesignTab(viewModel)
                3 -> BasePlateDesignTab(viewModel)
                4 -> SteelStructureAndBOMTab(viewModel, warehouseResult, isLoading)
            }


        }
    }

    if (isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.padding(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(48.dp),
                        strokeWidth = 4.dp,
                        color = Color(0xFF1565C0)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    AppText(
                        stringResource(R.string.steel_calculating),
                        fontSize = AppFontSize.Body,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SteelWarehouseTab(viewModel: SteelViewModel, result: SteelWarehouseAnalysisResult?, isLoading: Boolean) {
    val context = LocalContext.current
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val warehouseListState = rememberLazyListState()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt().coerceAtLeast(800)
    val screenHeightPx = (config.screenHeightDp * density.density).toInt().coerceAtLeast(600)
    var span by rememberSaveable { mutableStateOf("20.0") }
    var spacing by rememberSaveable { mutableStateOf("6.0") }
    var eaveHeight by rememberSaveable { mutableStateOf("6.0") }
    var totalLength by rememberSaveable { mutableStateOf("60.0") }
    var roofSlope by rememberSaveable { mutableStateOf("10") }
    // One default each, read from the entity: this screen used to open at 0.25/0.60 while SteelWarehouseInputs
    // defaulted to 0.2/0.5, so the same "default hangar" was two different structures.
    var deadLoad by rememberSaveable { mutableStateOf(SteelWarehouseInputs.DEFAULT_DEAD_LOAD_KN_M2.toString()) }
    var claddingWeight by rememberSaveable { mutableStateOf(SteelWarehouseInputs.DEFAULT_CLADDING_WEIGHT_KN_M2.toString()) }
    var liveLoad by rememberSaveable { mutableStateOf(SteelWarehouseInputs.DEFAULT_LIVE_LOAD_KN_M2.toString()) }
    var windSpeed by rememberSaveable { mutableStateOf("") } // no default: entered only, not used by any calculation
    var columnPick by rememberSaveable { mutableStateOf("") }
    var purlinPick by rememberSaveable { mutableStateOf("") }
    var bracePick by rememberSaveable { mutableStateOf("") }
    var soilBearing by rememberSaveable { mutableStateOf("") }
    var bracedBaysText by rememberSaveable { mutableStateOf("") }
    var bracingLoad by rememberSaveable { mutableStateOf("") }
    var braceFy by rememberSaveable { mutableStateOf("") }
    var braceFu by rememberSaveable { mutableStateOf("") }
    var braceAe by rememberSaveable { mutableStateOf("") }
    var numberOfStories by rememberSaveable { mutableIntStateOf(1) }
    var selectedCode by rememberSaveable { mutableStateOf(defaultDesignCode()) }

    LazyColumn(
        state = warehouseListState,
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_warehouse_inputs), R.drawable.ic_frame) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesignCodeSelectorRow(
                        selectedCode = selectedCode,
                        onCodeSelected = { selectedCode = it },
                        labels = steelCodeChipLabels
                    )
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(span, stringResource(R.string.steel_span_m), { span = it }, Modifier.weight(1f))
                        SteelInputField(spacing, stringResource(R.string.steel_spacing_m), { spacing = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(eaveHeight, stringResource(R.string.steel_height_m), { eaveHeight = it }, Modifier.weight(1f))
                        SteelInputField(totalLength, stringResource(R.string.steel_length_m), { totalLength = it }, Modifier.weight(1f))
                    }
                    
                    Spacer(Modifier.height(4.dp))
                    AppText(stringResource(R.string.steel_hangar_floors_config), fontWeight = FontWeight.SemiBold, fontSize = AppFontSize.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = numberOfStories == 1,
                            onClick = { numberOfStories = 1 },
                            label = { AppText(stringResource(R.string.steel_1_floor_standard_hangar)) }
                        )
                        FilterChip(
                            selected = numberOfStories == 2,
                            onClick = { numberOfStories = 2 },
                            label = { AppText(stringResource(R.string.steel_2_floors_mezzanine)) }
                        )
                    }
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.steel_loads_header), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(deadLoad, stringResource(R.string.steel_dl_knm2), { deadLoad = it }, Modifier.weight(1f))
                        SteelInputField(liveLoad, stringResource(R.string.steel_ll_knm2), { liveLoad = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(claddingWeight, "Cladding (kN/m²)", { claddingWeight = it }, Modifier.weight(1f))
                        SteelInputField(windSpeed, stringResource(R.string.steel_wind_kmh), { windSpeed = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(roofSlope, stringResource(R.string.steel_roof_slope_deg), { roofSlope = it }, Modifier.weight(1f))
                    }
                    AppText(stringResource(R.string.steel_members_caveat), fontSize = AppFontSize.Caption)
                    AppText(stringResource(R.string.steel_dead_load_caveat), fontSize = AppFontSize.Caption)
                    WarehouseSectionPicker(stringResource(R.string.steel_column_section_pick), columnPick, listOf(com.civileg.app.utils.SteelTables.heaSections, com.civileg.app.utils.SteelTables.hebSections).flatten().map { it.name }) { columnPick = it }
                    WarehouseSectionPicker(stringResource(R.string.steel_purlin_section_pick), purlinPick, com.civileg.app.utils.SteelTables.upnSections.map { it.name }) { purlinPick = it }
                    WarehouseSectionPicker(stringResource(R.string.steel_brace_section_pick), bracePick, com.civileg.app.utils.SteelTables.angleSections.map { it.name }) { bracePick = it }
                    SteelInputField(soilBearing, stringResource(R.string.steel_soil_bearing), { soilBearing = it }, Modifier.fillMaxWidth())
                    SteelInputField(bracedBaysText, stringResource(R.string.steel_braced_bays), { bracedBaysText = it }, Modifier.fillMaxWidth())
                    SteelInputField(bracingLoad, stringResource(R.string.steel_brace_lateral_load), { bracingLoad = it }, Modifier.fillMaxWidth())
                    if (selectedCode == DesignCode.ACI || selectedCode == DesignCode.ECP) {
                        SteelInputField(braceFy, stringResource(R.string.steel_brace_fy), { braceFy = it }, Modifier.fillMaxWidth())
                        SteelInputField(braceFu, stringResource(R.string.steel_brace_fu), { braceFu = it }, Modifier.fillMaxWidth())
                        SteelInputField(braceAe, stringResource(R.string.steel_brace_ae), { braceAe = it }, Modifier.fillMaxWidth())
                    } else {
                        // The brace tension check runs on ECP 205 and on AISC 360 only. Under the third selection the
                        // engine has no sourced steel code text, so Fy, Fu and Ae are not taken and the brace is not
                        // issued; the fields are absent and this line says why, rather than vanishing silently.
                        AppText(
                            stringResource(R.string.steel_brace_sbc_not_checked),
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            // One parse feeds the message above the button and the button itself. The two used to be separate: this
            // line trimmed each field and the handler did not, so a field with a stray space satisfied the check,
            // enabled the button, and then made the tap return with nothing said.
            val warehouseFields = parseWarehouseFields(
                span = span, spacing = spacing, eaveHeight = eaveHeight, totalLength = totalLength,
                roofSlope = roofSlope, deadLoad = deadLoad, claddingWeight = claddingWeight,
                liveLoad = liveLoad, windSpeed = windSpeed, soilBearing = soilBearing
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (warehouseFields == null) {
                    AppText(
                        text = stringResource(R.string.input_invalid_numbers),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = AppFontSize.Small
                    )
                }
                AppButton(
                    label = stringResource(R.string.steel_design_warehouse),
                    onClick = {
                        val f = warehouseFields
                        if (f == null) {
                            // A tap that cannot calculate is answered rather than ignored: the message above says
                            // what is wrong and this brings the fields back on screen. The button used to be
                            // disabled, which said nothing at all.
                            scope.launch { warehouseListState.animateScrollToItem(0) }
                            return@AppButton
                        }
                        val ridgeH = f.eaveHeight + (f.span / 2.0 * tan(Math.toRadians(f.roofSlopeDeg)))

                        val inputs = SteelWarehouseInputs(
                            span = f.span,
                            length = f.totalLength,
                            eaveHeight = f.eaveHeight,
                            ridgeHeight = ridgeH,
                            baySpacing = f.baySpacing,
                            slope = tan(Math.toRadians(f.roofSlopeDeg)),
                            code = selectedCode,
                            deadLoad = f.deadLoad,
                            claddingWeight = f.claddingWeight,
                            liveLoad = f.liveLoad,
                            windSpeedKmh = windSpeed.trim().toDoubleOrNull(), // entered only; wind is not designed
                            overrideColumnSection = warehouseSection(columnPick, listOf(com.civileg.app.utils.SteelTables.heaSections, com.civileg.app.utils.SteelTables.hebSections).flatten(), 0),
                            overridePurlinSection = warehouseSection(purlinPick, com.civileg.app.utils.SteelTables.upnSections, 1),
                            overrideBraceSection = warehouseSection(bracePick, com.civileg.app.utils.SteelTables.angleSections, 2),
                            numberOfStories = numberOfStories,
                            allowableSoilBearingKnM2 = soilBearing.trim().toDoubleOrNull(),
                            bracedBays = bracedBaysText.trim().takeIf { it.isNotEmpty() }
                                ?.split(",", " ")?.filter { it.isNotBlank() }?.map { it.trim().toIntOrNull() ?: 0 },
                            bracingLateralLoadKn = bracingLoad.trim().toDoubleOrNull(),
                            braceFyMpa = braceFy.trim().toDoubleOrNull(),
                            braceFuMpa = braceFu.trim().toDoubleOrNull(),
                            braceNetAreaMm2 = braceAe.trim().toDoubleOrNull()
                        )
                        viewModel.calculateWarehouse(inputs)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading
                )
            }
        }

        result?.let { res ->
            // The result's own node, for the artifact case: the only export tag this page has is inside a
            // dialog a result row opens, which is not a node that says a design ran.
            item { Box(Modifier.testTag("steel_result_summary")) { WarehouseResultSummary(res) } }
            
            item {
                // The pie used fixed 60/25/15 shares and the cost used invented rates: both removed.
                AppText(stringResource(R.string.steel_cost_not_issued), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }

            // Calculation Trace (Detailed for English Report)
            if (res.calculationTrace.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            AppText(stringResource(R.string.steel_engineering_calc_trace), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = AppFontSize.Small)
                            Spacer(Modifier.height(8.dp))
                            res.calculationTrace.forEach { step ->
                                AppTextBlock("• $step", fontSize = AppFontSize.Caption, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }
            }

            item {
                var showExportDialog by remember { mutableStateOf(false) }
                var clientName by remember { mutableStateOf("") }
                var projectName by remember { mutableStateOf("") }

                if (showExportDialog) {
                    AlertDialog(
                        onDismissRequest = { showExportDialog = false },
                        title = { AppText(stringResource(R.string.steel_export_pro_pdf_dialog)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = projectName, onValueChange = { projectName = it }, label = { AppText(stringResource(R.string.steel_project_name_label)) }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = clientName, onValueChange = { clientName = it }, label = { AppText(stringResource(R.string.steel_client_name_label)) }, modifier = Modifier.fillMaxWidth())
                                AppText(stringResource(R.string.steel_report_english_note), fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.secondary)
                            }
                        },
                        confirmButton = {
                            AppButton(
                                label = stringResource(R.string.steel_export_now),
                                testTag = "steel_export_pdf_warehouse_now",
                                onClick = {
                                    showExportDialog = false
                                    scope.launch {
                                        val captureBitmap = try {
                                            pdfCaptureLayer.captureToAndroidBitmap()
                                        } catch (_: Exception) { null }
                                        viewModel.pendingDrawingBitmap = captureBitmap
                                        viewModel.exportWarehouseProToPdf(context, clientName, projectName) { }
                                    }
                                },
                                fillMaxWidth = false
                            )
                        },
                        dismissButton = {
                            AppButton(
                                label = stringResource(R.string.cancel),
                                onClick = { showExportDialog = false },
                                style = AppButtonStyle.Text,
                                fillMaxWidth = false
                            )
                        }
                    )
                }

                AppButton(
                    label = stringResource(R.string.steel_generate_english_pdf),
                    testTag = "steel_export_pdf_warehouse",
                    onClick = { showExportDialog = true },
                    icon = Icons.Default.PictureAsPdf,
                    modifier = Modifier.fillMaxWidth(),
                    containerOverride = MaterialTheme.colorScheme.tertiary,
                    contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                )
            }

            // A shed drawn on a span the page does not hold is a dimension nobody typed: 20 m was the default here and
            // it looks deliberate on a drawing. Nothing is drawn until the geometry the drawing is measured from reads.
            val drawnInputs = lastWarehouseInputs(span, spacing, eaveHeight, totalLength, roofSlope, deadLoad, claddingWeight, liveLoad, windSpeed, numberOfStories, selectedCode)
            if (drawnInputs != null) {
                item { StructuralAnalysisVisualizer(drawnInputs, res) }
                item { SteelWarehouseVisualizer(drawnInputs, res, pdfCaptureLayer, screenWidthPx, screenHeightPx) }
            }
        }
    }
}

/**
 * The inputs the warehouse drawings are measured from, or null when the page does not hold them.
 *
 * Every dimension here is read back off a drawing, so a default is a fabricated dimension: the span used to fall
 * back to 20 m, the length to 60, the height to 6, the bay spacing to 6 and the slope to 10 degrees, and a blank
 * form drew a building nobody entered. The loads keep their documented class defaults; the geometry does not get one.
 */
private fun lastWarehouseInputs(
    span: String, spacing: String, height: String, length: String, slope: String,
    dl: String, clad: String, ll: String, ws: String, stories: Int = 1,
    code: DesignCode = DesignCode.ECP
): SteelWarehouseInputs? {
    val s = span.toDoubleOrNull() ?: return null
    val l = length.toDoubleOrNull() ?: return null
    val h = height.toDoubleOrNull() ?: return null
    val sp = spacing.toDoubleOrNull() ?: return null
    val sl = slope.toDoubleOrNull() ?: return null
    val ridgeH = h + (s / 2.0 * tan(Math.toRadians(sl)))
    
    return SteelWarehouseInputs(
        span = s,
        length = l,
        eaveHeight = h,
        ridgeHeight = ridgeH,
        baySpacing = sp,
        slope = tan(Math.toRadians(sl)),
        code = code,
        deadLoad = dl.toDoubleOrNull() ?: SteelWarehouseInputs.DEFAULT_DEAD_LOAD_KN_M2,
        claddingWeight = clad.toDoubleOrNull() ?: SteelWarehouseInputs.DEFAULT_CLADDING_WEIGHT_KN_M2,
        liveLoad = ll.toDoubleOrNull() ?: SteelWarehouseInputs.DEFAULT_LIVE_LOAD_KN_M2,
        windSpeedKmh = ws.toDoubleOrNull(),
        numberOfStories = stories
    )
}

@Composable
fun WarehouseResultSummary(res: SteelWarehouseAnalysisResult) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.steel_design_summary), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            ResultRow(stringResource(R.string.steel_total_weight) + " (PARTIAL, APPROXIMATE: ${res.weightBasis}; plate-model areas, excludes connections, bracing and undesigned members)", "${String.format("%.1f", res.totalWeight)} Tons")
            ResultRow(stringResource(R.string.steel_weight_m2) + " " + stringResource(R.string.steel_partial), "${String.format("%.1f", res.weightPerM2)} kg/m\u00B2")
            // Sections and per-member weights actually used by the analysis (tons).
            res.materialTakeoff.forEach { (k, v) -> ResultRow(SteelNoteArabic.takeoffKey(k), "${String.format("%.2f", v)} Tons") }
            ResultRow(stringResource(R.string.steel_base_plate_row), stringResource(R.string.steel_not_computed_not_designed))
            res.footingPreliminary?.let { f ->
                if (f.issued) {
                    ResultRow(stringResource(R.string.steel_footing_plan_preliminary), "${f.squareSideMm.toInt()} x ${f.squareSideMm.toInt()} mm")
                    ResultRow(stringResource(R.string.steel_service_load_column), "${String.format("%.1f", f.serviceLoadPerColumnKn)} kN")
                    AppText(stringResource(R.string.steel_gravity_only), fontSize = AppFontSize.Caption)
                } else ResultRow(stringResource(R.string.steel_footing_plan), f.reason?.let { SteelNoteArabic.note(it) } ?: stringResource(R.string.steel_not_issued))
            }
            res.bracing?.let { br ->
                if (br.issued) {
                    // The steel reference is the edition the bracing engine actually ran on, read from the one shared string.
                    AppText(
                        when {
                            res.resultsByCode == DesignCode.ACI.displayName -> stringResource(R.string.steel_bracing_edition_aci, res.resultsByCode, SteelCodeEdition.of(DesignCode.ACI))
                            res.resultsByCode == DesignCode.ECP.displayName -> stringResource(R.string.steel_bracing_edition_ecp, res.resultsByCode, SteelCodeEdition.of(DesignCode.ECP))
                            else -> stringResource(R.string.steel_bracing_edition_none, res.resultsByCode)
                        },
                        fontSize = AppFontSize.Caption
                    )
                    ResultRow(stringResource(R.string.steel_bracing_label, br.bracedBays.joinToString(",") + (if (br.usedDefaultBays) ", default" else "")), "${br.sectionName}, ${br.braceCount} diagonals")
                    ResultRow(stringResource(R.string.steel_brace_length_angle), "${String.format("%.2f", br.lengthM)} m / ${String.format("%.1f", br.angleDeg)} deg")
                    ResultRow(stringResource(R.string.steel_bracing_weight_geometry), "${String.format("%.0f", br.totalWeightKg)} kg")
                    br.tensionCheck?.let { ResultRow(stringResource(if (res.resultsByCode == DesignCode.ACI.displayName) R.string.steel_tension_check_aci else R.string.steel_tension_check_ecp), "${SteelNoteArabic.verdict(it)} (N / phi Pn = ${String.format(java.util.Locale.US, "%.3f", br.tensionUtilisation ?: 0.0)})") }
                    br.slendernessCheck?.let { ResultRow(stringResource(R.string.steel_slenderness_vs_300), SteelNoteArabic.verdict(it)) }
                    ResultRow(stringResource(R.string.steel_brace_force_tension_only), br.braceForceKn?.let { "${String.format("%.1f", it)} kN" } ?: stringResource(R.string.steel_not_computed_enter_h))
                    br.lines.forEach { AppTextBlock(it, fontSize = AppFontSize.Caption) }
                    val bmp = remember(br) { com.civileg.app.shared.reporting.PdfDrawingGenerator.generateBracingDrawing(br) }
                    androidx.compose.foundation.Image(bmp.asImageBitmap(), contentDescription = stringResource(R.string.steel_bracing_elevation), modifier = Modifier.fillMaxWidth())
                } else {
                    ResultRow(stringResource(R.string.steel_x_bracing), br.reason?.let { SteelNoteArabic.note(it) } ?: stringResource(R.string.steel_not_issued))
                    br.lines.forEach { AppTextBlock(it, fontSize = AppFontSize.Caption) }
                }
            }
            if (res.mainFrame.floorBeamSection != null) {
                ResultRow(stringResource(R.string.steel_intermediate_floor_beam), res.mainFrame.floorBeamSection.sectionName)
                ResultRow(stringResource(R.string.steel_floor_beam_moment), "${String.format("%.1f", res.mainFrame.floorBeamMaxMoment)} kN.m")
            }
            // One verdict. A failing check outranks everything; a pass is only PRELIMINARY while anything is not designed.
            ResultRow(stringResource(R.string.steel_status), if (!res.safetyStatus) stringResource(R.string.steel_status_unsafe) else stringResource(R.string.steel_verdict_preliminary))
            if (res.notDesigned.isNotEmpty()) {
                AppText(stringResource(R.string.steel_not_designed_heading), fontSize = AppFontSize.Caption, fontWeight = FontWeight.Bold)
                res.notDesigned.forEach { AppText("- ${SteelNoteArabic.note(it)}", fontSize = AppFontSize.Caption) }
            }
            ResultRow(stringResource(R.string.steel_max_moment), "${String.format("%.1f", res.mainFrame.maxMoment)} kN.m")
            ResultRow(stringResource(R.string.steel_max_shear), "${String.format("%.1f", res.mainFrame.maxShear)} kN")
            ResultRow(stringResource(R.string.steel_max_axial), "${String.format("%.1f", res.mainFrame.maxAxial)} kN")
            ResultRow(
                stringResource(R.string.steel_deflection),
                "${String.format("%.1f", res.mainFrame.maxDeflection)} / ${String.format("%.0f", res.mainFrame.allowableDeflection)} mm"
            )
            if (res.mainFrame.utilizationMoment > 0.0 || res.mainFrame.utilizationShear > 0.0 || res.mainFrame.utilizationAxial > 0.0) {
                Spacer(Modifier.height(4.dp))
                UtilizationBar(stringResource(R.string.steel_max_moment), res.mainFrame.utilizationMoment)
                UtilizationBar(stringResource(R.string.steel_max_shear), res.mainFrame.utilizationShear)
                if (res.mainFrame.columnSection != null) UtilizationBar(stringResource(R.string.steel_max_axial), res.mainFrame.utilizationAxial)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StructuralAnalysisVisualizer(inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult) {
    var selectedView by remember { mutableIntStateOf(0) } // 0: Moments, 1: Shear, 2: Deflection
    
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        AppText(stringResource(R.string.steel_structural_analysis), fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = selectedView == 0, onClick = { selectedView = 0 }, label = { AppText("BMD", role = AppTextRole.Caption) })
            FilterChip(selected = selectedView == 1, onClick = { selectedView = 1 }, label = { AppText("SFD", role = AppTextRole.Caption) })
            FilterChip(selected = selectedView == 2, onClick = { selectedView = 2 }, label = { AppText(stringResource(R.string.steel_deflection_label), role = AppTextRole.Caption) })
        }
        
        Card(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val w = size.width
                val h = size.height
                val pad = 40f
                val frameW = w - 2 * pad
                val frameH = h - 2 * pad
                
                val colH = frameH * 0.7f
                val apexH = frameH * 0.9f
                
                val p1 = Offset(pad, h - pad)
                val p2 = Offset(pad, h - pad - colH)
                val p3 = Offset(pad + frameW / 2, h - pad - apexH)
                val p4 = Offset(pad + frameW, h - pad - colH)
                val p5 = Offset(pad + frameW, h - pad)
                
                val path = Path().apply {
                    moveTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); lineTo(p4.x, p4.y); lineTo(p5.x, p5.y)
                }
                drawPath(path, Color.Gray, style = Stroke(2f))
                
                val diagColor = when(selectedView) {
                    0 -> Color(0xFFE91E63)
                    1 -> Color(0xFF2196F3)
                    else -> Color(0xFF4CAF50)
                }
                
                when(selectedView) {
                    0 -> { // BMD
                        val bmdPath = Path().apply {
                            moveTo(p1.x, p1.y)
                            lineTo(p2.x - 20f, p2.y)
                            lineTo(p3.x, p3.y + 30f)
                            lineTo(p4.x + 20f, p4.y)
                            lineTo(p5.x, p5.y)
                        }
                        drawPath(bmdPath, diagColor.copy(alpha = 0.3f))
                        drawPath(bmdPath, diagColor, style = Stroke(2f))
                    }
                    1 -> { // SFD
                        drawLine(diagColor, p1, Offset(p1.x + 15f, p1.y), 2f)
                        drawLine(diagColor, Offset(p2.x + 15f, p2.y), Offset(p2.x - 15f, p2.y), 2f)
                    }
                    2 -> { // Deflection
                        val defPath = Path().apply {
                            moveTo(p1.x, p1.y)
                            quadraticTo(p2.x + 10f, p2.y, p3.x, p3.y + 5f)
                            quadraticTo(p4.x - 10f, p4.y, p5.x, p5.y)
                        }
                        drawPath(defPath, diagColor, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
                    }
                }
            }
        }
    }
}

@Composable
fun SummaryLine(label: String, value: String, isPrimary: Boolean = false) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = if (isPrimary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium)
        AppText(value, fontWeight = FontWeight.Bold, color = if (isPrimary) MaterialTheme.colorScheme.primary else Color.Unspecified)
    }
}
}

@Composable
fun AnalysisDetailCard(res: MainFrameResult) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(1.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.steel_frame_analysis_results_label), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body)
            Spacer(Modifier.height(4.dp))
            ResultRow(stringResource(R.string.steel_max_moment), "${String.format("%.1f", res.maxMoment)} kN.m")
            ResultRow(stringResource(R.string.steel_max_shear), "${String.format("%.1f", res.maxShear)} kN")
            ResultRow(stringResource(R.string.steel_max_deflection), "${String.format("%.1f", res.maxDeflection)} mm")
        }
    }
}

@Composable
fun SteelWarehouseVisualizer(
    inputs: SteelWarehouseInputs,
    result: SteelWarehouseAnalysisResult,
    captureLayer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    captureWidthPx: Int,
    captureHeightPx: Int
) {
    var viewMode by remember { mutableIntStateOf(0) } // 0: Front, 1: Plan, 2: Side, 3: 3D
    val viewModes = listOf(stringResource(R.string.steel_view_front_elevation), stringResource(R.string.steel_view_plan), stringResource(R.string.steel_view_side_elevation), stringResource(R.string.steel_view_3d_perspective))
    
    Column(modifier = Modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_detailed_design_drawings), fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
        
        ScrollableTabRow(selectedTabIndex = viewMode, edgePadding = 0.dp, containerColor = Color.Transparent) {
            viewModes.forEachIndexed { index, title ->
                Tab(selected = viewMode == index, onClick = { viewMode = index }, text = { AppText(title, fontSize = AppFontSize.Tiny, role = AppTextRole.Caption) })
            }
        }
        
        Card(
            modifier = Modifier.fillMaxWidth().height(350.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2C))
        ) {
            ProfessionalWarehouseDrawing(
                inputs = inputs,
                result = result,
                viewMode = viewMode,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Invisible duplicate at full opacity, so the PDF embeds exactly the view that is
        // currently on screen (Front / Plan / Side / 3D) instead of a separate renderer.
        ComposeDrawingCaptureUtil.DrawingCaptureArea(
            captureLayer = captureLayer,
            widthPx = captureWidthPx,
            heightPx = captureHeightPx
        ) {
            Box(modifier = Modifier.background(Color(0xFF1E1E2C))) {
                ProfessionalWarehouseDrawing(
                    inputs = inputs,
                    result = result,
                    viewMode = viewMode,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun SectionResultCard(title: String, section: SteelSectionType) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            AppText(stringResource(R.string.steel_section_format, section.sectionName), fontSize = AppFontSize.Medium)
            AppText(stringResource(R.string.steel_weight_format, section.weight), fontSize = AppFontSize.Small, color = Color.Gray)
        }
    }
}

/** Section picker; empty = none entered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WarehouseSectionPicker(label: String, selected: String, names: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val noneLabel = stringResource(R.string.steel_none)
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = selected.ifEmpty { noneLabel }, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(noneLabel) }, onClick = { onSelect(""); open = false })
            names.forEach { n -> DropdownMenuItem(text = { Text(n) }, onClick = { onSelect(n); open = false }) }
        }
    }
}

/** Builds the section model from the printed table row. kind 0 = wide flange (I), 1 = channel, 2 = angle (legs = depth x width, thickness = tw). */
private fun warehouseSection(name: String, table: List<com.civileg.app.utils.SteelTables.SectionProperties>, kind: Int): SteelSectionType? {
    val sp = table.firstOrNull { it.name == name } ?: return null
    return when (kind) {
        1 -> SteelSectionType.CSection(h = sp.depth, bf = sp.width, tf = sp.tf, tw = sp.tw, grade = SteelGrade.ST37, customName = sp.name)
        2 -> SteelSectionType.LSection(legA = sp.depth, legB = sp.width, thickness = sp.tw, grade = SteelGrade.ST37, customName = sp.name)
        else -> SteelSectionType.ISection(h = sp.depth, bf = sp.width, tf = sp.tf, tw = sp.tw, grade = SteelGrade.ST37, customName = sp.name)
    }
}

@Composable
fun SecondaryMembersCard(res: SecondaryMembersResult) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.steel_secondary_members), fontWeight = FontWeight.Bold)
            AppText(res.purlinSection?.let { stringResource(R.string.steel_purlins_format, it.sectionName) + " " + stringResource(R.string.steel_entered_not_checked) } ?: "Purlins: not designed (no section entered)", fontSize = AppFontSize.Medium)
        }
    }
}

@Composable
fun ConnectionDetailCard(detail: SteelConnectionDetail) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.steel_connection_name_format, detail.name), fontWeight = FontWeight.Bold)
            AppText(stringResource(R.string.steel_capacity_demand_format, detail.capacity, detail.demand), fontSize = AppFontSize.Small)
        }
    }
}

@Composable
fun RecommendationsCard(items: List<String>) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.2f))) {
        Column(modifier = Modifier.padding(12.dp)) {
            AppText(stringResource(R.string.steel_recommendations), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
            items.forEach { item ->
                AppTextBlock("• ${SteelNoteArabic.note(item) ?: item}", fontSize = AppFontSize.Small, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SteelSectionTab(viewModel: SteelViewModel, result: SteelMemberResult?, isLoading: Boolean) {
    val context = LocalContext.current
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    var selectedCategory by rememberSaveable { mutableStateOf("IPE (European I-Beams)") }
    var selectedSection by remember { mutableStateOf<SteelSectionType?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedCategory by remember { mutableStateOf(false) }
    var expandedSection by remember { mutableStateOf(false) }

    var axialLoad by rememberSaveable { mutableStateOf("500") }
    var moment by rememberSaveable { mutableStateOf("100") }
    var shear by rememberSaveable { mutableStateOf("50") }
    var length by rememberSaveable { mutableStateOf("3") }
    var selectedMemberType by rememberSaveable { mutableStateOf(SteelMemberType.COLUMN) }
    // The connection at the member end, as this page offers it. NOT KNOWN is the first choice and the page opens on it,
    // so the refusal a tensile member already gets is the state the page starts in: nothing is assumed for the user.
    var connectionChoice by rememberSaveable { mutableIntStateOf(STEEL_CONNECTION_NOT_KNOWN) }
    var expandedConnection by remember { mutableStateOf(false) }
    var selectedCode by rememberSaveable { mutableStateOf(defaultDesignCode()) }

    val searchResults by viewModel.searchResults.observeAsState(emptyList())
    val library = viewModel.sectionLibrary
    val categories = library.keys.toList()

    // SBC 306 prints no grade table: 1.3.1.1 permits steel conforming to the ASTM specifications it lists and the print
    // carries neither that list nor a grade table, so the engine holds no strength for the ECP 205 grades under it and
    // they are not offered. The engine refuses them too; the list stops the choice before it is made.
    val sbcRefuses = { g: SteelGrade ->
        com.civileg.app.domain.calculations.sbc.SBCSteelDesignEngine.ecpGradeRefusal(g) != null
    }
    val steelGrades = if (selectedCode == DesignCode.SBC) SteelGrade.entries.filterNot(sbcRefuses) else SteelGrade.entries
    var selectedGrade by rememberSaveable { mutableStateOf(SteelGrade.ST37) }
    // A code change can leave an ECP grade selected that the list no longer shows, so what is shown and used falls back.
    val effectiveGrade = if (selectedCode == DesignCode.SBC && sbcRefuses(selectedGrade)) SteelGrade.A36 else selectedGrade
    var expandedGrade by remember { mutableStateOf(false) }
    val isExporting by viewModel.isExporting.observeAsState(false)

    // PDF drawing capture: the export embeds the view that is on screen right now.
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val captureScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt().coerceAtLeast(800)
    val screenHeightPx = (config.screenHeightDp * density.density).toInt().coerceAtLeast(600)
    // Hoisted out of the drawing item so the invisible capture area (below the list) can
    // render the same tab the user has selected.
    var selectedViewMode by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.sectionSpacing)
    ) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_section_dictionary), R.drawable.ic_steel) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Stacked full-width: side by side the code chips were squeezed to one letter per line in Arabic.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesignCodeSelectorRow(
                            selectedCode = selectedCode,
                            onCodeSelected = { selectedCode = it },
                            modifier = Modifier.fillMaxWidth(),
                            labels = steelCodeChipLabels
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AppText(stringResource(R.string.steel_grade_label), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small)
                            ExposedDropdownMenuBox(
                                expanded = expandedGrade,
                                onExpandedChange = { expandedGrade = !expandedGrade }
                            ) {
                                OutlinedTextField(
                                    value = effectiveGrade.displayName,
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedGrade) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                    shape = RoundedCornerShape(12.dp),
                                    textStyle = MaterialTheme.typography.bodySmall
                                )
                                ExposedDropdownMenu(
                                    expanded = expandedGrade,
                                    onDismissRequest = { expandedGrade = false }
                                ) {
                                    steelGrades.forEach { grade ->
                                        DropdownMenuItem(
                                            text = { AppText(grade.displayName) },
                                            onClick = { selectedGrade = grade; expandedGrade = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { 
                    searchQuery = it
                    viewModel.searchSections(it)
                },
                label = { AppText(stringResource(R.string.steel_search_hint)) },
                placeholder = { AppText(stringResource(R.string.steel_section_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = ""; viewModel.searchSections("") }) {
                            Icon(Icons.Default.Close, contentDescription = null)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
        }

        if (searchQuery.isNotEmpty()) {
            item {
                AppText(stringResource(R.string.steel_search_results, searchResults.size), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body)
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    searchResults.take(8).forEach { section ->
                        Surface(
                            onClick = { 
                                searchQuery = ""
                                viewModel.searchSections("")
                                categories.find { cat -> library[cat]?.any { s -> s.sectionName == section.sectionName } == true }?.let { cat ->
                                    selectedCategory = cat
                                    selectedSection = section
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Architecture, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                AppText(section.sectionName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }
        }
        
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    AppText(stringResource(R.string.steel_section_category), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small)
                    ExposedDropdownMenuBox(
                        expanded = expandedCategory,
                        onExpandedChange = { expandedCategory = !expandedCategory }
                    ) {
                        OutlinedTextField(
                            value = selectedCategory,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCategory) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedCategory,
                            onDismissRequest = { expandedCategory = false }
                        ) {
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { AppText(category) },
                                    onClick = {
                                        selectedCategory = category
                                        selectedSection = library[category]?.firstOrNull()
                                        expandedCategory = false
                                    }
                                )
                            }
                        }
                    }
                }
                
                Column(modifier = Modifier.weight(1f)) {
                    AppText(stringResource(R.string.steel_selected_section), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small)
                    ExposedDropdownMenuBox(
                        expanded = expandedSection,
                        onExpandedChange = { expandedSection = !expandedSection }
                    ) {
                        OutlinedTextField(
                            value = selectedSection?.sectionName ?: stringResource(R.string.steel_select_section),
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedSection) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedSection,
                            onDismissRequest = { expandedSection = false }
                        ) {
                            library[selectedCategory]?.forEach { section ->
                                DropdownMenuItem(
                                    text = { AppText(section.sectionName) },
                                    onClick = {
                                        selectedSection = section
                                        expandedSection = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        selectedSection?.let { section ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            AppText(stringResource(R.string.steel_section_properties), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                PropertyLine("h", "${section.depth.toInt()} mm")
                                PropertyLine("b", "${section.width.toInt()} mm")
                                PropertyLine("tw", "${section.webThickness} mm")
                                PropertyLine("tf", "${section.flangeThickness} mm")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                PropertyLine(stringResource(R.string.steel_section_area), "${String.format("%.1f", section.area / 100.0)} cm\u00B2")
                                PropertyLine(stringResource(R.string.steel_section_weight), "${String.format("%.1f", section.weight)} kg/m")
                                PropertyLine("Ix", "${String.format("%.0f", section.ix / 10000.0)} cm\u2074")
                                PropertyLine("Zx", "${String.format("%.0f", section.zx / 1000.0)} cm\u00B3")
                            }
                        }
                    }
                }
            }

            item {
                Card(elevation = CardDefaults.cardElevation(2.dp)) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        AppText(
                            stringResource(R.string.steel_section_drawing),
                            fontWeight = FontWeight.Bold,
                            fontSize = AppFontSize.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        ProfessionalSteelDrawing(
                            designCode = SteelCodeEdition.of(selectedCode),
                            sectionName = section.sectionName,
                            sectionType = section.displayName,
                            depth = section.depth,
                            flangeWidth = section.width,
                            webThickness = section.webThickness,
                            flangeThickness = section.flangeThickness,
                            memberLength = (length.toDoubleOrNull() ?: 3.0) * 1000.0,
                            radius = section.rootRadius,
                            area = section.area,
                            ix = section.ix,
                            sx = section.sx,
                            zx = section.zx,
                            weightPerMeter = section.weight,
                            isColumn = selectedMemberType == SteelMemberType.COLUMN,
                            viewMode = 0,
                            modifier = Modifier.fillMaxWidth().height(320.dp)
                        )
                    }
                }
            }
        }

        item { SteelModuleSectionHeader(stringResource(R.string.steel_applied_loads), R.drawable.ic_frame) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(axialLoad, stringResource(R.string.steel_axial_pu_kn), { axialLoad = it }, Modifier.weight(1f))
                        SteelInputField(moment, stringResource(R.string.steel_moment_mu_knm), { moment = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(shear, stringResource(R.string.steel_shear_vu_kn), { shear = it }, Modifier.weight(1f))
                        SteelInputField(length, stringResource(R.string.steel_length_m_label), { length = it }, Modifier.weight(1f))
                    }
                    
                    AppText(stringResource(R.string.steel_member_type_label), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    FlowRow(modifier = Modifier.fillMaxWidth()) {
                        SteelMemberType.entries.forEach { type ->
                            FilterChip(
                                selected = selectedMemberType == type,
                                onClick = { selectedMemberType = type },
                                label = { AppText(type.name, fontSize = AppFontSize.Tiny) },
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                    }

                    AppText(stringResource(R.string.steel_conn_end_type), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    ExposedDropdownMenuBox(
                        expanded = expandedConnection,
                        onExpandedChange = { expandedConnection = !expandedConnection }
                    ) {
                        OutlinedTextField(
                            value = stringResource(steelConnectionChoiceLabel(connectionChoice)),
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedConnection) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedConnection,
                            onDismissRequest = { expandedConnection = false }
                        ) {
                            STEEL_CONNECTION_CHOICES.forEach { (choice, label) ->
                                DropdownMenuItem(
                                    text = { AppText(stringResource(label)) },
                                    onClick = { connectionChoice = choice; expandedConnection = false }
                                )
                            }
                        }
                    }
                    // What the list does not offer, said on the page rather than left to a reader to wonder about.
                    AppText(
                        stringResource(R.string.steel_conn_end_note),
                        fontSize = AppFontSize.Tiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // The welded branch reads no weld geometry and takes Ae = Ag with U = 1.0, so the one case in this
                    // patch that could read as more than it is says what it assumed, on the page.
                    if (connectionChoice == STEEL_CONNECTION_WELDED) {
                        AppText(
                            stringResource(R.string.steel_conn_welded_note),
                            fontSize = AppFontSize.Tiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            val sectionInputsValid = listOf(axialLoad, moment, shear, length).all { it.trim().toDoubleOrNull() != null } &&
                (length.trim().toDoubleOrNull() ?: 0.0) > 0.0
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!sectionInputsValid) {
                    AppText(
                        text = stringResource(R.string.input_invalid_numbers),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = AppFontSize.Small
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(
                        label = stringResource(R.string.steel_analyze_section),
                        onClick = {
                            val sec = selectedSection
                            val pu = axialLoad.trim().toDoubleOrNull()
                            val mu = moment.trim().toDoubleOrNull()
                            val vu = shear.trim().toDoubleOrNull()
                            val lb = length.trim().toDoubleOrNull()
                            if (sec != null && pu != null && mu != null && vu != null && lb != null) {
                                viewModel.calculateSteelMember(
                                    section = sec,
                                    memberType = selectedMemberType,
                                    inputs = SteelInputs(
                                        axialLoad = pu,
                                        moment = mu,
                                        shear = vu,
                                        unbracedLength = lb * 1000.0,
                                        length = lb * 1000.0,
                                        grade = effectiveGrade
                                    ),
                                    code = selectedCode,
                                    connection = steelSectionConnection(connectionChoice)
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !isLoading && selectedSection != null && sectionInputsValid,
                        loading = isLoading
                    )

                    // No report for a member the code does not cover (refusal set): the sheet would print zeros.
                    if (result != null && result?.refusal == null) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            testTag = "steel_export_pdf_section",
                            onClick = {
                                captureScope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.PictureAsPdf,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary),
                            enabled = !isExporting,
                            loading = isExporting
                        )
                    }
                }
            }
        }

        result?.let { res ->
            // No gauge for a member the code does not cover: it would show a green 0% under an "unsafe" label for something never computed.
            if (res.refusal == null) item {
                val animatedRatio by animateFloatAsState(targetValue = res.utilizationRatio.toFloat(), animationSpec = tween(1000), label = "ur")
                val urColor = when {
                    res.utilizationRatio > 1.0 -> Color.Red
                    res.utilizationRatio > 0.9 -> Color(0xFFF57C00)
                    else -> Color(0xFF2E7D32)
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = urColor.copy(alpha = 0.1f)),
                    border = BorderStroke(1.dp, urColor.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(stringResource(R.string.steel_utilization_ratio), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body)
                                Spacer(modifier = Modifier.height(4.dp))
                                AppText(
                                    if (res.isSafe) stringResource(R.string.steel_section_safe) else stringResource(R.string.steel_section_unsafe),
                                    fontWeight = FontWeight.Bold,
                                    color = if (res.isSafe) Color(0xFF2E7D32) else Color.Red,
                                    fontSize = AppFontSize.Medium
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    progress = { animatedRatio.coerceAtMost(1f) },
                                    modifier = Modifier.size(64.dp),
                                    strokeWidth = 7.dp,
                                    color = urColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                AppText(
                                    "${(res.utilizationRatio * 100).toInt()}%",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = AppFontSize.Medium,
                                    color = urColor
                                )
                            }
                        }
                        // The demand in kN was printed nowhere on this page: the checks are named and the force is the
                        // reader's own input, so the card says it instead of leaving it to be remembered. Tension is
                        // entered as a negative axial force and the design uses its magnitude, so the echo prints the
                        // magnitude and names the sense.
                        axialLoad.trim().toDoubleOrNull()?.let { pu ->
                            if (pu < 0.0) {
                                Spacer(modifier = Modifier.height(8.dp))
                                AppText(
                                    stringResource(
                                        R.string.steel_pu_demand_kn,
                                        String.format(java.util.Locale.US, "%.1f", -pu)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = AppFontSize.Small
                                )
                            }
                        }
                    }
                }
            }
            item {
                val steelNotes = ValidationNotes.of(validationReport)
                if (!steelNotes.isEmpty) ValidationWarningsCard(steelNotes)
            }

            item { SteelResultCard(res) }

            val flexRes = res.detailedResults["flexRes"] as? SteelFlexuralResult
            if (flexRes != null && flexRes.calculationTrace.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            AppText(stringResource(R.string.steel_calculation_trace), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            flexRes.calculationTrace.forEach { step ->
                                AppTextBlock("• $step", fontSize = AppFontSize.Caption, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }
            }

            // The member drawing is not called for a refused member: the guard is here, once, and the composable stays as it is.
            if (res.refusal == null) item {
                AppInteractiveDrawingScreen(
                    title = stringResource(R.string.steel_section_drawing),
                    subtitle = stringResource(R.string.steel_member_detail),
                    viewModes = listOf(
                        stringResource(R.string.steel_view_all),
                        stringResource(R.string.steel_view_longitudinal),
                        stringResource(R.string.steel_view_cross),
                        stringResource(R.string.steel_view_connections)
                    ),
                    selectedViewMode = selectedViewMode,
                    onViewModeChanged = { selectedViewMode = it },
                    drawingContent = {
                        val connParams = com.civileg.app.utils.SteelConnectionDrawing.from(res.connectionDesign)
                        // The end plate the connection design states. ConnectionDesignResult.endPlateThickness carries it
                        // with a docblock saying it is drawn as the end plate, and this line overrode it with 12.0 - so
                        // a designed 20 mm plate was drawn at 12, and an undesigned connection got a plate as well.
                        val endPlateThk = res.connectionDesign?.endPlateThickness ?: 0.0
                        val hasStiff = false

                        ProfessionalSteelDrawing(
                            designCode = SteelCodeEdition.of(selectedCode),
                            sectionName = res.sectionType.sectionName,
                            depth = res.sectionType.depth,
                            flangeWidth = res.sectionType.width,
                            webThickness = res.sectionType.webThickness,
                            flangeThickness = res.sectionType.flangeThickness,
                            memberLength = (length.toDoubleOrNull() ?: 3.0) * 1000.0,
                            isSafe = res.isSafe,
                            utilizationRatio = res.utilizationRatio,
                            viewMode = selectedViewMode,
                            modifier = Modifier.fillMaxSize(),
                            sectionType = res.sectionType.displayName,
                            radius = res.sectionType.rootRadius,
                            area = res.sectionType.area,
                            ix = res.sectionType.ix,
                            sx = res.sectionType.sx,
                            zx = res.sectionType.zx,
                            weightPerMeter = res.sectionType.weight,
                            boltDia = connParams.boltDia,
                            boltCount = connParams.boltCount,
                            boltGauge = connParams.boltGauge,
                            boltPitch = connParams.boltPitch,
                            endPlateThickness = endPlateThk,
                            hasStiffener = hasStiff,
                            weldSize = connParams.weldSize,
                            connectionNote = connParams.note,
                            isColumn = selectedMemberType == SteelMemberType.COLUMN
                        )
                    }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    // Invisible duplicate of the on-screen drawing, rendered at the selected view mode, so the
    // exported PDF shows exactly what the user is looking at. The ViewModel still falls back to
    // PdfDrawingGenerator.generateSteelDrawing when no capture is available.
    result?.takeIf { it.refusal == null }?.let { res ->
        val connParams = com.civileg.app.utils.SteelConnectionDrawing.from(res.connectionDesign)
        ComposeDrawingCaptureUtil.DrawingCaptureArea(
            captureLayer = pdfCaptureLayer,
            widthPx = screenWidthPx,
            heightPx = screenHeightPx
        ) {
            Box(modifier = Modifier.background(Color(0xFF1E1E2C))) {
                ProfessionalSteelDrawing(
                    designCode = SteelCodeEdition.of(selectedCode),
                    sectionName = res.sectionType.sectionName,
                    depth = res.sectionType.depth,
                    flangeWidth = res.sectionType.width,
                    webThickness = res.sectionType.webThickness,
                    flangeThickness = res.sectionType.flangeThickness,
                    memberLength = (length.toDoubleOrNull() ?: 3.0) * 1000.0,
                    isSafe = res.isSafe,
                    utilizationRatio = res.utilizationRatio,
                    viewMode = selectedViewMode,
                    modifier = Modifier.fillMaxSize(),
                    sectionType = res.sectionType.displayName,
                    radius = res.sectionType.rootRadius,
                    area = res.sectionType.area,
                    ix = res.sectionType.ix,
                    sx = res.sectionType.sx,
                    zx = res.sectionType.zx,
                    weightPerMeter = res.sectionType.weight,
                    boltDia = connParams.boltDia,
                    boltCount = connParams.boltCount,
                    boltGauge = connParams.boltGauge,
                    boltPitch = connParams.boltPitch,
                    // Same fixed values the on-screen drawing uses.
                    endPlateThickness = res.connectionDesign?.endPlateThickness ?: 0.0,
                    hasStiffener = false,
                    weldSize = connParams.weldSize,
                    connectionNote = connParams.note,
                    isColumn = selectedMemberType == SteelMemberType.COLUMN
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeldDesignTab(viewModel: SteelViewModel) {
    val context = LocalContext.current
    var weldSize by remember { mutableStateOf("6") }
    var weldLength by remember { mutableStateOf("200") }
    var expandedElectrode by remember { mutableStateOf(false) }
    var selectedElectrode by remember { mutableStateOf(ElectrodeType.E70XX) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var capacity by remember { mutableStateOf(0.0) }
    // The size and length the shown capacity was computed from, so the PDF cannot use later edits or defaults.
    var calcWeldSize by remember { mutableStateOf(0.0) }
    var calcWeldLength by remember { mutableStateOf(0.0) }
    var quickWeldProblem by remember { mutableStateOf<ConnectionInputProblem?>(null) }
    // ECP 205 LRFD Eq 9.7 is read on the base metal Fu, and 9.6.3 f on the joint type; the AISC form needs neither.
    var fuPlate by remember { mutableStateOf("400") }
    var weldJoint by remember { mutableStateOf(EcpWeldJoint.LAP) }
    var expandedJoint by remember { mutableStateOf(false) }
    // Table 9.6 reads the minimum fillet size on the thicker part joined, so the card needs that thickness under ECP.
    var quickThickness by remember { mutableStateOf("10") }
    // Required minimum size when the leg entered is under it; non-null means the card prints no capacity.
    var quickMinSizeRefusal by remember { mutableStateOf<Double?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_weld_design_header), R.drawable.ic_frame) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SteelInputField(weldSize, stringResource(R.string.steel_weld_size_hint), { weldSize = it }, Modifier.fillMaxWidth())
                    SteelInputField(weldLength, stringResource(R.string.steel_weld_length_hint), { weldLength = it }, Modifier.fillMaxWidth())
                    
                    AppText(stringResource(R.string.steel_electrode_type), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    ExposedDropdownMenuBox(
                        expanded = expandedElectrode,
                        onExpandedChange = { expandedElectrode = !expandedElectrode }
                    ) {
                        OutlinedTextField(
                            value = selectedElectrode.displayName,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedElectrode) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedElectrode,
                            onDismissRequest = { expandedElectrode = false }
                        ) {
                            ElectrodeType.entries.forEach { electrode ->
                                DropdownMenuItem(
                                    text = { AppText(electrode.displayName) },
                                    onClick = { selectedElectrode = electrode; expandedElectrode = false }
                                )
                            }
                        }
                    }

                    if (selectedCode == DesignCode.ECP) {
                        // Eq 9.7 takes the base metal Fu, and 9.6.4.2 takes the smaller ultimate strength of the two
                        // connected elements, so this is the user's own entry for that smaller value.
                        SteelInputField(fuPlate, stringResource(R.string.steel_fu_plate_hint), { fuPlate = it }, Modifier.fillMaxWidth())
                        // Table 9.6: the minimum leg follows the thicker part joined.
                        SteelInputField(quickThickness, stringResource(R.string.steel_plate_thickness_hint), { quickThickness = it }, Modifier.fillMaxWidth())
                        AppText(stringResource(R.string.steel_weld_joint), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                        ExposedDropdownMenuBox(
                            expanded = expandedJoint,
                            onExpandedChange = { expandedJoint = !expandedJoint }
                        ) {
                            OutlinedTextField(
                                value = weldJoint.displayName,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedJoint) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                shape = RoundedCornerShape(12.dp),
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            ExposedDropdownMenu(
                                expanded = expandedJoint,
                                onDismissRequest = { expandedJoint = false }
                            ) {
                                EcpWeldJoint.entries.forEach { joint ->
                                    DropdownMenuItem(
                                        text = { AppText(joint.displayName) },
                                        onClick = { weldJoint = joint; expandedJoint = false; capacity = 0.0; quickMinSizeRefusal = null }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            AppButton(
                label = stringResource(R.string.steel_calculate_capacity),
                onClick = {
                    val sz = ConnectionDemandInput.positiveOrNull(weldSize)
                    val ln = ConnectionDemandInput.positiveOrNull(weldLength)
                    val fu = ConnectionDemandInput.positiveOrNull(fuPlate)
                    val fuNeeded = selectedCode == DesignCode.ECP
                    val thick = if (fuNeeded) ConnectionDemandInput.positiveOrNull(quickThickness) else null
                    quickWeldProblem = when {
                        sz == null -> ConnectionInputProblem.WELD_SIZE
                        ln == null -> ConnectionInputProblem.WELD_LENGTH
                        fuNeeded && fu == null -> ConnectionInputProblem.FU_PLATE
                        fuNeeded && thick == null -> ConnectionInputProblem.PLATE_THICKNESS
                        else -> null
                    }
                    if (sz != null && ln != null && (!fuNeeded || (fu != null && thick != null))) {
                        calcWeldSize = sz
                        calcWeldLength = ln
                        // Table 9.6: a leg under the minimum for the thicker part joined is not a permitted weld, so the
                        // card prints the refusal and the required size and no capacity.
                        val refused = if (fuNeeded && thick != null) EcpFilletWeld.refusedMinimumSize(sz, thick) else null
                        quickMinSizeRefusal = refused
                        capacity = if (refused != null) 0.0 else viewModel.calculateWeldCapacity(sz, ln, selectedElectrode, selectedCode, fu, weldJoint)
                    } else {
                        quickMinSizeRefusal = null
                        capacity = 0.0  // no result for a connection the user did not describe
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            quickWeldProblem?.let { problem ->
                AppText(stringResource(problem.messageRes()), color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Medium, modifier = Modifier.padding(top = 6.dp))
            }
        }

        quickMinSizeRefusal?.let { required ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f))) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ResultRow(stringResource(R.string.steel_weld_min_size_required), "${String.format("%.1f", required)} mm")
                        AppTextBlock(stringResource(R.string.steel_weld_capacity_withheld), fontSize = AppFontSize.Caption, color = Color.Red)
                    }
                }
            }
        }

        if (capacity > 0) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.steel_weld_capacity), fontWeight = FontWeight.Bold)
                        AppText("${String.format("%.1f", capacity)} kN", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        // This tab has no selector of its own, so the code in force is the app default and nothing on
                        // the card said which one the number was computed under. Named here, with the basis it follows.
                        AppText(
                            stringResource(R.string.steel_design_code_metal) + ": " + selectedCode.name,
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppTextBlock(
                            LocaleHelper.text(SteelCodeEdition.weldedBasisArOf(selectedCode), SteelCodeEdition.weldedBasisOf(selectedCode)),
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                AppButton(
                    label = stringResource(R.string.pdf_report),
                    testTag = "steel_export_pdf_weld_design",
                    onClick = { viewModel.exportWeldToPdf(context, calcWeldSize, calcWeldLength, selectedElectrode, selectedCode, capacity) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Default.PictureAsPdf,
                    containerOverride = MaterialTheme.colorScheme.secondary,
                    contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoltDesignTab(viewModel: SteelViewModel) {
    val context = LocalContext.current
    var boltDia by remember { mutableStateOf("20") }
    var boltCount by remember { mutableStateOf("4") }
    var expandedBoltGrade by remember { mutableStateOf(false) }
    var selectedBoltGrade by remember { mutableStateOf(BoltGrade.GRADE_8_8) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var capacity by remember { mutableStateOf(0.0) }
    var calcBoltDia by remember { mutableStateOf(0.0) }
    var calcBoltCount by remember { mutableStateOf(0) }
    var quickBoltProblem by remember { mutableStateOf<ConnectionInputProblem?>(null) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_bolt_design_header), R.drawable.ic_frame) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SteelInputField(boltDia, stringResource(R.string.steel_bolt_diameter_hint), { boltDia = it }, Modifier.fillMaxWidth())
                    SteelInputField(boltCount, stringResource(R.string.steel_bolt_count_hint), { boltCount = it }, Modifier.fillMaxWidth())
                    
                    AppText(stringResource(R.string.steel_bolt_grade_label), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    ExposedDropdownMenuBox(
                        expanded = expandedBoltGrade,
                        onExpandedChange = { expandedBoltGrade = !expandedBoltGrade }
                    ) {
                        OutlinedTextField(
                            value = selectedBoltGrade.displayName,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedBoltGrade) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedBoltGrade,
                            onDismissRequest = { expandedBoltGrade = false }
                        ) {
                            BoltGrade.entries.forEach { grade ->
                                DropdownMenuItem(
                                    text = { AppText(grade.displayName) },
                                    onClick = { selectedBoltGrade = grade; expandedBoltGrade = false }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            AppButton(
                label = stringResource(R.string.steel_calculate_capacity),
                onClick = {
                    val d = ConnectionDemandInput.positiveOrNull(boltDia)
                    val n = ConnectionDemandInput.countOrNull(boltCount)
                    quickBoltProblem = when {
                        d == null -> ConnectionInputProblem.BOLT_DIAMETER
                        n == null -> ConnectionInputProblem.BOLT_COUNT
                        else -> null
                    }
                    if (d != null && n != null) {
                        calcBoltDia = d
                        calcBoltCount = n
                        capacity = viewModel.calculateBoltCapacity(d, selectedBoltGrade, n, selectedCode)
                    } else {
                        capacity = 0.0  // no result for a connection the user did not describe
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            quickBoltProblem?.let { problem ->
                AppText(stringResource(problem.messageRes()), color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Medium, modifier = Modifier.padding(top = 6.dp))
            }
        }

        if (capacity > 0) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.steel_bolt_capacity), fontWeight = FontWeight.Bold)
                        AppText("${String.format("%.1f", capacity)} kN", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        // Same as the weld card: no code selector on this tab, so the code in force is named here, in the
                        // same place and at the same weight as the connection card's basis block.
                        AppText(
                            stringResource(R.string.steel_design_code_metal) + ": " + selectedCode.name,
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppText(
                            stringResource(R.string.steel_design_basis),
                            fontWeight = FontWeight.Bold,
                            fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppTextBlock(
                            LocaleHelper.text(SteelCodeEdition.boltedBasisArOf(selectedCode), SteelCodeEdition.boltedBasisOf(selectedCode)),
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
            item {
                AppButton(
                    label = stringResource(R.string.pdf_report),
                    testTag = "steel_export_pdf_bolt_design",
                    onClick = { viewModel.exportBoltToPdf(context, calcBoltDia, selectedBoltGrade, calcBoltCount, selectedCode, capacity) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Default.PictureAsPdf,
                    containerOverride = MaterialTheme.colorScheme.secondary,
                    contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConnectionDesignTab(viewModel: SteelViewModel) {
    val context = LocalContext.current
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var connectionType by remember { mutableIntStateOf(0) }
    val connTypes = listOf(stringResource(R.string.steel_conn_bolted_shear), stringResource(R.string.steel_conn_bolted_moment), stringResource(R.string.steel_conn_welded), stringResource(R.string.steel_conn_combined), stringResource(R.string.steel_conn_slip_critical))

    var boltDiameter by remember { mutableStateOf("20") }
    var numBolts by remember { mutableStateOf("4") }
    var boltSpacing by remember { mutableStateOf("75") }
    var edgeDistance by remember { mutableStateOf("40") }
    var appliedShear by remember { mutableStateOf("100") }
    var appliedTension by remember { mutableStateOf("0") }
    var expandedBoltGrade by remember { mutableStateOf(false) }
    var selectedBoltGrade by remember { mutableStateOf(BoltGrade.GRADE_8_8) }
    var expandedPattern by remember { mutableStateOf(false) }
    var selectedPattern by remember { mutableStateOf(BoltPattern.DOUBLE_ROW) }

    var weldSize by remember { mutableStateOf("6") }
    var weldLength by remember { mutableStateOf("200") }
    var expandedElectrode by remember { mutableStateOf(false) }
    var selectedElectrode by remember { mutableStateOf(ElectrodeType.E70XX) }
    var appliedWeldForce by remember { mutableStateOf("100") }
    var connectionDemandError by remember { mutableStateOf<ConnectionInputProblem?>(null) }

    var plateThickness by remember { mutableStateOf("10") }
    var plateThickness2 by remember { mutableStateOf("10") }
    var weldJoint by remember { mutableStateOf(EcpWeldJoint.LAP) }
    var expandedJoint by remember { mutableStateOf(false) }
    var fuPlate by remember { mutableStateOf("400") }
    var frictionClass by remember { mutableStateOf("CLASS_A") }
    var frictionClassExpanded by remember { mutableStateOf(false) }
    var isDoubleShear by remember { mutableStateOf(false) }

    var boltResult by remember { mutableStateOf<BoltDesignResult?>(null) }
    var weldResult by remember { mutableStateOf<WeldDesignResult?>(null) }

    LazyColumn(modifier = Modifier.padding(16.dp), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_connection_design), R.drawable.ic_frame) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.steel_design_code_metal), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DesignCode.entries.forEach { code ->
                            FilterChip(
                                selected = selectedCode == code,
                                // A result computed under another code must not stay on screen under the new selection -
                                // and that holds for the bolted card too, which reads the same selection.
                                onClick = { selectedCode = code; weldResult = null; boltResult = null },
                                label = { AppText(code.name, fontSize = AppFontSize.Tiny) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    AppText(stringResource(R.string.steel_conn_type), fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow {
                        connTypes.forEachIndexed { idx, name ->
                            FilterChip(
                                selected = connectionType == idx,
                                onClick = { connectionType = idx; boltResult = null; weldResult = null; connectionDemandError = null },
                                label = { AppText(name, fontSize = AppFontSize.Caption) },
                                modifier = Modifier.padding(end = 4.dp, bottom = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Only the connection types that design bolts show bolt inputs and require them: bolted shear (0), bolted
        // moment (1) and slip-critical (4). Welded (2) designs welds only, and combined (3) shows no bolt card either.
        if (connectionType < 2 || connectionType == 4) {
            item {
                Card(elevation = CardDefaults.cardElevation(2.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.steel_bolt_data), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SteelInputField(boltDiameter, stringResource(R.string.steel_bolt_dia_hint), { boltDiameter = it }, Modifier.weight(1f))
                            SteelInputField(numBolts, stringResource(R.string.steel_bolt_count_hint), { numBolts = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SteelInputField(boltSpacing, stringResource(R.string.steel_bolt_spacing_hint), { boltSpacing = it }, Modifier.weight(1f))
                            SteelInputField(edgeDistance, stringResource(R.string.steel_edge_dist_hint), { edgeDistance = it }, Modifier.weight(1f))
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SteelInputField(plateThickness, stringResource(R.string.steel_plate_thickness_hint), { plateThickness = it }, Modifier.weight(1f))
                            SteelInputField(fuPlate, stringResource(R.string.steel_fu_plate_hint), { fuPlate = it }, Modifier.weight(1f))
                        }

                        // Slip-critical options (shown for slip-critical and combined types)
                        if (connectionType == 4 || connectionType == 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AppText(stringResource(R.string.steel_friction_class), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, modifier = Modifier.weight(0.6f))
                                ExposedDropdownMenuBox(
                                    expanded = frictionClassExpanded,
                                    onExpandedChange = { frictionClassExpanded = it },
                                    modifier = Modifier.weight(0.4f)
                                ) {
                                    OutlinedTextField(
                                        value = frictionClassLabel(frictionClass),
                                        onValueChange = { frictionClass = it },
                                        readOnly = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = frictionClassExpanded) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                        shape = RoundedCornerShape(12.dp),
                                        textStyle = MaterialTheme.typography.bodySmall
                                    )
                                    ExposedDropdownMenu(expanded = frictionClassExpanded, onDismissRequest = { frictionClassExpanded = false }) {
                                        listOf("CLASS_A", "CLASS_B", "CLASS_C").forEach { cls ->
                                            DropdownMenuItem(
                                                text = { AppText(frictionClassLabel(cls)) },
                                                onClick = { frictionClass = cls; frictionClassExpanded = false }
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = isDoubleShear, role = Role.Switch, onValueChange = { isDoubleShear = it }),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppText(stringResource(R.string.steel_double_shear), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, modifier = Modifier.weight(0.6f))
                                Switch(
                                    checked = isDoubleShear,
                                    onCheckedChange = null,
                                    modifier = Modifier.weight(0.4f)
                                )
                            }
                        }

                        AppText(stringResource(R.string.steel_bolt_grade_label), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                        ExposedDropdownMenuBox(
                            expanded = expandedBoltGrade,
                            onExpandedChange = { expandedBoltGrade = !expandedBoltGrade }
                        ) {
                            OutlinedTextField(
                                value = selectedBoltGrade.displayName,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedBoltGrade) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                shape = RoundedCornerShape(12.dp),
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            ExposedDropdownMenu(
                                expanded = expandedBoltGrade,
                                onDismissRequest = { expandedBoltGrade = false }
                            ) {
                                for (grade in BoltGrade.entries) {
                                    DropdownMenuItem(
                                        text = { AppText(grade.displayName) },
                                        onClick = { selectedBoltGrade = grade; expandedBoltGrade = false }
                                    )
                                }
                            }
                        }

                        AppText(stringResource(R.string.steel_dist_pattern), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                        ExposedDropdownMenuBox(
                            expanded = expandedPattern,
                            onExpandedChange = { expandedPattern = !expandedPattern }
                        ) {
                            OutlinedTextField(
                                value = selectedPattern.displayName,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedPattern) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                shape = RoundedCornerShape(12.dp),
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            ExposedDropdownMenu(
                                expanded = expandedPattern,
                                onDismissRequest = { expandedPattern = false }
                            ) {
                                for (pattern in BoltPattern.entries) {
                                    DropdownMenuItem(
                                        text = { AppText(pattern.displayName) },
                                        onClick = { selectedPattern = pattern; expandedPattern = false }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(elevation = CardDefaults.cardElevation(2.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.steel_applied_loads), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SteelInputField(appliedShear, stringResource(R.string.steel_shear_vu), { appliedShear = it }, Modifier.weight(1f))
                            if (connectionType != 0) {
                                SteelInputField(appliedTension, stringResource(R.string.steel_tension_tu), { appliedTension = it }, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        if (connectionType >= 2) {
            item {
                Card(elevation = CardDefaults.cardElevation(2.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.steel_weld_data), fontWeight = FontWeight.Bold)
                        // ECP asks for the two connected parts and the joint type; the AISC form uses one thickness only.
                        val ecpWeldFields = selectedCode == DesignCode.ECP && (connectionType == 2 || connectionType == 3)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SteelInputField(weldSize, stringResource(R.string.steel_weld_size_hint), { weldSize = it }, Modifier.weight(1f))
                            SteelInputField(weldLength, stringResource(R.string.steel_weld_length_hint), { weldLength = it }, Modifier.weight(1f))
                        }
                        SteelInputField(appliedWeldForce, stringResource(R.string.steel_applied_force_hint), { appliedWeldForce = it }, Modifier.fillMaxWidth())
                        // The weld design checks the minimum and maximum fillet size against the plate thickness, and no
                        // weld connection type shows a bolt card, so this is the one field for it.
                        SteelInputField(plateThickness, stringResource(R.string.steel_plate_thickness_hint), { plateThickness = it }, Modifier.fillMaxWidth())
                        if (ecpWeldFields) {
                            // Eq 9.7 takes the base metal Fu, and 9.6.4.2 takes the smaller ultimate strength of the two
                            // connected elements, so the field is the user's own entry for that smaller value.
                            SteelInputField(fuPlate, stringResource(R.string.steel_fu_plate_hint), { fuPlate = it }, Modifier.fillMaxWidth())
                            // Table 9.6 reads the minimum size on the thicker part, 9.6.3 c the maximum on the thinner one.
                            SteelInputField(plateThickness2, stringResource(R.string.steel_other_part_thickness_hint), { plateThickness2 = it }, Modifier.fillMaxWidth())
                            // 9.6.3 f applies Eq 9.6 in lap joints only; 9.6.3 g has no length limit for the other two.
                            AppText(stringResource(R.string.steel_weld_joint), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                            ExposedDropdownMenuBox(
                                expanded = expandedJoint,
                                onExpandedChange = { expandedJoint = !expandedJoint }
                            ) {
                                OutlinedTextField(
                                    value = weldJoint.displayName,
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedJoint) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                    shape = RoundedCornerShape(12.dp),
                                    textStyle = MaterialTheme.typography.bodySmall
                                )
                                ExposedDropdownMenu(
                                    expanded = expandedJoint,
                                    onDismissRequest = { expandedJoint = false }
                                ) {
                                    EcpWeldJoint.entries.forEach { joint ->
                                        DropdownMenuItem(
                                            text = { AppText(joint.displayName) },
                                            onClick = { weldJoint = joint; expandedJoint = false; weldResult = null }
                                        )
                                    }
                                }
                            }
                        }

                        AppText(stringResource(R.string.steel_electrode_type), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                        ExposedDropdownMenuBox(
                            expanded = expandedElectrode,
                            onExpandedChange = { expandedElectrode = !expandedElectrode }
                        ) {
                            OutlinedTextField(
                                value = selectedElectrode.displayName,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedElectrode) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                shape = RoundedCornerShape(12.dp),
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            ExposedDropdownMenu(
                                expanded = expandedElectrode,
                                onDismissRequest = { expandedElectrode = false }
                            ) {
                                ElectrodeType.entries.forEach { electrode ->
                                    DropdownMenuItem(
                                        text = { AppText(electrode.displayName) },
                                        onClick = { selectedElectrode = electrode; expandedElectrode = false }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            AppButton(
                label = stringResource(R.string.steel_design_connection),
                onClick = {
                    val boltActive = connectionType < 2 || connectionType == 4
                    val weldActive = connectionType >= 2
                    val demandProblem = ConnectionDemandInput.problem(
                        boltActive = boltActive,
                        boltGeometryShown = boltActive,
                        tensionShown = connectionType != 0,
                        weldActive = weldActive,
                        shear = appliedShear,
                        tension = appliedTension,
                        weldForce = appliedWeldForce,
                        boltDiameter = boltDiameter,
                        boltCount = numBolts,
                        plateThickness = plateThickness,
                        fuPlate = fuPlate,
                        weldSize = weldSize,
                        weldLength = weldLength,
                        weldFuRequired = weldActive && selectedCode == DesignCode.ECP,
                        secondPartThickness = if (selectedCode == DesignCode.ECP && (connectionType == 2 || connectionType == 3)) plateThickness2 else null
                    )
                    connectionDemandError = demandProblem
                    if (demandProblem != null) {
                        // Drop earlier results so a stale pass cannot sit next to a field that is now invalid.
                        boltResult = null
                        weldResult = null
                        return@AppButton
                    }
                    val designer = SteelConnectionDesign()
                    if (boltActive) {
                        val connType = when (connectionType) {
                            0 -> BoltConnectionType.BEARING
                            1 -> BoltConnectionType.COMBINED
                            4 -> BoltConnectionType.SLIP_CRITICAL
                            else -> BoltConnectionType.BEARING
                        }
                        boltResult = designer.designBoltedConnection(
                            boltDiameter = boltDiameter.trim().replace(',', '.').toDouble(),
                            boltGrade = selectedBoltGrade,
                            numberOfBolts = numBolts.trim().toInt(),
                            boltPattern = selectedPattern,
                            boltConnectionType = connType,
                            // The chip above decides the weld rules; it decides the bolt rules too.
                            ecpBasis = selectedCode == DesignCode.ECP,
                            appliedShear = appliedShear.trim().replace(',', '.').toDouble(),
                            appliedTension = if (connectionType != 0) appliedTension.trim().replace(',', '.').toDouble() else 0.0,
                            plateThickness = plateThickness.trim().replace(',', '.').toDouble(),
                            fuPlate = fuPlate.trim().replace(',', '.').toDouble(),
                            isDoubleShear = isDoubleShear,
                            edgeDistance = edgeDistance.toDoubleOrNull(),
                            spacing = boltSpacing.toDoubleOrNull(),
                            frictionClass = frictionClass,
                            checkBlockShear = true
                        )
                    }
                    if (connectionType >= 2) {
                        // The selected code decides the weld rules: ECP 205 LRFD chapter 9 for ECP, the AISC form for ACI and SBC.
                        weldResult = if (selectedCode == DesignCode.ECP) {
                            // Both connected parts: Table 9.6 reads the thicker one, 9.6.3 c the thinner one.
                            val part1 = plateThickness.trim().replace(',', '.').toDouble()
                            val part2 = if (connectionType == 2 || connectionType == 3) {
                                plateThickness2.trim().replace(',', '.').toDouble()
                            } else {
                                part1
                            }
                            designer.designEcpWeldedConnection(
                                weldType = WeldType.FILLET,
                                weldSize = weldSize.trim().replace(',', '.').toDouble(),
                                weldLength = weldLength.trim().replace(',', '.').toDouble(),
                                electrodeType = selectedElectrode,
                                baseMetalFuMpa = fuPlate.trim().replace(',', '.').toDouble(),
                                appliedForce = appliedWeldForce.trim().replace(',', '.').toDouble(),
                                thinnerPartMm = minOf(part1, part2),
                                thickerPartMm = maxOf(part1, part2),
                                joint = weldJoint
                            )
                        } else {
                            designer.designWeldedConnection(
                                weldType = WeldType.FILLET,
                                weldSize = weldSize.trim().replace(',', '.').toDouble(),
                                weldLength = weldLength.trim().replace(',', '.').toDouble(),
                                electrodeType = selectedElectrode,
                                appliedForce = appliedWeldForce.trim().replace(',', '.').toDouble(),
                                plateThickness = plateThickness.trim().replace(',', '.').toDouble()
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.Engineering
            )
            connectionDemandError?.let { problem ->
                AppText(stringResource(problem.messageRes()), color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Medium, modifier = Modifier.padding(top = 6.dp))
            }
        }

        boltResult?.let { res ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.2f))) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.steel_bolted_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                        // The basis these numbers actually follow: the AISC J3 form, whichever code is selected. Stated
                        // on the card so the selected code is never read as the reference behind the numbers. A
                        // sentence rather than a ResultRow value: ResultRow does not wrap, and this line is long.
                        AppText(
                            stringResource(R.string.steel_design_basis),
                            fontWeight = FontWeight.Bold,
                            fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppTextBlock(
                            LocaleHelper.text(SteelCodeEdition.boltedBasisArOf(selectedCode), SteelCodeEdition.boltedBasisOf(selectedCode)),
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        // What the numbers beside them would read on the selected code's own basis, for the codes whose
                        // basis differs. Stated as the fact and not as a caution: block shear is the check that can come
                        // out either side of this card's value on the same geometry.
                        val boltedBasisNotes = if (LocaleHelper.isArabic()) {
                            SteelCodeEdition.boltedBasisNotesArOf(selectedCode)
                        } else {
                            SteelCodeEdition.boltedBasisNotesOf(selectedCode)
                        }
                        boltedBasisNotes.forEach { note ->
                            AppTextBlock(
                                note,
                                fontSize = AppFontSize.Caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        ResultRow(stringResource(R.string.steel_total_capacity), "${String.format("%.1f", res.controllingCapacity)} kN")
                        ResultRow(stringResource(R.string.steel_utilization_ratio), "${(res.utilizationRatio * 100).toInt()}%")
                        AppText(if (res.isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe), fontWeight = FontWeight.Bold, color = if (res.isSafe) Color(0xFF2E7D32) else Color.Red)

                        // Detailed individual checks
                        Spacer(modifier = Modifier.height(8.dp))
                        AppText(stringResource(R.string.steel_detailed_checks), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        ResultRow(stringResource(R.string.steel_shear_capacity_label), "${String.format("%.1f", res.shearCapacity)} kN / مسمار")
                        ResultRow(stringResource(R.string.steel_bearing_capacity), "${String.format("%.1f", res.bearingCapacity)} kN / مسمار")
                        ResultRow(stringResource(R.string.steel_tension_capacity), "${String.format("%.1f", res.tensionCapacity)} kN / مسمار")
                        ResultRow(stringResource(R.string.steel_controlling_capacity), "${String.format("%.1f", res.controllingCapacity)} kN / مسمار")
                        ResultRow(stringResource(R.string.steel_edge_distance), "${res.edgeDistance.toInt()} مم")
                        ResultRow(stringResource(R.string.steel_bolt_spacing_label), "${res.boltSpacing.toInt()} مم")

                        // Block shear result
                        res.blockShearCheck?.let { bs ->
                            ResultRow(stringResource(R.string.steel_block_shear_capacity), "${String.format("%.1f", bs.capacity)} kN")
                            ResultRow(stringResource(R.string.steel_block_shear_utilization), "${(bs.utilizationRatio * 100).toInt()}%")
                        }

                        // Warnings - the engine composes both languages and the page shows the one it is in.
                        val shownWarnings = if (LocaleHelper.isArabic()) res.warnings else res.warningsEn.ifEmpty { res.warnings }
                        if (shownWarnings.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            AppText(stringResource(R.string.steel_warnings), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                            shownWarnings.forEach { warning ->
                                AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00), modifier = Modifier.padding(top = 2.dp))
                            }
                        }

                        // Code notes
                        val shownNotes = if (LocaleHelper.isArabic()) res.codeNotes else res.codeNotesEn.ifEmpty { res.codeNotes }
                        if (shownNotes.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            AppText(stringResource(R.string.steel_code_notes), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                            shownNotes.forEach { note ->
                                AppTextBlock(note, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                            }
                        }

                        // Calculation formulas
                        Spacer(modifier = Modifier.height(8.dp))
                        AppText(stringResource(R.string.steel_calculation_formulas), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.secondary)
                        val ab = Math.PI * Math.pow(res.boltDiameter.toDouble(), 2.0) / 4.0
                        FormulaText("φRn_shear = 0.75 × Fn × Ab = 0.75 × Fn × π×d²/4")
                        FormulaText("φRn_bearing = 0.75 × min(1.2×Lc×t×Fu, 2.4×d×t×Fu)")
                        FormulaText("φRn_tension = 0.75 × Ft × Ab")
                        FormulaText("Interaction: (Vu/φVn)² + (Tu/φTn)² ≤ 1.0")
                        FormulaText("Nominal area Ab = π×d²/4 = ${String.format("%.1f", ab)} mm²")

                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            testTag = "steel_export_pdf_connection_bolt",
                            onClick = {
                                viewModel.exportBoltToPdf(
                                    context = context,
                                    dia = res.boltDiameter,
                                    grade = res.boltGrade,
                                    count = res.numberOfBolts,
                                    code = selectedCode,
                                    capacity = res.controllingCapacity,
                                    utilizationRatio = res.utilizationRatio,
                                    designIsSafe = res.isSafe
                                )
                            },
                            // The export case matches this button by tag: eight pdf_report buttons on this screen share
                            // the string and none carries a content description, so a text matcher clicks whichever card
                            // is composed where the page happens to be scrolled.
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            icon = Icons.Default.PictureAsPdf,
                            containerOverride = MaterialTheme.colorScheme.tertiary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.tertiary)
                        )
                    }
                }
            }
        }

        weldResult?.let { res ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f))) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppText(stringResource(R.string.steel_welded_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        // The basis these numbers actually follow, which is not the same reference for every selection:
                        // the ECP weld rules for ECP, the AISC J2 form for ACI and for SBC until SBC weld rules are wired.
                        AppText(
                            stringResource(R.string.steel_design_basis),
                            fontWeight = FontWeight.Bold,
                            fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AppTextBlock(
                            LocaleHelper.text(SteelCodeEdition.weldedBasisArOf(selectedCode), SteelCodeEdition.weldedBasisOf(selectedCode)),
                            fontSize = AppFontSize.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        val weldedBasisNotes = if (LocaleHelper.isArabic()) {
                            SteelCodeEdition.weldedBasisNotesArOf(selectedCode)
                        } else {
                            SteelCodeEdition.weldedBasisNotesOf(selectedCode)
                        }
                        weldedBasisNotes.forEach { note ->
                            AppTextBlock(
                                note,
                                fontSize = AppFontSize.Caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        if (res.sizeBelowMinimum) {
                            // A leg below the Table 9.6 minimum is not a permitted weld: the refusal and the required size
                            // are printed, and no capacity stands beside them.
                            ResultRow(stringResource(R.string.steel_weld_min_size_required), "${String.format("%.1f", res.requiredMinSizeMm)} mm")
                            AppTextBlock(stringResource(R.string.steel_weld_capacity_withheld), fontSize = AppFontSize.Caption, color = Color.Red)
                        } else {
                            ResultRow(stringResource(R.string.steel_total_capacity), "${String.format("%.1f", res.capacity)} kN")
                            ResultRow(stringResource(R.string.steel_utilization_ratio), "${(res.utilizationRatio * 100).toInt()}%")
                        }
                        AppText(if (res.isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe), fontWeight = FontWeight.Bold, color = if (res.isSafe) Color(0xFF2E7D32) else Color.Red)

                        // Detailed weld checks
                        Spacer(modifier = Modifier.height(8.dp))
                        AppText(stringResource(R.string.steel_detailed_checks), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        if (!res.sizeBelowMinimum) {
                            ResultRow(stringResource(R.string.steel_weld_capacity), "${String.format("%.1f", res.capacity)} kN")
                        }
                        ResultRow(stringResource(R.string.steel_weld_throat_area), "${String.format("%.1f", res.throatArea)} ${LocaleHelper.text("مم²", "mm²")}")
                        ResultRow(stringResource(R.string.steel_weld_electrode), res.electrodeType.displayName)

                        // Warnings - the engine composes both languages and the page shows the one it is in.
                        val shownWarnings = if (LocaleHelper.isArabic()) res.warnings else res.warningsEn.ifEmpty { res.warnings }
                        if (shownWarnings.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            AppText(stringResource(R.string.steel_warnings), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                            shownWarnings.forEach { warning ->
                                AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00), modifier = Modifier.padding(top = 2.dp))
                            }
                        }

                        // Code notes
                        val shownNotes = if (LocaleHelper.isArabic()) res.codeNotes else res.codeNotesEn.ifEmpty { res.codeNotes }
                        if (shownNotes.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            AppText(stringResource(R.string.steel_code_notes), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                            shownNotes.forEach { note ->
                                AppTextBlock(note, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                            }
                        }

                        // Calculation formulas: the selected code decides which ones the card prints.
                        Spacer(modifier = Modifier.height(8.dp))
                        AppText(stringResource(R.string.steel_calculation_formulas), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.secondary)
                        if (selectedCode == DesignCode.ECP) {
                            // ECP 205 LRFD chapter 9: Eq 9.7 with the effective length of 9.6.4.2, not the AISC J2 form.
                            FormulaText(LocaleHelper.text("Eq 9.7: Ruw = 0.7 s (0.4 Fu) لكل مم طول لحام", "Eq 9.7: Ruw = 0.7 s (0.4 Fu) per mm of weld length"))
                            FormulaText(LocaleHelper.text("9.6.4.2: الطول الفعال = الطول الكلي − 2 s = ${String.format("%.0f", res.weldLength)} مم", "9.6.4.2: effective length = overall length − 2 s = ${String.format("%.0f", res.weldLength)} mm"))
                            FormulaText(LocaleHelper.text("مساحة الحلق الفعالة = 0.7 s × الطول الفعال = ${String.format("%.1f", res.throatArea)} مم²", "effective throat area = 0.7 s × effective length = ${String.format("%.1f", res.throatArea)} mm²"))
                        } else {
                            val throat = 0.707 * res.weldSize
                            FormulaText("φRn = φ × Fw × Aw = 0.75 × Fw × throat × length")
                            FormulaText("Fw = 0.60 × FEXX (electrode tensile strength)")
                            FormulaText("Throat = 0.707 × weld size = ${String.format("%.2f", throat)} mm")
                            FormulaText("Effective throat area Aw = throat × weld length")
                        }

                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            testTag = "steel_export_pdf_connection_weld",
                            onClick = {
                                viewModel.exportWeldToPdf(
                                    context = context,
                                    size = res.weldSize,
                                    length = res.weldLength,
                                    electrode = res.electrodeType,
                                    code = selectedCode,
                                    capacity = if (res.sizeBelowMinimum) null else res.capacity,
                                    utilizationRatio = res.utilizationRatio,
                                    designIsSafe = res.isSafe,
                                    withheldReason = if (res.sizeBelowMinimum)
                                        "Weld size ${res.weldSize} mm is below the Table 9.6 minimum of ${res.requiredMinSizeMm} mm. No capacity is printed."
                                    else null
                                )
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            icon = Icons.Default.PictureAsPdf
                        )
                    }
                }
            }
        }
        
        item {
            if (boltResult != null || weldResult != null) {
                AppText(stringResource(R.string.steel_connection_visualization), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                SteelConnectionVisualizer(boltResult, weldResult)
            }
        }
    }
}

@Composable
fun SteelConnectionVisualizer(boltRes: BoltDesignResult?, weldRes: WeldDesignResult?) {
    Card(
        modifier = Modifier.fillMaxWidth().height(250.dp).padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
    ) {
        ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2
            val cy = h / 2
            
            drawRect(Color.Gray, Offset(cx - 100f, cy - 80f), Size(200f, 160f))
            drawRect(Color.DarkGray, Offset(cx - 120f, cy - 100f), Size(20f, 200f))
            
            boltRes?.let { res ->
                val r = (res.boltDiameter.toFloat() / 2f).coerceIn(5f, 12f)
                val num = res.numberOfBolts
                val spacing = 120f / max(num / 2, 1)
                for (i in 0 until (num / 2).coerceAtLeast(1)) {
                    val y = cy - 60f + i * spacing
                    drawCircle(Color(0xFFF39C12), r, Offset(cx - 50f, y))
                    drawCircle(Color(0xFFF39C12), r, Offset(cx + 50f, y))
                }
            }
            
            weldRes?.let { res ->
                val s = res.weldSize.toFloat()
                drawLine(Color(0xFFE74C3C), Offset(cx - 100f, cy - 80f), Offset(cx - 100f, cy + 80f), s)
                drawLine(Color(0xFFE74C3C), Offset(cx + 100f, cy - 80f), Offset(cx + 100f, cy + 80f), s)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BasePlateDesignTab(viewModel: SteelViewModel) {
    val context = LocalContext.current
    var colSection by remember { mutableStateOf("HEB 300") }
    var bf by remember { mutableStateOf("300") }
    var dc by remember { mutableStateOf("300") }
    var axialLoad by remember { mutableStateOf("500") }
    var momentM by remember { mutableStateOf("0") }
    var fpc by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("250") }
    var a2OverA1 by remember { mutableStateOf("2.0") }
    var basePlateType by remember { mutableIntStateOf(0) }
    val basePlateTypes = listOf(stringResource(R.string.steel_baseplate_concentric), stringResource(R.string.steel_baseplate_eccentric), stringResource(R.string.steel_baseplate_pocket))
    var expandedBoltGrade by remember { mutableStateOf(false) }
    var selectedBoltGrade by remember { mutableStateOf("4.6") }
    var anchorBoltCount by remember { mutableStateOf("") }
    var anchorBoltDia by remember { mutableStateOf("") }
    var anchorHoleDia by remember { mutableStateOf("") }
    // ECP 205 LRFD 8.10.6 decreases the strength only for a threaded part fabricated from a round steel bar; a bolt
    // of a different grade takes 8.5.2 and 8.5.4 with no decrease. The engine applies whichever this says.
    var anchorFabrication by remember { mutableStateOf(SteelBasePlateDesign.Companion.AnchorFabrication.ROUND_STEEL_BAR) }
    var expandedFabrication by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var bpResult by remember { mutableStateOf<Any?>(null) }
    // A field the design needs is not answered by a fallback. An empty Pu used to become 500 kN and the plate was
    // designed on a load nobody entered; an empty bf became a 300 mm flange. Empty, unreadable and non-positive all
    // refuse here, in the inline shape the anchor bolt count already uses, and the design stops until it is answered.
    val bpNumberMissing: (String) -> Boolean = { raw -> (raw.trim().toDoubleOrNull() ?: 0.0) <= 0.0 }
    val bpMomentMissing = basePlateType != 0 && bpNumberMissing(momentM)

    val boltGradeOptions = SteelBasePlateDesign.Companion.BoltGrade.entries.map { it.getGradeName() }

    LazyColumn(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SteelModuleSectionHeader(stringResource(R.string.steel_baseplate_header), R.drawable.ic_footing) }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.steel_baseplate_type_label), fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow {
                        basePlateTypes.forEachIndexed { idx, name ->
                            FilterChip(
                                selected = basePlateType == idx,
                                onClick = { basePlateType = idx; bpResult = null },
                                label = { AppText(name, fontSize = AppFontSize.Caption) },
                                modifier = Modifier.padding(end = 4.dp, bottom = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            // Design code selector (concrete/base-plate provisions)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DesignCode.entries.forEach { code ->
                    FilterChip(
                        selected = selectedCode == code,
                        onClick = { selectedCode = code; bpResult = null },
                        label = { AppText(code.name, fontSize = AppFontSize.Caption) }
                    )
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.steel_column_data), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(colSection, stringResource(R.string.steel_section_hint), { colSection = it }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(bf, stringResource(R.string.steel_flange_width_hint), { bf = it }, Modifier.weight(1f))
                        SteelInputField(dc, stringResource(R.string.steel_column_depth_hint), { dc = it }, Modifier.weight(1f))
                    }
                    if (bpNumberMissing(bf)) {
                        AppText(stringResource(R.string.steel_bp_required_bf), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                    if (bpNumberMissing(dc)) {
                        AppText(stringResource(R.string.steel_bp_required_dc), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.steel_applied_loads), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(axialLoad, stringResource(R.string.steel_axial_force_hint), { axialLoad = it }, Modifier.weight(1f))
                        SteelInputField(momentM, stringResource(R.string.steel_moment_hint), { momentM = it }, Modifier.weight(1f))
                    }
                    if (bpNumberMissing(axialLoad)) {
                        AppText(stringResource(R.string.steel_bp_required_pu), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                    if (bpMomentMissing) {
                        AppText(stringResource(R.string.steel_bp_required_moment), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                }
            }
        }

        item {
            Card(elevation = CardDefaults.cardElevation(2.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppText(stringResource(R.string.material_properties), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(fpc, stringResource(R.string.steel_fcu_mpa), { fpc = it }, Modifier.weight(1f))
                        SteelInputField(fy, stringResource(R.string.steel_fy_mpa), { fy = it }, Modifier.weight(1f))
                    }
                    if (bpNumberMissing(fpc)) {
                        AppText(stringResource(R.string.steel_bp_required_fpc), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                    if (bpNumberMissing(fy)) {
                        AppText(stringResource(R.string.steel_bp_required_fy), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(a2OverA1, "A2/A1", { a2OverA1 = it }, Modifier.weight(1f))
                    }
                    if (bpNumberMissing(a2OverA1)) {
                        AppText(stringResource(R.string.steel_bp_required_a2_over_a1), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    } else if ((a2OverA1.trim().toDoubleOrNull() ?: 1.0) < 1.0) {
                        // The engine's A2/A1 >= 1 is the condition under which the bearing check means anything, so the
                        // field says the requirement rather than letting a 0.5 reach the engine.
                        AppText(stringResource(R.string.steel_bp_a2_over_a1_at_least_one), fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(
                            anchorBoltCount,
                            stringResource(R.string.steel_bolt_count) + " *",
                            { anchorBoltCount = it },
                            Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SteelInputField(
                            anchorBoltDia,
                            stringResource(R.string.steel_anchor_bolt_dia) + " *",
                            { anchorBoltDia = it },
                            Modifier.weight(1f)
                        )
                        SteelInputField(
                            anchorHoleDia,
                            stringResource(R.string.steel_anchor_hole_dia) + " *",
                            { anchorHoleDia = it },
                            Modifier.weight(1f)
                        )
                    }
                    if (anchorBoltCount.trim().toIntOrNull() == null) {
                        AppText(
                            stringResource(R.string.steel_bolt_count_required),
                            fontSize = AppFontSize.Caption,
                            color = Color(0xFFF57C00)
                        )
                    }

                    AppText(stringResource(R.string.steel_anchor_bolt_grade), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    ExposedDropdownMenuBox(
                        expanded = expandedBoltGrade,
                        onExpandedChange = { expandedBoltGrade = !expandedBoltGrade }
                    ) {
                        OutlinedTextField(
                            value = "Grade $selectedBoltGrade",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedBoltGrade) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedBoltGrade,
                            onDismissRequest = { expandedBoltGrade = false }
                        ) {
                            for (grade in boltGradeOptions) {
                                DropdownMenuItem(
                                    text = { AppText(stringResource(R.string.steel_grade_format, grade)) },
                                    onClick = { selectedBoltGrade = grade; expandedBoltGrade = false }
                                )
                            }
                        }
                    }

                    // How the anchor is made. ECP 205 LRFD 8.10.6 decreases the shear and tensile strength
                    // by 15% for anchor bolts and threaded tie rods fabricated from round steel bars, and sends a bolt
                    // of a different grade to 8.5.2 and 8.5.4 with no decrease. Nothing else on this page says which
                    // one the design took, so it is asked here and named on the result.
                    AppText(stringResource(R.string.steel_anchor_fabrication), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Medium)
                    ExposedDropdownMenuBox(
                        expanded = expandedFabrication,
                        onExpandedChange = { expandedFabrication = !expandedFabrication }
                    ) {
                        OutlinedTextField(
                            value = if (LocaleHelper.isArabic()) anchorFabrication.displayNameAr else anchorFabrication.displayNameEn,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedFabrication) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded = expandedFabrication,
                            onDismissRequest = { expandedFabrication = false }
                        ) {
                            for (fabrication in SteelBasePlateDesign.Companion.AnchorFabrication.entries) {
                                DropdownMenuItem(
                                    text = {
                                        AppText(
                                            if (LocaleHelper.isArabic()) fabrication.displayNameAr else fabrication.displayNameEn,
                                            fontSize = AppFontSize.Caption
                                        )
                                    },
                                    onClick = { anchorFabrication = fabrication; expandedFabrication = false; bpResult = null }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            AppButton(
                label = stringResource(R.string.steel_design_baseplate),
                onClick = {
                val designer = SteelBasePlateDesign()
                // The design does not run on a number the engineer did not enter: these are read once, refused once,
                // and handed to all three input builders, so no builder can fall back to a value of its own.
                val puValue = axialLoad.trim().toDoubleOrNull()
                val bfValue = bf.trim().toDoubleOrNull()
                val dcValue = dc.trim().toDoubleOrNull()
                val fpcValue = fpc.trim().toDoubleOrNull()
                val fyValue = fy.trim().toDoubleOrNull()
                val a2Value = a2OverA1.trim().toDoubleOrNull()
                val muxValue = momentM.trim().toDoubleOrNull() ?: 0.0
                if (puValue == null || puValue <= 0.0 || bfValue == null || bfValue <= 0.0 ||
                    dcValue == null || dcValue <= 0.0 || fpcValue == null || fpcValue <= 0.0 ||
                    fyValue == null || fyValue <= 0.0 || a2Value == null || a2Value < 1.0 ||
                    (basePlateType != 0 && muxValue <= 0.0)
                ) {
                    bpResult = null
                    return@AppButton
                }
                // The diameter and the hole are typed. An empty one stops the design here rather
                // than being replaced by a typical bolt the engineer did not choose.
                val boltDiav = anchorBoltDia.trim().toDoubleOrNull()
                val holeDiav = anchorHoleDia.trim().toDoubleOrNull()
                if (boltDiav == null || holeDiav == null) {
                    bpResult = null
                    return@AppButton
                }
                val boltGrade = SteelBasePlateDesign.Companion.BoltGrade.entries.find { it.getGradeName() == selectedBoltGrade }
                    ?: SteelBasePlateDesign.Companion.BoltGrade.GRADE_4_6
                when (basePlateType) {
                    0 -> {
                        // Concentric
                        val input = SteelBasePlateDesign.ConcentricInput(
                            Pu = puValue,
                            Mux = muxValue,
                            Muy = 0.0,
                            Vu = 0.0,
                            bf = bfValue,
                            dc = dcValue,
                            Fy = fyValue,
                            fpc = fpcValue,
                            numAnchorBolts = anchorBoltCount.trim().toIntOrNull(),
                            a2OverA1 = a2Value,
                            boltDiameter = boltDiav,
                            holeDiameter = holeDiav,
                            boltGrade = boltGrade,
                            anchorFabrication = anchorFabrication
                        )
                        bpResult = designer.designConcentricBasePlate(input, selectedCode)
                    }
                    1 -> {
                        // Eccentric
                        val input = SteelBasePlateDesign.EccentricInput(
                            Pu = puValue,
                            Mux = muxValue,
                            Muy = 0.0,
                            Vu = 0.0,
                            bf = bfValue,
                            dc = dcValue,
                            Fy = fyValue,
                            fpc = fpcValue,
                            numAnchorBolts = anchorBoltCount.trim().toIntOrNull(),
                            a2OverA1 = a2Value,
                            boltDiameter = boltDiav,
                            holeDiameter = holeDiav,
                            boltGrade = boltGrade,
                            anchorFabrication = anchorFabrication
                        )
                        bpResult = designer.designEccentricBasePlate(input, selectedCode)
                    }
                    2 -> {
                        // Pocket
                        val input = SteelBasePlateDesign.PocketInput(
                            Pu = puValue,
                            Mux = muxValue,
                            Muy = 0.0,
                            Vu = 0.0,
                            bf = bfValue,
                            dc = dcValue,
                            Fy = fyValue,
                            fpc = fpcValue,
                            numAnchorBolts = anchorBoltCount.trim().toIntOrNull(),
                            boltDiameter = boltDiav,
                            holeDiameter = holeDiav,
                            boltGrade = boltGrade,
                            anchorFabrication = anchorFabrication
                        )
                        bpResult = designer.designPocketBasePlate(input, selectedCode)
                    }
                }
            },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.Build
            )
        }

        bpResult?.let { res ->
            item {
                when (basePlateType) {
                    0 -> {
                        // Concentric result - BasePlateResult
                        if (res is SteelBasePlateDesign.BasePlateResult) {
                            BasePlateConcentricResultCard(context, viewModel, res, colSection, bf, dc, selectedCode)
                        }
                    }
                    1 -> {
                        // Eccentric result - EccentricBasePlateResult
                        if (res is SteelBasePlateDesign.EccentricBasePlateResult) {
                            BasePlateEccentricResultCard(context, viewModel, res, colSection, bf, dc, selectedCode)
                        }
                    }
                    2 -> {
                        // Pocket result - PocketBasePlateResult
                        if (res is SteelBasePlateDesign.PocketBasePlateResult) {
                            BasePlatePocketResultCard(context, viewModel, res, colSection, bf, dc, selectedCode)
                        }
                    }
                }
            }
        }
    }
}

// ===================== Refused: no anchor bolt count =====================

@Composable
private fun BasePlateRefusalCard(warnings: List<String>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(
                stringResource(R.string.steel_bolt_count),
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF57C00)
            )
            warnings.forEach { warning ->
                AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00))
            }
        }
    }
}

// ===================== Concentric Base Plate Result Card =====================

@Composable
private fun BasePlateConcentricResultCard(
    context: Context,
    viewModel: SteelViewModel,
    res: SteelBasePlateDesign.BasePlateResult,
    colSection: String,
    bf: String,
    dc: String,
    selectedCode: DesignCode
) {
    if (res.refused) {
        BasePlateRefusalCard(res.warnings)
        return
    }
    val urColor = if (res.utilizationRatio <= 1.0) Color(0xFF2E7D32) else Color.Red
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.steel_baseplate_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            ResultRow(stringResource(R.string.steel_baseplate_dims), "${res.plateLength.toInt()} x ${res.plateWidth.toInt()} mm")
            ResultRow(stringResource(R.string.steel_thickness_mm), "${res.plateThickness.toInt()} mm")
            ResultRow(stringResource(R.string.steel_max_bearing_pressure), "${String.format("%.2f", res.maxBearingPressure)} MPa")
            ResultRow(stringResource(R.string.steel_concrete_capacity), "${String.format("%.2f", res.concreteCapacity)} MPa")
            ResultRow(stringResource(R.string.steel_bolt_count), "${res.anchorBolts.numberOfBolts}")
            ResultRow(stringResource(R.string.steel_bolt_dia), "M${res.anchorBolts.boltDiameter.toInt()}")
            ResultRow(
                stringResource(R.string.steel_anchor_fabrication),
                if (LocaleHelper.isArabic()) res.anchorBolts.anchorFabrication.displayNameAr
                else res.anchorBolts.anchorFabrication.displayNameEn
            )
            ResultRow(stringResource(R.string.steel_anchor_hole_dia), "Ø${res.anchorBolts.holeDiameter.toInt()} mm")
            ResultRow(stringResource(R.string.steel_bolt_spacing_label), "${res.anchorBolts.boltSpacing.toInt()} mm")
            ResultRow(stringResource(R.string.steel_bolt_edge_distance), "${res.anchorBolts.edgeDistance.toInt()} mm")
            ResultRow(stringResource(R.string.steel_embedment_length), "${res.anchorBolts.embedmentLength.toInt()} mm")
            ResultRow(stringResource(R.string.steel_utilization_ratio), "${(res.utilizationRatio * 100).toInt()}%")
            AppText(if (res.isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe), color = urColor, fontWeight = FontWeight.Bold)

            if (res.warnings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_warnings), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                res.warnings.forEach { warning ->
                    AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00), modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Code notes: the basis each printed number comes from
            if (res.codeNotes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_code_notes), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                res.codeNotes.forEach { note ->
                    AppTextBlock(note, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Calculation formulas for concentric base plate
            Spacer(modifier = Modifier.height(8.dp))
            AppText(stringResource(R.string.steel_calculation_formulas), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.secondary)
            FormulaText("A_req = Pu / (φ × 0.85 × f'c × √(A2/A1))")
            FormulaText("φPp = φ × 0.85 × f'c × √(A2/A1) ≤ φ × 1.7 × f'c   φ = ${String.format("%.2f", res.bearingPhi)}")
            FormulaText("tp = √(2 × Pu × λ² / (φ × Fy × B × L))")
            FormulaText("f_pu = P/(B×L) × (1 + 6e/B)")

            Spacer(modifier = Modifier.height(8.dp))
            AppButton(
                label = stringResource(R.string.pdf_report),
                testTag = "steel_export_pdf_base_plate_concentric",
                onClick = {
                    viewModel.exportBasePlateToPdf(
                        context = context,
                        result = res,
                        colSection = colSection,
                        bf = bf.toDoubleOrNull() ?: 300.0,
                        dc = dc.toDoubleOrNull() ?: 300.0
                    ) { }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
            )
        }
    }
}

// ===================== Eccentric Base Plate Result Card =====================

@Composable
private fun BasePlateEccentricResultCard(
    context: Context,
    viewModel: SteelViewModel,
    res: SteelBasePlateDesign.EccentricBasePlateResult,
    colSection: String,
    bf: String,
    dc: String,
    selectedCode: DesignCode
) {
    if (res.refused) {
        BasePlateRefusalCard(res.warnings)
        return
    }
    val urColor = if (res.utilizationRatio <= 1.0) Color(0xFF2E7D32) else Color.Red
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.steel_baseplate_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            ResultRow(stringResource(R.string.steel_baseplate_dims), "${res.plateLength.toInt()} x ${res.plateWidth.toInt()} mm")
            ResultRow(stringResource(R.string.steel_thickness_mm), "${res.plateThickness.toInt()} mm")
            ResultRow(stringResource(R.string.steel_max_bearing_pressure), "${String.format("%.2f", res.maxBearingPressure)} MPa")
            ResultRow(stringResource(R.string.steel_min_bearing_pressure), "${String.format("%.2f", res.minBearingPressure)} MPa")
            ResultRow(stringResource(R.string.steel_concrete_capacity), "${String.format("%.2f", res.concreteCapacity)} MPa")
            ResultRow(stringResource(R.string.steel_effective_bearing_length), "${res.effectiveBearingLength.toInt()} mm")
            ResultRow(stringResource(R.string.steel_bolt_count), "${res.anchorBolts.numberOfBolts}")
            ResultRow(stringResource(R.string.steel_bolt_dia), "M${res.anchorBolts.boltDiameter.toInt()}")
            ResultRow(
                stringResource(R.string.steel_anchor_fabrication),
                if (LocaleHelper.isArabic()) res.anchorBolts.anchorFabrication.displayNameAr
                else res.anchorBolts.anchorFabrication.displayNameEn
            )
            ResultRow(stringResource(R.string.steel_anchor_hole_dia), "Ø${res.anchorBolts.holeDiameter.toInt()} mm")
            ResultRow(stringResource(R.string.steel_embedment_length), "${res.anchorBolts.embedmentLength.toInt()} mm")
            ResultRow(stringResource(R.string.steel_utilization_ratio), "${(res.utilizationRatio * 100).toInt()}%")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(stringResource(R.string.steel_tension_side), style = MaterialTheme.typography.bodyMedium)
                AppText(
                    if (res.tensionSide) stringResource(R.string.steel_yes) else stringResource(R.string.steel_no),
                    fontWeight = FontWeight.Bold,
                    color = if (res.tensionSide) Color(0xFFF57C00) else Color(0xFF2E7D32)
                )
            }
            AppText(if (res.isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe), color = urColor, fontWeight = FontWeight.Bold)

            if (res.warnings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_warnings), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                res.warnings.forEach { warning ->
                    AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00), modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Code notes: the basis each printed number comes from
            if (res.codeNotes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_code_notes), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                res.codeNotes.forEach { note ->
                    AppTextBlock(note, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Calculation formulas for eccentric base plate
            Spacer(modifier = Modifier.height(8.dp))
            AppText(stringResource(R.string.steel_calculation_formulas), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.secondary)
            FormulaText("f_max = P/(B×L) × (1 + 6e/L)")
            FormulaText("f_min = P/(B×L) × (1 - 6e/L)")
            FormulaText("φPp = φ × 0.85 × f'c × √(A2/A1) ≤ φ × 1.7 × f'c   φ = ${String.format("%.2f", res.bearingPhi)}")
            FormulaText("tp = λ × √(2 × Pu × momentFactor / (0.9 × Fy × B × L))")

            Spacer(modifier = Modifier.height(8.dp))
            AppButton(
                label = stringResource(R.string.pdf_report),
                testTag = "steel_export_pdf_base_plate_eccentric",
                onClick = {
                    // For eccentric, we need to cast or create a compatible result for PDF
                    viewModel.exportBasePlateToPdf(
                        context = context,
                        result = res as SteelBasePlateDesign.BasePlateResult,
                        colSection = colSection,
                        bf = bf.toDoubleOrNull() ?: 300.0,
                        dc = dc.toDoubleOrNull() ?: 300.0
                    ) { }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary),
                enabled = false
            )
        }
    }
}

// ===================== Pocket Base Plate Result Card =====================

@Composable
private fun BasePlatePocketResultCard(
    context: Context,
    viewModel: SteelViewModel,
    res: SteelBasePlateDesign.PocketBasePlateResult,
    colSection: String,
    bf: String,
    dc: String,
    selectedCode: DesignCode
) {
    if (res.refused) {
        BasePlateRefusalCard(res.warnings)
        return
    }
    val urColor = if (res.utilizationRatio <= 1.0) Color(0xFF2E7D32) else Color.Red
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.steel_baseplate_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            ResultRow(stringResource(R.string.steel_baseplate_dims), "${res.plateLength.toInt()} x ${res.plateWidth.toInt()} mm")
            ResultRow(stringResource(R.string.steel_thickness_mm), "${res.plateThickness.toInt()} mm")
            ResultRow(stringResource(R.string.steel_pocket_depth), "${res.pocket.pocketDepth.toInt()} mm")
            ResultRow(stringResource(R.string.steel_pocket_width), "${res.pocket.pocketWidth.toInt()} mm")
            ResultRow(stringResource(R.string.steel_pocket_length), "${res.pocket.pocketLength.toInt()} mm")
            ResultRow(stringResource(R.string.steel_concrete_cover), "${res.pocket.concreteCover.toInt()} mm")
            ResultRow(stringResource(R.string.steel_bolt_count), "${res.anchorBolts.numberOfBolts}")
            ResultRow(stringResource(R.string.steel_bolt_dia), "M${res.anchorBolts.boltDiameter.toInt()}")
            ResultRow(
                stringResource(R.string.steel_anchor_fabrication),
                if (LocaleHelper.isArabic()) res.anchorBolts.anchorFabrication.displayNameAr
                else res.anchorBolts.anchorFabrication.displayNameEn
            )
            ResultRow(stringResource(R.string.steel_anchor_hole_dia), "Ø${res.anchorBolts.holeDiameter.toInt()} mm")
            ResultRow(stringResource(R.string.steel_utilization_ratio), "${(res.utilizationRatio * 100).toInt()}%")
            AppText(if (res.isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe), color = urColor, fontWeight = FontWeight.Bold)

            if (res.warnings.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_warnings), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                res.warnings.forEach { warning ->
                    AppTextBlock(warning, fontSize = AppFontSize.Caption, color = Color(0xFFF57C00), modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Code notes: the basis each printed number comes from
            if (res.codeNotes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(stringResource(R.string.steel_code_notes), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.primary)
                res.codeNotes.forEach { note ->
                    AppTextBlock(note, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Calculation formulas for pocket base plate
            Spacer(modifier = Modifier.height(8.dp))
            AppText(stringResource(R.string.steel_calculation_formulas), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.secondary)
            FormulaText("tp = λ × √(2 × Pu / (0.9 × Fy × B × L))")
            FormulaText("Pocket depth = 1.5 × bolt diameter + 50 mm")

            Spacer(modifier = Modifier.height(8.dp))
            AppButton(
                label = stringResource(R.string.pdf_report),
                testTag = "steel_export_pdf_base_plate_pocket",
                onClick = {
                    viewModel.exportBasePlateToPdf(
                        context = context,
                        result = res as SteelBasePlateDesign.BasePlateResult,
                        colSection = colSection,
                        bf = bf.toDoubleOrNull() ?: 300.0,
                        dc = dc.toDoubleOrNull() ?: 300.0
                    ) { }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.PictureAsPdf,
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary),
                enabled = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelStructureAndBOMTab(
    viewModel: SteelViewModel,
    warehouseResult: SteelWarehouseAnalysisResult?,
    isLoading: Boolean
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var selectedSubTab by remember { mutableIntStateOf(0) }
    val subTabs = listOf(
        stringResource(R.string.steel_structural_visualization),
        stringResource(R.string.steel_bill_of_materials),
        stringResource(R.string.steel_moment_frame_analysis),
        stringResource(R.string.steel_shop_drawing)
    )

    val warehouseResultState by viewModel.warehouseResult.observeAsState()
    val finalResult = warehouseResult ?: warehouseResultState

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(40.dp), strokeWidth = 4.dp)
            }
        } else {
            ScrollableTabRow(selectedTabIndex = selectedSubTab, edgePadding = 16.dp) {
                subTabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedSubTab == index,
                        onClick = { selectedSubTab = index },
                        text = { AppText(title, fontSize = AppFontSize.Caption, role = AppTextRole.Caption) }
                    )
                }
            }

            when (selectedSubTab) {
                0 -> {
                    // Structural Visualization
                    val lastInputs = viewModel.getLastWarehouseInputs
                    SteelFrameVisualizer(
                        inputs = lastInputs,
                        result = finalResult,
                        memberUtilization = null, // no per-member utilization is produced by the warehouse analysis; do not fabricate one from weight
                        isSafe = finalResult?.safetyStatus ?: true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                1 -> {
                    // Bill of Materials
                    val lastInputs = viewModel.getLastWarehouseInputs
                    SteelBOMTable(
                        inputs = lastInputs,
                        result = finalResult,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                2 -> {
                    // Moment Frame Analysis
                    SteelMomentFrameAnalyzer(
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> {
                    // Shop Drawing
                    val dxfBlockedReason = if (finalResult != null) viewModel.dxfUnavailableReason() else null
                    val lastInputs = viewModel.getLastWarehouseInputs
                    val sectionName = finalResult?.mainFrame?.columnSection?.sectionName ?: stringResource(R.string.steel_no_section_entered)
                    SteelShopDrawingPreview(
                        sectionName = sectionName,
                        memberLengthMm = (lastInputs?.span ?: 20.0) * 1000.0, // span is stored in metres
                        utilizationRatio = null, // unavailable: warehouse analysis has no per-member ratio
                        isSafe = finalResult?.safetyStatus ?: true,
                        // The member's own DXF, from the same builder the member tab exports, drawn as the shape the
                        // member is. A shape the sheet cannot draw - a built-up section - is refused with its name
                        // beside the button, not exported as an I: the fallback is the defect this replaced.
                        onExportDxf = if (finalResult != null && dxfBlockedReason == null) {
                            { viewModel.exportToDxf(context) }
                        } else null,
                        dxfBlockedReason = dxfBlockedReason,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        SnackbarHost(snackbarHostState)
    }
}

@Composable
fun SteelResultCard(res: SteelMemberResult) {
    var showFormulas by remember { mutableStateOf(false) }
    // A member the code does not cover has no capacities, ratio or status to show: the card says it was not designed and why.
    res.refusal?.let { reason ->
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppText("Member not designed / العنصر غير مُصمَّم", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                AppText(reason)
            }
        }
        return
    }
    
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AppText(stringResource(R.string.steel_detailed_design_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                IconButton(onClick = { showFormulas = !showFormulas }) {
                    Icon(if (showFormulas) Icons.Default.VisibilityOff else Icons.Default.Functions, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            
            ResultRow(stringResource(R.string.steel_axial_capacity_label), "${String.format("%.1f", res.axialCapacity)} kN")
            if (showFormulas) FormulaText("\u03A6Pn = \u03A6 \u00B7 Fcr \u00B7 Ag")
            
            ResultRow(stringResource(R.string.steel_moment_capacity_label), "${String.format("%.1f", res.flexuralCapacity)} kN.m")
            if (showFormulas) FormulaText("\u03A6Mn = \u03A6 \u00B7 Fy \u00B7 Zx")
            
            ResultRow(stringResource(R.string.steel_shear_capacity_label), "${String.format("%.1f", res.shearCapacity)} kN")
            if (showFormulas) FormulaText("\u03A6Vn = \u03A6 \u00B7 0.6 \u00B7 Fy \u00B7 Aw")
            
            ResultRow(stringResource(R.string.steel_utilization_ratio_label), "${(res.utilizationRatio * 100).toInt()}%")
            ResultRow(
                stringResource(R.string.status),
                stringResource(if (res.isSafe) R.string.steel_status_safe else R.string.steel_status_unsafe)
            )

            // A check that did not run is stated, not left out. No service load is an input on this page, so a
            // deflection row here would print 0.0 mm against the allowable and read as a pass over nothing.
            val memberDeflection = res.deflectionCheck
            if (memberDeflection != null) {
                ResultRow(
                    stringResource(R.string.steel_deflection),
                    "${String.format("%.1f", memberDeflection.calculatedDeflection)} / " +
                        "${String.format("%.1f", memberDeflection.allowableDeflection)} mm"
                )
            } else {
                AppTextBlock(
                    LocaleHelper.text(
                        com.civileg.app.domain.entities.SteelDeflectionNotes.NOT_RUN_AR,
                        com.civileg.app.domain.entities.SteelDeflectionNotes.NOT_RUN_EN
                    ),
                    fontSize = AppFontSize.Caption,
                    color = Color(0xFFF57C00),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            // The end connection the engine designed is part of this result: it is what the drawing below shows, and a
            // connection that cannot carry the end force is a member that cannot. Its verdict and its own notes were
            // composed by the engine and read by nothing, so a failed connection reached the drawing and stopped there.
            res.connectionDesign?.let { conn ->
                Spacer(modifier = Modifier.height(4.dp))
                val isArabicPage = LocaleHelper.isArabic()
                val unchecked = if (isArabicPage) conn.uncheckedChecks else conn.uncheckedChecksEn
                ResultRow(
                    stringResource(R.string.steel_connection_design),
                    ConnectionReportNotes.verdict(
                        conn.capacity,
                        conn.appliedForce,
                        conn.isSafe,
                        stringResource(R.string.steel_status_safe),
                        stringResource(R.string.steel_status_unsafe),
                        safeWithGapText = stringResource(R.string.steel_status_safe_partial),
                        // The capacity above is not a whole verdict when a check did not run: the line says which,
                        // in the page's own language, and the reason follows with the notes.
                        gapText = if (unchecked.isEmpty()) "" else stringResource(
                            R.string.steel_connection_checks_did_not_run,
                            unchecked.size,
                            ConnectionReportNotes.labels(unchecked)
                        )
                    )
                )
                // One language per page, through the same rule the report uses, so the card and the PDF cannot diverge.
                EngineWarningsCard(
                    ConnectionReportNotes.forPage(
                        conn.warnings + conn.uncheckedChecks,
                        conn.warningsEn + conn.uncheckedChecksEn,
                        isArabicPage
                    )
                )
            }
        }
    }
}

@Composable
fun FormulaText(formula: String) {
    AppText(
        text = formula,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
    )
}


@Composable
private fun SteelModuleSectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(id = iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun SteelInputField(value: String, label: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    // An English label reads left-to-right and sits on the left even inside the Arabic (RTL) screen; Arabic labels keep the screen direction.
    val latinLabel = (label.firstOrNull { it.isLetter() }?.code ?: 0x600) < 0x590
    val direction = if (latinLabel) androidx.compose.ui.unit.LayoutDirection.Ltr else androidx.compose.ui.platform.LocalLayoutDirection.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { AppText(label, fontSize = AppFontSize.Small) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium)
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}
}

@Composable
private fun UtilizationBar(label: String, utilization: Double) {
    val pct = utilization.coerceIn(0.0, 5.0).toFloat()
    val barColor = when {
        utilization < 0.85f -> Color(0xFF43A047)
        utilization <= 1.0f -> Color(0xFFFFA000)
        else -> Color(0xFFE53935)
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AppText("$label — ${stringResource(R.string.steel_utilization_ratio)}", fontSize = AppFontSize.Small)
            AppText("${String.format("%.0f", utilization * 100)}%", fontSize = AppFontSize.Small, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(pct / 5f)
                    .height(6.dp)
                    .background(barColor, RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
/**
 * What the friction-class picker shows: the class and the coefficient the engine holds for it, and nothing else. The
 * descriptive gloss a friction class carries in its code is deliberately absent: neither AISC 360 Table J3.8, which
 * the engine cites for these coefficients, nor a printed ECP friction table is available to this change, and a class
 * description written from memory would read right and be wrong. The stored value stays the identifier, so a saved
 * design keeps reloading.
 */
private fun frictionClassLabel(cls: String): String = stringResource(
    when (cls) {
        "CLASS_B" -> R.string.steel_friction_class_b
        "CLASS_C" -> R.string.steel_friction_class_c
        else -> R.string.steel_friction_class_a
    }
)

@Composable
fun PropertyLine(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(modifier = Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        AppText(label, fontSize = AppFontSize.Caption, color = Color.Gray)
        Spacer(Modifier.weight(1f))
        AppText(value, fontSize = AppFontSize.Caption, fontWeight = FontWeight.Bold)
    }
}
}

private fun Color.toArgbInt(): Int {
    return android.graphics.Color.argb(
        (alpha * 255).toInt(),
        (red * 255).toInt(),
        (green * 255).toInt(),
        (blue * 255).toInt()
    )
}

// ============================================================================
// STAGE 1: ENHANCED STRUCTURAL VISUALIZATION (Front / Side / Plan / 3D)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelFrameVisualizer(
    inputs: SteelWarehouseInputs?,
    result: SteelWarehouseAnalysisResult?,
    memberUtilization: Double? = null, // null = unavailable (never shown as 0%)
    isSafe: Boolean = true,
    modifier: Modifier = Modifier
) {
    var viewMode by remember { mutableIntStateOf(0) }
    // The canvas prints its own titles and a DrawScope is not a composable scope, so they are resolved here.
    val frontElevationTitle = stringResource(R.string.steel_draw_front_elevation)
    val sideElevationTitle = stringResource(R.string.steel_draw_side_elevation)
    val planViewTitle = stringResource(R.string.steel_draw_plan_view)
    val perspectiveTitle = stringResource(R.string.steel_draw_3d_perspective)
    val viewModes = listOf(
        stringResource(R.string.steel_view_front_elevation),
        stringResource(R.string.steel_view_side_elevation),
        stringResource(R.string.steel_view_plan),
        stringResource(R.string.steel_view_3d_perspective)
    )

    Column(modifier = modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_structural_visualization), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))

        ScrollableTabRow(selectedTabIndex = viewMode, edgePadding = 16.dp) {
            viewModes.forEachIndexed { index, title ->
                Tab(
                    selected = viewMode == index,
                    onClick = { viewMode = index },
                    text = { AppText(title, fontSize = AppFontSize.Tiny, role = AppTextRole.Caption) }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().height(400.dp),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f

                val inputs = inputs ?: SteelWarehouseInputs(
                    span = 20.0, length = 60.0, eaveHeight = 6.0, ridgeHeight = 9.0,
                    baySpacing = 6.0, slope = 0.17,
                    deadLoad = SteelWarehouseInputs.DEFAULT_DEAD_LOAD_KN_M2,
                    claddingWeight = SteelWarehouseInputs.DEFAULT_CLADDING_WEIGHT_KN_M2,
                    liveLoad = SteelWarehouseInputs.DEFAULT_LIVE_LOAD_KN_M2
                )
                val spanPx = ((inputs.span * 8.0).toFloat()).coerceIn(100f, w - 100f)
                val heightPx = ((inputs.eaveHeight * 25.0).toFloat()).coerceIn(80f, h - 100f)
                val ridgePx = heightPx + (spanPx / 2f * inputs.slope.toFloat() * 25f).coerceAtLeast(0f)

                val urColor = if (isSafe) Color(0xFF2E7D32) else Color.Red

                when (viewMode) {
                    0 -> { // Front Elevation
                        // Ground line
                        drawLine(Color(0xFF4A5568), Offset(50f, cy + 80f), Offset(w - 50f, cy + 80f), 3f)

                        // Left column
                        drawLine(urColor, Offset(cx - spanPx / 2, cy + 80f), Offset(cx - spanPx / 2, cy + 80f - heightPx), 6f)
                        // Right column
                        drawLine(urColor, Offset(cx + spanPx / 2, cy + 80f), Offset(cx + spanPx / 2, cy + 80f - heightPx), 6f)

                        // Rafters
                        drawLine(urColor, Offset(cx - spanPx / 2, cy + 80f - heightPx), Offset(cx, cy + 80f - ridgePx), 5f)
                        drawLine(urColor, Offset(cx + spanPx / 2, cy + 80f - heightPx), Offset(cx, cy + 80f - ridgePx), 5f)

                        // Dimension lines
                        drawLine(Color.Gray, Offset(cx - spanPx / 2 - 30f, cy + 80f + 30f), Offset(cx + spanPx / 2 + 30f, cy + 80f + 30f), 2f)
                        drawText(text = "${inputs.span.toInt()}m", offset = Offset(cx - 20f, cy + 80f + 35f), fontSize = 12f, color = Color.Gray)

                        drawText(text = frontElevationTitle, offset = Offset(cx - 60f, 40f), fontSize = 16f, fontWeight = FontWeight.Bold, color = urColor)
                        drawText(text = "Eave: ${inputs.eaveHeight.toInt()}m", offset = Offset(cx - spanPx / 2 - 70f, cy + 80f - heightPx / 2), fontSize = 11f, color = Color.Gray)
                    }

                    1 -> { // Side Elevation
                        // Ground line
                        drawLine(Color(0xFF4A5568), Offset(50f, cy + 80f), Offset(w - 50f, cy + 80f), 3f)

                        // Columns along length
                        val bayCount = (inputs.length / inputs.baySpacing).toInt().coerceAtLeast(1)
                        val bayPx = (w - 200f) / bayCount.coerceAtLeast(1)

                        repeat(bayCount + 1) { i ->
                            val x = 100f + i * bayPx
                            drawLine(urColor, Offset(x, cy + 80f), Offset(x, cy + 80f - heightPx), 5f)
                        }

                        // Rofline (simplified - flat or slight slope)
                        val roofH = heightPx * 0.9f
                        repeat(bayCount) { i ->
                            val x1 = 100f + i * bayPx
                            val x2 = 100f + (i + 1) * bayPx
                            drawLine(urColor, Offset(x1, cy + 80f - heightPx), Offset(x2, cy + 80f - roofH), 4f)
                        }

                        drawText(text = sideElevationTitle, offset = Offset(cx - 60f, 40f), fontSize = 16f, fontWeight = FontWeight.Bold, color = urColor)
                        drawText(text = "Length: ${inputs.length.toInt()}m  Bays: $bayCount", offset = Offset(cx - 80f, cy + 80f + 40f), fontSize = 12f, color = Color.Gray)
                    }

                    2 -> { // Plan View
                        // Building footprint
                        val planW = ((inputs.length * 6.0).toFloat()).coerceIn(100f, w - 100f)
                        val planD = ((inputs.span * 6.0).toFloat()).coerceIn(80f, h - 100f)
                        drawRoundRect(Color.Gray.copy(alpha = 0.2f), Offset(cx - planW / 2, cy - planD / 2), Size(planW, planD), cornerRadius = CornerRadius(4f))

                        // Grid lines (bays)
                        val bayCount = (inputs.length / inputs.baySpacing).toInt().coerceAtLeast(1)
                        val bayPx = planW / bayCount.coerceAtLeast(1).toFloat()
                        repeat(bayCount - 1) { i ->
                            val x = cx - planW / 2 + (i + 1) * bayPx
                            drawLine(Color.Gray.copy(alpha = 0.4f), Offset(x, cy - planD / 2), Offset(x, cy + planD / 2), strokeWidth = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f)))
                        }

                        // Columns (small squares)
                        repeat(bayCount + 1) { i ->
                            val x = cx - planW / 2 + i * bayPx
                            drawRect(urColor, Offset(x - 6f, cy - planD / 2 - 6f), Size(12f, 12f))
                            drawRect(urColor, Offset(x - 6f, cy + planD / 2 - 6f), Size(12f, 12f))
                        }

                        drawText(text = planViewTitle, offset = Offset(cx - 70f, 40f), fontSize = 16f, fontWeight = FontWeight.Bold, color = urColor)
                        drawText(text = "${inputs.length.toInt()}m × ${inputs.span.toInt()}m", offset = Offset(cx - 40f, cy + planD / 2 + 25f), fontSize = 12f, color = Color.Gray)
                    }

                    else -> { // 3D Perspective (simplified wireframe)
                        // Draw a simple 3D box representation
                        val boxW = ((inputs.length * 5.0).toFloat()).coerceIn(120f, w - 100f)
                        val boxD = ((inputs.span * 5.0).toFloat()).coerceIn(100f, h - 120f)
                        val boxH = heightPx * 0.8f

                        val offsetX = 40f
                        val offsetY = 60f

                        // Back face
                        drawRoundRect(Color.Gray.copy(alpha = 0.15f), Offset(cx - boxW / 2 + offsetX, cy - boxH / 2 - offsetY), Size(boxW, boxH), cornerRadius = CornerRadius(4f))
                        // Front face (offset)
                        drawRoundRect(Color.Gray.copy(alpha = 0.3f), Offset(cx - boxW / 2, cy - boxH / 2), Size(boxW, boxH), cornerRadius = CornerRadius(4f))

                        // Connecting lines (depth)
                        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(cx - boxW / 2 + offsetX, cy - boxH / 2 - offsetY), Offset(cx - boxW / 2, cy - boxH / 2), 2f)
                        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(cx + boxW / 2 + offsetX, cy - boxH / 2 - offsetY), Offset(cx + boxW / 2, cy - boxH / 2), 2f)
                        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(cx - boxW / 2 + offsetX, cy + boxH / 2 - offsetY), Offset(cx - boxW / 2, cy + boxH / 2), 2f)
                        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(cx + boxW / 2 + offsetX, cy + boxH / 2 - offsetY), Offset(cx + boxW / 2, cy + boxH / 2), 2f)

                        // Roof slope lines
                        drawLine(urColor, Offset(cx - boxW / 2, cy - boxH / 2), Offset(cx, cy - boxH / 2 - 30f), 3f)
                        drawLine(urColor, Offset(cx + boxW / 2, cy - boxH / 2), Offset(cx, cy - boxH / 2 - 30f), 3f)

                        drawText(text = perspectiveTitle, offset = Offset(cx - 90f, 40f), fontSize = 14f, fontWeight = FontWeight.Bold, color = urColor)
                    }
                }

                // Utilization indicator
                drawRoundRect(
                    if (memberUtilization == null) Color.Gray.copy(alpha = 0.2f) else if (memberUtilization <= 1.0) Color(0xFF2E7D32).copy(alpha = 0.2f) else Color.Red.copy(alpha = 0.2f),
                    Offset(16f, h - 40f),
                    Size(120f, 20f),
                    cornerRadius = CornerRadius(10f)
                )
                drawText(
                    text = if (memberUtilization != null) "Utilization: ${(memberUtilization * 100).toInt()}%" else "Utilization: unavailable",
                    offset = Offset(24f, h - 26f),
                    fontSize = 12f,
                    color = if (memberUtilization == null) Color.Gray else if (memberUtilization <= 1.0) Color(0xFF2E7D32) else Color.Red
                )
            }
        }
    }
}

// ============================================================================
// STAGE 1: ENHANCED CONNECTION DETAIL VISUALIZER
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelConnectionDetailVisualizer(
    boltRes: BoltDesignResult?,
    weldRes: WeldDesignResult?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_connection_details), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (boltRes != null) {
                ConnectionDetailPanel(
                    title = stringResource(R.string.steel_bolted_connection),
                    icon = Icons.Default.Build,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                    items = listOf(
                        stringResource(R.string.steel_bolt_dia) to "M${boltRes.boltDiameter.toInt()}",
                        stringResource(R.string.steel_bolt_count) to "${boltRes.numberOfBolts}",
                        stringResource(R.string.steel_shear_capacity_label) to "${String.format("%.1f", boltRes.shearCapacity)} kN",
                        stringResource(R.string.steel_bearing_capacity) to "${String.format("%.1f", boltRes.bearingCapacity)} kN",
                        stringResource(R.string.steel_tension_capacity) to "${String.format("%.1f", boltRes.tensionCapacity)} kN",
                        stringResource(R.string.steel_utilization_ratio) to "${(boltRes.utilizationRatio * 100).toInt()}%"
                    ),
                    isSafe = boltRes.isSafe
                )
            }

            if (weldRes != null) {
                ConnectionDetailPanel(
                    title = stringResource(R.string.steel_welded_connection),
                    icon = Icons.Default.Build,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    items = listOf(
                        stringResource(R.string.steel_weld_size_label) to "${weldRes.weldSize.toInt()} mm",
                        stringResource(R.string.steel_weld_throat_area) to "${String.format("%.1f", weldRes.throatArea)} mm²",
                        stringResource(R.string.steel_weld_capacity) to "${String.format("%.1f", weldRes.capacity)} kN",
                        stringResource(R.string.steel_weld_electrode) to weldRes.electrodeType.displayName,
                        stringResource(R.string.steel_utilization_ratio) to "${(weldRes.utilizationRatio * 100).toInt()}%"
                    ),
                    isSafe = weldRes.isSafe
                )
            }
        }

        // Visual connection drawing
        if (boltRes != null || weldRes != null) {
            Card(
                modifier = Modifier.fillMaxWidth().height(200.dp).padding(vertical = 8.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
            ) {
                ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    val w = size.width
                    val h = size.height
                    val cx = w / 2f
                    val cy = h / 2f

                    // Member plates
                    drawRect(Color(0xFF4A5568), Offset(cx - 140f, cy - 60f), Size(280f, 40f)) // Top plate
                    drawRect(Color(0xFF4A5568), Offset(cx - 140f, cy + 20f), Size(280f, 40f)) // Bottom plate

                    boltRes?.let { res ->
                        val r = (res.boltDiameter.toFloat() / 3f).coerceIn(4f, 10f)
                        val numRows = if (res.boltPattern == BoltPattern.DOUBLE_ROW) 2 else 1
                        val boltsPerRow = res.numberOfBolts / numRows.coerceAtLeast(1)
                        val spacing = 160f / max(boltsPerRow - 1, 1)

                        for (row in 0 until numRows) {
                            val y = cy + (if (row == 0) -25f else 25f)
                            for (i in 0 until boltsPerRow) {
                                val x = cx - 80f + i * spacing
                                drawCircle(Color(0xFFF39C12), r, Offset(x, y))
                                drawCircle(Color.Black.copy(alpha = 0.3f), r * 0.6f, Offset(x, y)) // Bolt head
                            }
                        }

                        // Weld lines
                        drawLine(Color(0xFFE74C3C), Offset(cx - 140f, cy - 58f), Offset(cx + 140f, cy - 58f), 3f)
                        drawLine(Color(0xFFE74C3C), Offset(cx - 140f, cy + 58f), Offset(cx + 140f, cy + 58f), 3f)
                    }

                    weldRes?.let { res ->
                        val s = res.weldSize.toFloat() / 2f
                        drawLine(Color(0xFFE74C3C), Offset(cx - 120f, cy - 20f), Offset(cx + 120f, cy - 20f), s * 2f)
                        drawLine(Color(0xFFE74C3C), Offset(cx - 120f, cy + 20f), Offset(cx + 120f, cy + 20f), s * 2f)
                        drawLine(Color(0xFFE74C3C), Offset(cx - 120f, cy - 20f), Offset(cx - 120f, cy + 20f), s * 2f)
                        drawLine(Color(0xFFE74C3C), Offset(cx + 120f, cy - 20f), Offset(cx + 120f, cy + 20f), s * 2f)
                    }

                    drawText(text = "CONNECTION DETAIL", offset = Offset(cx - 60f, 30f), fontSize = 14f, fontWeight = FontWeight.Bold, color = Color(0xFFE0E0E0))
                }
            }
        }
    }
}

@Composable
private fun ConnectionDetailPanel(
    title: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    items: List<Pair<String, String>>,
    isSafe: Boolean
) {
    Card(
        modifier = modifier.fillMaxWidth().padding(4.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                AppText(title, fontWeight = FontWeight.Bold, color = color, fontSize = AppFontSize.Medium)
            }
            Divider()
            items.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText(label, fontSize = AppFontSize.Caption, color = Color(0xFF94A3B8))
                    AppText(value, fontSize = AppFontSize.Caption, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            AppText(
                if (isSafe) stringResource(R.string.steel_status_safe) else stringResource(R.string.steel_status_unsafe),
                fontSize = AppFontSize.Tiny,
                fontWeight = FontWeight.Bold,
                color = if (isSafe) Color(0xFF2E7D32) else Color.Red
            )
        }
    }
}

// ============================================================================
// STAGE 2: STEEL BILL OF MATERIALS (BOM) TABLE
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelBOMTable(
    inputs: SteelWarehouseInputs?,
    result: SteelWarehouseAnalysisResult?,
    modifier: Modifier = Modifier
) {
    // No placeholder inputs or result: without a real analysis there is no BOM.
    if (inputs == null || result == null) {
        AppText(
            "Bill of materials unavailable: run the warehouse analysis first.",
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.fillMaxWidth().padding(12.dp)
        )
        return
    }
    // SteelWarehouseAnalysisResult.totalWeight is in tons.
    val totalWeightKg = result.totalWeight * 1000.0

    Column(modifier = modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_bill_of_materials), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))

        // A LazyColumn here would sit inside the verticalScroll Column of
        // SteelStructureAndBOMTab and crash ("infinity maximum height
        // constraints"). The BOM is a short fixed list, so a plain Column is enough.
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AppText(stringResource(R.string.steel_bom_item), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                AppText(stringResource(R.string.steel_bom_quantity), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                AppText(stringResource(R.string.steel_bom_weight), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                AppText(stringResource(R.string.steel_bom_section), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Divider()

            BOMRow(
                item = stringResource(R.string.steel_bom_columns),
                quantity = "${Math.round(inputs.length / inputs.baySpacing).toInt().coerceAtLeast(1) + 1}",
                weight = stringResource(R.string.steel_not_itemised),
                section = result.mainFrame.columnSection?.sectionName ?: stringResource(R.string.steel_not_designed)
            )

            BOMRow(
                item = stringResource(R.string.steel_bom_rafters),
                quantity = "${Math.round(inputs.length / inputs.baySpacing).toInt().coerceAtLeast(1) + 1}",
                weight = stringResource(R.string.steel_not_itemised),
                section = result.mainFrame.rafterSection.sectionName
            )

            BOMRow(
                item = stringResource(R.string.steel_bom_purlins),
                quantity = "${result.secondaryMembers.purlinCount}",
                weight = stringResource(R.string.steel_not_itemised),
                section = result.secondaryMembers.purlinSection?.sectionName ?: stringResource(R.string.steel_not_designed)
            )

            Divider()

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(stringResource(R.string.steel_bom_total), fontWeight = FontWeight.ExtraBold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
                AppText("${String.format("%.1f", totalWeightKg)} kg", fontWeight = FontWeight.ExtraBold, fontSize = AppFontSize.Body, color = Color(0xFF1E3A8A))
            }
        }
    }
}

@Composable
private fun BOMRow(item: String, quantity: String, weight: String, section: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            AppText(item, fontSize = AppFontSize.Medium, color = Color(0xFF1E293B))
        }
        Column {
            AppText(quantity, fontSize = AppFontSize.Small, fontWeight = FontWeight.Medium, color = Color(0xFF64748B))
        }
        Column {
            AppText(weight, fontSize = AppFontSize.Small, fontWeight = FontWeight.Medium, color = Color(0xFF64748B))
        }
        Column {
            AppText(section, fontSize = AppFontSize.Small, fontWeight = FontWeight.Medium, color = Color(0xFF64748B))
        }
    }
}

// ============================================================================
// STAGE 3: MOMENT RESISTING FRAME ANALYSIS
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelMomentFrameAnalyzer(
    spanM: Double = 20.0,
    heightM: Double = 6.0,
    storyCount: Int = 2,
    lateralLoadKnM2: Double = 1.5,
    modifier: Modifier = Modifier
) {
    val storyHeightPx = 120f
    val spanPx = 300f
    val cx = 200f

    // Simplified moment distribution (triangular for wind)
    val moments = mutableListOf<Double>()
    val shears = mutableListOf<Double>()
    var cumulativeShear = 0.0
    for (i in storyCount downTo 1) {
        val storyLoad = lateralLoadKnM2 * spanM * heightM
        cumulativeShear += storyLoad
        shears.add(cumulativeShear)
        moments.add(cumulativeShear * heightM * 0.5)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_moment_frame_analysis), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SteelInputField(spanM.toString(), stringResource(R.string.steel_span_m), {}, Modifier.weight(1f))
            SteelInputField(heightM.toString(), stringResource(R.string.steel_height_m), {}, Modifier.weight(1f))
            SteelInputField(storyCount.toString(), " Floors", {}, Modifier.weight(1f))
            SteelInputField(lateralLoadKnM2.toString(), " Wind (kN/m²)", {}, Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Moment diagram visualization
        Card(
            modifier = Modifier.fillMaxWidth().height(300.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val w = size.width
                val h = size.height
                val pad = 60f
                val plotW = w - 2 * pad
                val plotH = h - 2 * pad

                // Ground line
                drawLine(Color(0xFF4A5568), Offset(pad, h - pad), Offset(w - pad, h - pad), 3f)

                // Frame columns
                drawLine(Color(0xFF2196F3), Offset(pad + 40f, h - pad), Offset(pad + 40f, pad), 5f)
                drawLine(Color(0xFF2196F3), Offset(pad + 40f + spanPx, h - pad), Offset(pad + 40f + spanPx, pad), 5f)

                // Beams
                repeat(storyCount) { i ->
                    val y = h - pad - (i + 1) * storyHeightPx
                    drawLine(Color(0xFF2196F3), Offset(pad + 40f, y), Offset(pad + 40f + spanPx, y), 4f)
                }

                // Moment diagram (simplified - parabolic curve)
                val maxMoment = moments.maxOrNull() ?: 0.0
                val momentColor = Color(0xFFFFA726)
                repeat(storyCount) { i ->
                    val y = h - pad - (i + 1) * storyHeightPx
                    val momentHeight = if (maxMoment > 0.0) (moments[i] / maxMoment * 60.0).toFloat() else 0f
                    drawArc(
                        color = momentColor,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(pad + 40f - momentHeight, y - momentHeight),
                        size = Size(momentHeight * 2, momentHeight * 2),
                        style = Stroke(3f)
                    )
                }

                // Labels
                drawText(text = "MOMENT DIAGRAM (kN·m)", offset = Offset(pad + 20f, 30f), fontSize = 14f, fontWeight = FontWeight.Bold, color = Color(0xFFFFA726))
                drawText(text = "Max: ${String.format("%.1f", maxMoment)} kN·m", offset = Offset(pad + 20f, h - pad + 20f), fontSize = 12f, color = Color.Gray)
                drawText(text = "${spanM.toInt()}m", offset = Offset(pad + 40f + spanPx / 2 - 15f, h - pad + 15f), fontSize = 11f, color = Color.Gray)

                for (i in 0 until storyCount) {
                    drawText(text = "${(i + 1)}", offset = Offset(pad + 10f, h - pad - (i + 1) * storyHeightPx - 8f), fontSize = 10f, color = Color(0xFF94A3B8))
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Results summary
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            ResultRow(stringResource(R.string.steel_max_moment), "${String.format("%.1f", moments.maxOrNull() ?: 0.0)} kN·m")
            ResultRow(stringResource(R.string.steel_max_shear), "${String.format("%.1f", shears.maxOrNull() ?: 0.0)} kN")
            ResultRow(stringResource(R.string.steel_story_count), storyCount.toString())
            ResultRow(stringResource(R.string.steel_frame_type), stringResource(R.string.steel_moment_resisting_frame))
        }
    }
}

// ============================================================================
// Stage 4: Shop Drawing Export Preview (placeholder for DXF/CNC)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SteelShopDrawingPreview(
    sectionName: String,
    memberLengthMm: Double,
    utilizationRatio: Double?, // null = unavailable
    isSafe: Boolean,
    /**
     * Export the same member the preview draws, or null when there is nothing to export. Null disables the
     * button: a control that is enabled and does nothing is worse than a disabled one, because the engineer
     * reads a tap that produced no file as a failed export rather than as an absent feature.
     */
    onExportDxf: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Why the DXF cannot be exported, when it cannot: printed under the buttons, because a grey button with no reason is the same silent refusal. */
    dxfBlockedReason: String? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AppText(stringResource(R.string.steel_shop_drawing), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E)),
            shape = RoundedCornerShape(12.dp)
        ) {
            ComposeCanvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f

                // Member profile (I-section schematic)
                val urColor = if (isSafe) Color(0xFF2E7D32) else Color.Red

                // Top flange
                drawRect(urColor, Offset(cx - 90f, cy - 100f), Size(180f, 12f))
                // Web
                drawRect(urColor, Offset(cx - 8f, cy - 94f), Size(16f, 188f))
                // Bottom flange
                drawRect(urColor, Offset(cx - 90f, cy + 88f), Size(180f, 12f))

                // Dimensions
                drawLine(Color.Gray, Offset(cx - 100f, cy - 110f), Offset(cx + 100f, cy - 110f), 1f)
                drawText(text = sectionName, offset = Offset(cx - 40f, cy - 115f), fontSize = 12f, color = Color.Gray)

                drawLine(Color.Gray, Offset(cx - 100f, cy + 100f), Offset(cx + 100f, cy + 100f), 1f)
                drawText(text = "${memberLengthMm.toInt()} mm", offset = Offset(cx - 40f, cy + 105f), fontSize = 12f, color = Color.Gray)

                // Bolt holes (simulated)
                drawCircle(Color(0xFF374151), 5f, Offset(cx - 30f, cy - 60f))
                drawCircle(Color(0xFF374151), 5f, Offset(cx + 30f, cy - 60f))
                drawCircle(Color(0xFF374151), 5f, Offset(cx - 30f, cy + 60f))
                drawCircle(Color(0xFF374151), 5f, Offset(cx + 30f, cy + 60f))

                // Title block
                drawRoundRect(Color(0xFF0F172A), Offset(16f, h - 40f), Size(w - 32f, 24f), cornerRadius = CornerRadius(4f))
                drawText(text = "SHOP DRAWING - $sectionName", offset = Offset(24f, h - 26f), fontSize = 11f, color = Color.White)
                drawText(text = if (utilizationRatio != null) "Utilization: ${(utilizationRatio * 100).toInt()}%" else "Utilization: unavailable", offset = Offset(w - 120f, h - 26f), fontSize = 11f, color = if (utilizationRatio == null) Color.Gray else if (isSafe) Color(0xFF2E7D32) else Color.Red)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppButton(
                label = stringResource(R.string.steel_export_dxf),
                onClick = { onExportDxf?.invoke() },
                modifier = Modifier.weight(0.5f),
                containerOverride = MaterialTheme.colorScheme.secondary,
                contentOverride = onColorFor(MaterialTheme.colorScheme.secondary),
                enabled = onExportDxf != null
            )
            AppButton(
                label = stringResource(R.string.steel_export_cnc),
                onClick = {},
                modifier = Modifier.weight(0.5f),
                enabled = false
            )
        }
        if (dxfBlockedReason != null) {
            Spacer(modifier = Modifier.height(6.dp))
            AppText(
                dxfBlockedReason,
                fontSize = AppFontSize.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun DrawScope.drawText(
    text: String,
    offset: Offset,
    fontSize: Float = 12f,
    color: Color = Color.White,
    fontWeight: FontWeight = FontWeight.Normal
) {
    val paint = android.graphics.Paint().apply {
        textSize = fontSize * density
        this.color = color.toArgb()
        isAntiAlias = true
        if (fontWeight == FontWeight.Bold) {
            isFakeBoldText = true
        }
    }
    drawContext.canvas.nativeCanvas.drawText(text, offset.x, offset.y, paint)
}

/**
 * The connection choices the steel section page offers, in the order it shows them.
 *
 * NOT KNOWN is first and it is the page's opening state. Bolted and hybrid connections are deliberately absent: the
 * bolt diameter, the number of bolts and the pattern decide the net area and the shear-lag factor, this page collects
 * none of them, and a choice that supplied them from anywhere but the user would be designing the member on a
 * connection nobody stated. Those two families stay refused until the page has their numbers.
 */
const val STEEL_CONNECTION_NOT_KNOWN = 0
const val STEEL_CONNECTION_WELDED = 1
const val STEEL_CONNECTION_PRESSED = 2

val STEEL_CONNECTION_CHOICES: List<Pair<Int, Int>> = listOf(
    STEEL_CONNECTION_NOT_KNOWN to R.string.steel_conn_not_known,
    STEEL_CONNECTION_WELDED to R.string.steel_conn_welded,
    STEEL_CONNECTION_PRESSED to R.string.steel_conn_pressed
)

/** The label for a choice, falling back to NOT KNOWN so an unknown index can never read as a connection. */
fun steelConnectionChoiceLabel(choice: Int): Int =
    STEEL_CONNECTION_CHOICES.firstOrNull { it.first == choice }?.second ?: R.string.steel_conn_not_known

/**
 * The connection the page hands the tension design for a choice, or null for NOT KNOWN.
 *
 * The welded and pressed branches of the tension design read no geometry at all: calculateNetArea returns An = Ag with
 * U = 1.0 and calculateBlockShear returns +infinity for both, so no field below reaches a number. They are written as
 * zero and "not recorded" rather than as a plausible 6 mm fillet, so that nothing in this object can be mistaken for a
 * weld or a press the user chose. What the design rests on is printed on the page, next to the choice.
 */
fun steelSectionConnection(choice: Int): SteelMemberConnection? = when (choice) {
    STEEL_CONNECTION_WELDED -> SteelMemberConnection(
        type = ConnectionType.Welded(
            weldType = WeldType.FILLET,
            weldSize = 0.0,
            weldLength = 0.0,
            electrodeType = ElectrodeType.E70XX
        )
    )
    STEEL_CONNECTION_PRESSED -> SteelMemberConnection(
        type = ConnectionType.Pressed(
            pressForce = 0.0,
            contactArea = 0.0,
            surfaceTreatment = "not recorded"
        )
    )
    else -> null
}
