package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.compose.components.localizedCheckName
import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.entities.DesignCode

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.StrapFootingSteelBasis
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.drawings.ProfessionalStrapFootingDrawing
import com.civileg.app.ui.compose.components.drawings.strapFootingDrawingSummary
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.ExportUtils
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.StrapFootingViewModel
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import kotlinx.coroutines.launch
import kotlin.math.max
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.utils.LocaleHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StrapFootingScreen(
    viewModel: StrapFootingViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val result by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val error by viewModel.error.observeAsState()
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }
    val context = LocalContext.current

    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    var selectedViewMode by remember { mutableStateOf(0) }
    // Card height per view. "All" stacks plan, section, detail and a 5-row table; in 400 dp the table was clipped.
    val wRatio = config.screenWidthDp / 360f
    val drawingHeight = when (selectedViewMode) {
        1 -> (350 * wRatio).toInt().coerceIn(250, 450)
        2 -> (320 * wRatio).toInt().coerceIn(220, 420)
        3 -> (400 * wRatio).toInt().coerceIn(300, 520)
        else -> (640 * wRatio).toInt().coerceIn(560, 900)
    }

    var col1Load by remember { mutableStateOf("1200") }
    var col2Load by remember { mutableStateOf("1800") }
    var distance by remember { mutableStateOf("5.0") }
    var col1W by remember { mutableStateOf("300") }
    var col1D by remember { mutableStateOf("600") }
    var col2W by remember { mutableStateOf("300") }
    var col2D by remember { mutableStateOf("700") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var strapWidth by remember { mutableStateOf("400") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var barDia by remember { mutableStateOf("18") }
    // ECP is designed on a typed cover here - this page collects no ECP exposure class or environment row - so it keeps
    // the 75 the page has always offered. SBC and ACI take the cover from the exposure answer, so their field starts blank:
    // a prefilled number would be the typed number winning every time and the answer would never be read.
    var cover by remember(selectedCode) {
        mutableStateOf(if (selectedCode == DesignCode.ECP) "75" else "")
    }
    // The exposure answer for SBC and ACI, in the terms their table prints the question - the conditions, not a row
    // number. Keyed on the code like the cover above, so an answer taken for one code is never carried into another.
    var exposureChoice by remember(selectedCode) {
        mutableStateOf<com.civileg.app.domain.calculations.exposure.ExposureChoice?>(null)
    }
    // An edited input makes the shown result stale: drop it so it cannot be read, exported or saved as the new case.
    LaunchedEffect(col1Load, col2Load, distance, col1W, col1D, col2W, col2D, soil, fcu, fy, strapWidth, selectedCode, barDia, cover, exposureChoice) { viewModel.clearResult() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.home_strap_footing), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                AppText(
                    stringResource(R.string.footing_inputs),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(col1Load, stringResource(R.string.lbl_p1_edge), { col1Load = it }, Modifier.weight(1f))
                    StrapInputField(col2Load, stringResource(R.string.lbl_p2_int), { col2Load = it }, Modifier.weight(1f))
                }
            }

            item {
                StrapInputField(distance, stringResource(R.string.lbl_distance_cc), { distance = it }, Modifier.fillMaxWidth())
            }

            item {
                AppText(stringResource(R.string.lbl_col1_dims), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(col1W, stringResource(R.string.lbl_width_b1), { col1W = it }, Modifier.weight(1f))
                    StrapInputField(col1D, stringResource(R.string.lbl_depth_a1), { col1D = it }, Modifier.weight(1f))
                }
            }

            item {
                AppText(stringResource(R.string.lbl_col2_dims), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(col2W, stringResource(R.string.lbl_width_b2), { col2W = it }, Modifier.weight(1f))
                    StrapInputField(col2D, stringResource(R.string.lbl_depth_a2), { col2D = it }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(soil, stringResource(R.string.lbl_soil_capacity), { soil = it }, Modifier.weight(1f))
                    StrapInputField(strapWidth, stringResource(R.string.lbl_strap_width), { strapWidth = it }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(fcu, stringResource(R.string.steel_fcu_mpa), { fcu = it }, Modifier.weight(1f))
                    StrapInputField(fy, stringResource(R.string.steel_fy_mpa), { fy = it }, Modifier.weight(1f))
                }
            }

            item {
                StrapInputField(barDia, stringResource(R.string.lbl_main_bar_dia), { barDia = it }, Modifier.fillMaxWidth())
            }

            item {
                StrapInputField(cover, stringResource(R.string.lbl_cover_mm), { cover = it }, Modifier.fillMaxWidth())
            }

            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { selectedCode = it }
                )
            }

            if (selectedCode != DesignCode.ECP) {
                item {
                    // SBC and ACI: Table 20.6.1.3.1 keys the cover on where the surface is, so the page asks in the terms
                    // the table prints - the condition, not a row number - from the one list every page filters through.
                    AppText(stringResource(R.string.footing_cover_row_label), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        com.civileg.app.domain.calculations.exposure.ExposureChoice.offeredOnPages(selectedCode)
                            .forEach { choice ->
                                FilterChip(
                                    selected = exposureChoice == choice,
                                    onClick = {
                                        exposureChoice = if (exposureChoice == choice) null else choice
                                    },
                                    label = {
                                        Text("${choice.labelEn} / ${choice.labelAr}",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                )
                            }
                    }
                }
            }

            item {
                AppButton(
                    label = stringResource(R.string.calculate),
                    onClick = {
                        viewModel.clearResult()
                        // Blank or non-numeric fields are rejected, never replaced by a default value.
                        fun num(v: String): Double? = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                        val nC1 = num(col1Load); val nC2 = num(col2Load); val nDist = num(distance)
                        val nW1 = num(col1W); val nD1 = num(col1D); val nW2 = num(col2W); val nD2 = num(col2D)
                        val nSoil = num(soil); val nFcu = num(fcu); val nFy = num(fy)
                        val nStrap = num(strapWidth); val nCover = num(cover)
                        val nBar = barDia.trim().toIntOrNull()?.takeIf { it > 0 }
                        if (listOf(nC1, nC2, nDist, nW1, nD1, nW2, nD2, nSoil, nFcu, nFy, nStrap).any { it == null } || nBar == null) {
                            viewModel.reportInputError(LocaleHelper.text("تأكد من إدخال أرقام أكبر من الصفر في كل الحقول", "Check the inputs: every field must be a number greater than zero"))
                            return@AppButton
                        }
                        // The cover is not one of the required numbers any more. On SBC and ACI a blank field means the
                        // exposure answer sets it; a value that is typed but is not a number is still refused. On ECP this
                        // page collects no exposure class, so a typed cover is the only cover an ECP strap has here.
                        if (cover.isNotBlank() && nCover == null) {
                            viewModel.reportInputError(LocaleHelper.text("الغطاء لازم يكون رقم أكبر من الصفر، أو اتركه فارغاً", "The cover must be a number greater than zero, or left blank"))
                            return@AppButton
                        }
                        if (cover.isBlank() && selectedCode == DesignCode.ECP) {
                            viewModel.reportInputError(LocaleHelper.text("الكود المصري: هذه الصفحة لا تأخذ تصنيف تعرض، فاكتب الغطاء", "ECP: this page takes no exposure answer, so enter the cover"))
                            return@AppButton
                        }
                        viewModel.calculate(
                            nC1!!, nC2!!, nDist!! * 1000.0,
                            nW1!!, nD1!!, nW2!!, nD2!!,
                            nSoil!!, nFcu!!, nFy!!,
                            selectedCode, nBar, nStrap!!,
                            // The cover field this page collected and then dropped. When it is typed it is the cover the
                            // design runs on, and the engine prints it as the user's own input. On ECP this page collects
                            // no exposure class or environment row, so ECP designs on the typed cover; SBC and ACI hand the
                            // exposure answer over with it, and the engine's own rule decides between the two.
                            coverMm = nCover,
                            exposure = if (selectedCode == DesignCode.ECP) null else exposureChoice
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
            }

            error?.let {
                item {
                    AppTextBlock(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
                }
            }

            result?.let { res ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E))
                    ) {
                        Column {
                            // View mode selector
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("All", "Plan", "Section", "Detail").forEachIndexed { idx, label ->
                                    FilterChip(
                                        selected = selectedViewMode == idx,
                                        onClick = { selectedViewMode = idx },
                                        label = { AppText(label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            ProfessionalStrapFootingDrawing(
                                footing1Length = res.footing1.length,
                                footing1Width = res.footing1.width,
                                footing1Thickness = res.footing1.thickness,
                                footing2Length = res.footing2.length,
                                footing2Width = res.footing2.width,
                                footing2Thickness = res.footing2.thickness,
                                strapWidth = res.strapBeamWidth,
                                strapThickness = res.strapBeamDepth,
                                distanceBetweenColumns = (distance.toDoubleOrNull() ?: 5.0) * 1000.0,
                                col1Width = col1W.toDoubleOrNull() ?: 300.0,
                                col2Width = col2W.toDoubleOrNull() ?: 300.0,
                                rebar1Dia = res.footing1.reinforcementBottom.diameter.toDouble(),
                                rebar1Count = res.footing1.reinforcementBottom.numBars,
                                rebar2Dia = res.footing2.reinforcementBottom.diameter.toDouble(),
                                rebar2Count = res.footing2.reinforcementBottom.numBars,
                                strapDia = res.strapBottomReinforcement.diameter.toDouble(),
                                strapCount = res.strapBottomReinforcement.numBars,
                                strapTopDia = res.strapTopReinforcement.diameter.toDouble(),
                                strapTopCount = if (res.strapTopReinforcement.placeable) res.strapTopReinforcement.numBars else 0,
                                strapTopRefused = !res.strapTopReinforcement.placeable,
                                cover = cover.toDoubleOrNull() ?: 75.0,
                                viewMode = selectedViewMode,
                                resultSummary = strapFootingDrawingSummary(res),
                                designCode = selectedCode,
                                modifier = Modifier.fillMaxWidth().height(drawingHeight.dp)
                            )
                        }
                    }
                }

                // Invisible capture layer for PDF export
                item {
                    ComposeDrawingCaptureUtil.DrawingCaptureArea(
                        captureLayer = pdfCaptureLayer,
                        widthPx = screenWidthPx,
                        heightPx = screenHeightPx
                    ) {
                        Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                            ProfessionalStrapFootingDrawing(
                                footing1Length = res.footing1.length,
                                footing1Width = res.footing1.width,
                                footing1Thickness = res.footing1.thickness,
                                footing2Length = res.footing2.length,
                                footing2Width = res.footing2.width,
                                footing2Thickness = res.footing2.thickness,
                                strapWidth = res.strapBeamWidth,
                                strapThickness = res.strapBeamDepth,
                                distanceBetweenColumns = (distance.toDoubleOrNull() ?: 5.0) * 1000.0,
                                col1Width = col1W.toDoubleOrNull() ?: 300.0,
                                col2Width = col2W.toDoubleOrNull() ?: 300.0,
                                rebar1Dia = res.footing1.reinforcementBottom.diameter.toDouble(),
                                rebar1Count = res.footing1.reinforcementBottom.numBars,
                                rebar2Dia = res.footing2.reinforcementBottom.diameter.toDouble(),
                                rebar2Count = res.footing2.reinforcementBottom.numBars,
                                strapDia = res.strapBottomReinforcement.diameter.toDouble(),
                                strapCount = res.strapBottomReinforcement.numBars,
                                strapTopDia = res.strapTopReinforcement.diameter.toDouble(),
                                strapTopCount = if (res.strapTopReinforcement.placeable) res.strapTopReinforcement.numBars else 0,
                                strapTopRefused = !res.strapTopReinforcement.placeable,
                                cover = 75.0,
                                viewMode = selectedViewMode,
                                resultSummary = strapFootingDrawingSummary(res),
                                designCode = selectedCode,
                                modifier = Modifier.fillMaxWidth().height(drawingHeight.dp)
                            )
                        }
                    }
                }
                
                item {
                    StrapFootingResultCard(res)
                }

                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.strap_steps_title)) }

                    val bbsEntries = runCatching {
                        BbsGenerator.generateStrapFootingBbs(
                            "SF1", res, (distance.toDoubleOrNull() ?: 5.0) * 1000.0
                        )
                    }.getOrDefault(emptyList())
                    if (bbsEntries.isNotEmpty()) {
                        item { BbsTableCard(bbsEntries, title = stringResource(R.string.strap_bbs_title)) }
                    }

                    val boqRows = runCatching {
                        BoqEstimator.strapFootingRows(
                            res, distance.toDoubleOrNull() ?: 5.0, "SF1"
                        )
                    }.getOrDefault(emptyList())
                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.strap_boq_title)) }
                    }
                }
                
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.export_pdf),
                            testTag = "strap_footing_export_pdf",
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { file ->
                                        if (file != null) ExportUtils.openPdf(context, file)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.PictureAsPdf,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                        )
                        AppButton(
                            label = "DXF",
                            testTag = "strap_footing_export_dxf",
                            onClick = { viewModel.exportToDxf(context) },
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Outline,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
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
                        "Calculating... / جاري الحساب...",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

@Composable
fun StrapFootingVisualizer(res: CalculatorEngine.StrapFootingResult) {
    Card(
        modifier = Modifier.fillMaxWidth().height(220.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2C3E50)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            val w = size.width
            val h = size.height
            
            val totalL = res.footing1.length + res.footing2.length + 2000.0
            val scale = (w * 0.8f) / totalL.toFloat()
            
            val f1W = res.footing1.width.toFloat() * scale
            val f1L = res.footing1.length.toFloat() * scale
            val f2W = res.footing2.width.toFloat() * scale
            val f2L = res.footing2.length.toFloat() * scale
            val strapW = res.strapBeamWidth.toFloat() * scale
            
            val cy = h / 2
            
            drawRect(Color.Gray, Offset(0f, cy - f1W / 2), Size(f1L, f1W))
            val f2Pos = w - f2L
            drawRect(Color.Gray, Offset(f2Pos, cy - f2W / 2), Size(f2L, f2W))
            drawRect(Color.DarkGray, Offset(f1L, cy - strapW / 2), Size(f2Pos - f1L, strapW))
        }
    }
}

@Composable
fun StrapFootingResultCard(res: CalculatorEngine.StrapFootingResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(stringResource(R.string.lbl_design_results), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            
            HorizontalDivider()
            
            ResultRow(stringResource(R.string.lbl_footing1_edge), "${res.footing1.width.toInt()} x ${res.footing1.length.toInt()} x ${res.footing1.thickness.toInt()} mm")
            ResultRow(stringResource(R.string.lbl_reinf1), res.footing1.reinforcementBottom.barString)
            
            Spacer(Modifier.height(8.dp))
            
            ResultRow(stringResource(R.string.lbl_footing2_int), "${res.footing2.width.toInt()} x ${res.footing2.length.toInt()} x ${res.footing2.thickness.toInt()} mm")
            ResultRow(stringResource(R.string.lbl_reinf2), res.footing2.reinforcementBottom.barString)
            
            Spacer(Modifier.height(8.dp))
            
            ResultRow(stringResource(R.string.lbl_strap_beam), "${res.strapBeamWidth.toInt()} x ${res.strapBeamDepth.toInt()} mm")
            ResultRow(stringResource(R.string.lbl_top_rebar), res.strapTopReinforcement.barString)
            ResultRow(stringResource(R.string.lbl_bottom_rebar), res.strapBottomReinforcement.barString)
            // The stirrups the sheet schedules as mark 7, from the same helper the report reads, so the card and the
            // report cannot print two sizes for one stirrup. No row when the engine recorded none: that page draws
            // no sheet either, so a blank stirrup line here would be the only place it was ever claimed.
            com.civileg.app.domain.calculations.utils.StrapFootingReinforcementText.stirrup(res)?.let {
                ResultRow(stringResource(R.string.stirrups), it)
            }
            
            Spacer(Modifier.height(8.dp))
            
            // One decimal on both surfaces: the steps card already carries one, and a reaction is checked by hand to
            // 0.01 kN, so truncating the number the user reads made the summary disagree with its own arithmetic
            // (898 against 898.876 at 5.0 m). The engine's value is printed as computed.
            ResultRow(stringResource(R.string.strap_reactions_label), com.civileg.app.domain.calculations.utils.StrapFootingReactions.text(res))
            
            Spacer(Modifier.height(8.dp))
            
            ResultRow(stringResource(R.string.lbl_utilization), "${"%.1f".format(res.utilizationRatio * 100)}%")
            ResultRow(stringResource(R.string.lbl_concrete_volume), "${"%.3f".format(res.concreteVolume)} m³")
            ResultRow(stringResource(R.string.lbl_steel_weight), "${"%.1f".format(res.steelWeight)} kg")
            SteelBasisNote(StrapFootingSteelBasis.NOTE, R.string.strap_steel_basis)
            
            if (!res.isSafe) {
                AppText(stringResource(R.string.strap_design_unsafe), color = Color.Red, fontWeight = FontWeight.Bold)
            }
        }
    }
    
    if (res.safetyChecks.isNotEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                AppText(
                    "Safety Checks",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                res.safetyChecks.forEach { check ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // A check that did not run keeps its row and says so: neither a tick nor a cross, because
                            // neither was decided.
                            AppText(
                                if (check.notAssessed) "–" else if (check.isSafe) "✓" else "✗",
                                color = if (check.notAssessed) MaterialTheme.colorScheme.onSurfaceVariant
                                        else if (check.isSafe) Color(0xFF2E7D32) else Color(0xFFC62828),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            AppText(localizedCheckName(check.name), modifier = Modifier.weight(1f).padding(end = 12.dp), fontSize = 13.sp)
                            AppText(
                                "\u2066${"%.2f".format(check.value)} / ${"%.2f".format(check.limit)} ${check.unit}\u2069",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (check.notAssessed) MaterialTheme.colorScheme.onSurfaceVariant
                                        else if (check.isSafe) Color(0xFF2E7D32) else Color.Red
                            )
                        }
                        if (check.notAssessed && !check.reason.isNullOrBlank()) {
                            AppText(
                                check.reason!!,
                                modifier = Modifier.padding(start = 24.dp, top = 2.dp),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                // The engine's own notes for this design. Without them a substituted reaction or a flexure depth that is
                // too small is visible only as a number on a row that no longer states its reason.
                val engineNotes = if (com.civileg.app.utils.LocaleHelper.isArabic()) res.warnings else res.warningsEn.orEmpty()
                if (engineNotes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    engineNotes.forEach { note ->
                        AppText(
                            "• $note",
                            modifier = Modifier.padding(vertical = 1.dp),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StrapInputField(value: String, label: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        singleLine = true
    )
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium)
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}
}

@Composable
fun LoadingIndicator(size: Dp) {
    CircularProgressIndicator(
        modifier = Modifier.size(size),
        strokeWidth = 2.dp
    )
}
