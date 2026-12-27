package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.compose.components.localizedCheckName
import com.civileg.app.domain.calculations.ValidationNotes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalRetainingWallDrawing
import com.civileg.app.ui.compose.components.drawings.retainingWallDrawingSummary
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.allowableBearingKpa
import com.civileg.app.domain.calculations.utils.overturningLimit
import com.civileg.app.domain.calculations.utils.slidingLimit
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.RetainingWallViewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import androidx.compose.ui.res.stringResource
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetainingWallScreen(
    viewModel: RetainingWallViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val vmError by viewModel.error.observeAsState()
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    val configuration = LocalConfiguration.current
    val screenW = configuration.screenWidthDp.dp

    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val rwDefaultName = stringResource(R.string.rw_default_name)
    var designName by remember { mutableStateOf(rwDefaultName) }

    var height by remember { mutableStateOf("4.0") }
    var wallLength by remember { mutableStateOf("10.0") }
    var soilDensity by remember { mutableStateOf("18.0") }
    var frictionAngle by remember { mutableStateOf("30.0") }
    var surcharge by remember { mutableStateOf("10.0") }
    // Blank, not a default: the water table is the one input that changes the thrust, and a page that assumed it below
    // the base would design a dry wall for a site with water in it.
    var waterTableDepth by remember { mutableStateOf("") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("400") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var inputError by remember { mutableStateOf<String?>(null) }

    // Site quantities (trench excavation)
    var excavationDepth by remember { mutableStateOf("2.0") }
    var trenchWidth by remember { mutableStateOf("1.0") }
    // An edited input makes the shown result stale: drop it so it cannot be read, exported or saved as the new case.
    LaunchedEffect(height, wallLength, soilDensity, frictionAngle, surcharge, fcu, fy, waterTableDepth, selectedCode, excavationDepth, trenchWidth) { viewModel.clearResult() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vmError) {
        vmError?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    // Validation messages (captured in composable scope for use in onClick)
    val rwErrAllPositive = stringResource(R.string.rw_err_all_positive)
    val rwErrFrictionAngle = stringResource(R.string.rw_err_friction_angle)
    val rwErrSurcharge = stringResource(R.string.rw_err_surcharge)
    val rwErrWaterTable = stringResource(R.string.rw_err_water_table)
    val rwErrFcu = stringResource(R.string.rw_err_fcu)
    val rwErrFy = stringResource(R.string.rw_err_fy)

    // One wall length, one bar schedule and one steel total for the whole page. The BOQ rows, both drawing cards and the
    // invisible PDF capture area read these three, so a wall cannot print one number on the page and another in its PDF.
    // res.steelWeight is only the per-metre stem-main-bar estimate; it is shown with its own label when no schedule exists.
    val wallLengthM = wallLength.toDoubleOrNull() ?: 10.0
    val bbsEntries = remember(result, wallLengthM) {
        result?.let { res ->
            runCatching {
                BbsGenerator.generateRetainingWallBbs(
                    mark = "RW1",
                    result = res,
                    wallLengthM = wallLengthM
                )
            }.getOrDefault(emptyList())
        }.orEmpty()
    }
    val scheduleSteelKg = bbsEntries.sumOf { it.totalWeightKg }.takeIf { bbsEntries.isNotEmpty() }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_retaining_wall_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(
                horizontal = MaterialTheme.dimens.screenHorizontalPadding,
                vertical = MaterialTheme.dimens.screenVerticalPadding
            )
        ) {
            item {
                AppText(stringResource(R.string.rw_data_input), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(16.dp))
            }

            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = height, onValueChange = { height = it }, label = { AppText(stringResource(R.string.rw_wall_height)) }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(value = wallLength, onValueChange = { wallLength = it }, label = { AppText(stringResource(R.string.rw_wall_length)) }, modifier = Modifier.weight(1f))
                }
            }
            item {
                OutlinedTextField(value = soilDensity, onValueChange = { soilDensity = it }, label = { AppText(stringResource(R.string.rw_soil_density)) }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = frictionAngle, onValueChange = { frictionAngle = it }, label = { AppText(stringResource(R.string.rw_friction_angle)) }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = surcharge, onValueChange = { surcharge = it }, label = { AppText(stringResource(R.string.rw_surcharge)) }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(value = waterTableDepth, onValueChange = { waterTableDepth = it }, label = { AppText(stringResource(R.string.rw_water_table)) }, modifier = Modifier.fillMaxWidth())
            }

            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = fcu, onValueChange = { fcu = it }, label = { AppText(stringResource(R.string.rw_fcu_mpa)) }, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(value = fy, onValueChange = { fy = it }, label = { AppText(stringResource(R.string.rw_fy_mpa)) }, modifier = Modifier.weight(1f))
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }

            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { selectedCode = it }
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }

            item {
                AppText(stringResource(R.string.boq_site_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }

            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = excavationDepth, onValueChange = { excavationDepth = it }, label = { AppText(stringResource(R.string.boq_excavation_depth)) }, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(value = trenchWidth, onValueChange = { trenchWidth = it }, label = { AppText(stringResource(R.string.boq_backfill_width)) }, modifier = Modifier.weight(1f))
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }

            item {
                AppButton(
                    label = stringResource(R.string.rw_analyze),
                    onClick = {
                        val h = height.toDoubleOrNull()
                        val wl = wallLength.toDoubleOrNull()
                        val sd = soilDensity.toDoubleOrNull()
                        val fa = frictionAngle.toDoubleOrNull()
                        val sc = surcharge.toDoubleOrNull()
                        val wt = waterTableDepth.toDoubleOrNull()
                        val fcuVal = fcu.toDoubleOrNull()
                        val fyVal = fy.toDoubleOrNull()

                        val errorMsg = when {
                            h == null || h <= 0 -> rwErrAllPositive
                            wl == null || wl <= 0 -> rwErrAllPositive
                            sd == null || sd <= 0 -> rwErrAllPositive
                            fa == null || fa <= 0 || fa >= 90 -> rwErrFrictionAngle
                            sc == null || sc < 0 -> rwErrSurcharge
                            wt == null || wt < 0 -> rwErrWaterTable
                            fcuVal == null || fcuVal <= 0 -> rwErrFcu
                            fyVal == null || fyVal <= 0 -> rwErrFy
                            else -> null
                        }

                        if (errorMsg != null) {
                            scope.launch { snackbarHostState.showSnackbar(errorMsg) }
                            return@AppButton
                        }

                        viewModel.waterTableDepthM = wt
                        viewModel.excavationDepthM = excavationDepth.toDoubleOrNull() ?: 0.0
                        viewModel.backfillWidthM = trenchWidth.toDoubleOrNull() ?: 1.0
                        viewModel.calculateRetainingWallPro(
                            height = h!!,
                            soilDensity = sd!!,
                            frictionAngle = fa!!,
                            surcharge = sc!!,
                            fcu = fcuVal!!,
                            fy = fyVal!!,
                            preferredDiameter = 16,
                            code = selectedCode,
                            wallLengthM = wl!!
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
            }

            result?.let { res ->
                item { Spacer(modifier = Modifier.height(24.dp)) }
                item {
                    val wallNotes = ValidationNotes.of(validationReport)
                    if (!wallNotes.isEmpty) ValidationWarningsCard(wallNotes)
                }

                // The dimensions the app chose for itself, before the numbers they produce. Each sentence names the
                // value, says the app derived it and says from what, because the page asks for a height and six soil
                // and material values and every dimension below them is the app's. A page that prints 1.50 m of base
                // width beside the engineer's height has to say who chose it.
                res.derivedGeometry?.let { derived ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(
                                    com.civileg.app.utils.LocaleHelper.text(
                                        "أبعاد اشتقّها التطبيق",
                                        "Dimensions the app derived"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                val sentences =
                                    if (com.civileg.app.utils.LocaleHelper.isArabic()) derived.notesAr
                                    else derived.notesEn
                                sentences.forEach { sentence ->
                                    AppText(
                                        sentence,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }


                val ecoColor = when {
                    res.utilizationRatio > 1.0 -> Color.Red
                    res.utilizationRatio > 0.9 -> Color(0xFFFF9800)
                    res.utilizationRatio > 0.4 -> Color(0xFF4CAF50)
                    else -> Color(0xFF2196F3)
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (res.isSafe) Icons.Default.Verified else Icons.Default.Info,
                                            contentDescription = null,
                                            tint = ecoColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            if (res.isSafe) stringResource(R.string.rw_safe) else stringResource(R.string.rw_unsafe),
                                            fontWeight = FontWeight.Bold,
                                            color = ecoColor,
                                            fontSize = 18.sp
                                        )
                                    }
                                    // The same verdict string the sheet and the report print, read from the result, so a
                                    // design cannot read as safe on the card and "not for construction" on the sheet.
                                    res.failVerdict?.let {
                                        AppText(
                                            it,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Red,
                                            fontSize = 12.sp
                                        )
                                    }
                                    AppText(
                                        stringResource(R.string.consultant_ratio),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box(contentAlignment = Alignment.Center) {
                                    val animatedRatio by animateFloatAsState(
                                        targetValue = res.utilizationRatio.toFloat(),
                                        animationSpec = tween(1000), label = ""
                                    )
                                    CircularProgressIndicator(
                                        progress = { animatedRatio.coerceIn(0f, 1.2f) },
                                        modifier = Modifier.size(60.dp),
                                        strokeWidth = 6.dp,
                                        color = ecoColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        "${(res.utilizationRatio * 100).toInt()}%",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(16.dp))

                            ResultRow(stringResource(R.string.rw_stem_thickness), "${res.stemThickness.toInt()} mm")
                            ResultRow(stringResource(R.string.rw_base_width), "${"%.2f".format(res.baseWidth / 1000.0)} m")
                            ResultRow(stringResource(R.string.rw_stem_reinforcement), res.stemReinforcement.barString)
                            // The diameter is the page's fixed selection, not an input: the page has no field for it, so
                            // the row says which diameter the stem steel was chosen at.
                            if (res.stemPreferredDiameterMm > 0) {
                                ResultRow(
                                    stringResource(R.string.rw_stem_bar_diameter),
                                    "\u00D8${res.stemPreferredDiameterMm} mm"
                                )
                            }
                            ResultRow(stringResource(R.string.rw_base_reinforcement), res.baseReinforcement.barString)
                            // The two inputs that decide the load, beside the factors they produce. A reader who has
                            // scrolled past the form, or who is looking at a wall someone else entered, cannot check a
                            // factor against anything without them - and the report already states both, so the same
                            // design would read differently on the phone and on the sheet.
                            ResultRow(stringResource(R.string.rw_surcharge), "${"%.1f".format(res.surchargeKpa)} kPa")
                            ResultRow(
                                stringResource(R.string.rw_water_table),
                                if (res.waterTableDepthM > res.height) "${"%.2f".format(res.waterTableDepthM)} m (below the base)"
                                else "${"%.2f".format(res.waterTableDepthM)} m"
                            )
                            // The thrust itself: the factors are ratios of forces, and the force they divide is this.
                            ResultRow(stringResource(R.string.rw_active_thrust), "${"%.2f".format(res.pa)} kN/m")
                            ResultRow(stringResource(R.string.lbl_fos_overturning), "${"%.2f".format(res.factorOfSafetyOverturning)}")
                            ResultRow(stringResource(R.string.lbl_fos_sliding), "${"%.2f".format(res.factorOfSafetySliding)}")
                            // The engine's volume is per metre run; printing it under a bare "m³" read as the
                            // whole wall. Both rows now say which they are.
                            ResultRow(stringResource(R.string.lbl_concrete_volume), "${"%.3f".format(res.concreteVolume)} m³/m")
                            ResultRow(stringResource(R.string.lbl_wall_concrete_volume), "${"%.3f".format(res.concreteVolume * wallLengthM)} m³")
                            if (scheduleSteelKg != null) ResultRow(stringResource(R.string.rw_steel_schedule), "${"%.2f".format(scheduleSteelKg)} kg")
                            else ResultRow(stringResource(R.string.rw_steel_per_m), "${"%.1f".format(res.steelWeight)} kg")
                            SteelBasisNote(
                                com.civileg.app.domain.calculations.base.RetainingWallSteelBasis.note(scheduleSteelKg),
                                if (scheduleSteelKg != null) R.string.rw_steel_basis_schedule else R.string.rw_steel_basis_estimate
                            )
                        }
                    }
                }

                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.rw_steps_title)) }
                }

                if (bbsEntries.isNotEmpty()) {
                    item { BbsTableCard(bbsEntries, title = "Retaining Wall Bar Bending Schedule") }
                }

                val boqRows = runCatching {
                    BoqEstimator.retainingWallRows(
                        res, wallLengthM, "RW1",
                        viewModel.excavationDepthM, viewModel.backfillWidthM,
                        waterproofingAreaM2 = res.height * wallLengthM,
                        scheduleSteelKg = scheduleSteelKg
                    )
                }.getOrDefault(emptyList())
                if (boqRows.isNotEmpty()) {
                    item { BoqTableCard(boqRows, title = stringResource(R.string.rw_boq_title)) }
                }

                if (res.safetyChecks.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(
                                    stringResource(R.string.safety_checks),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                res.safetyChecks.forEach { check ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (check.isSafe) Icons.Default.Verified else Icons.Default.Info,
                                            contentDescription = null,
                                            tint = if (check.isSafe) Color(0xFF2E7D32) else Color.Red,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        // A row that reached no verdict has no figure to print: its sentence goes in the
                                        // name's own slot, where it wraps, and the value cell stays empty. Printing
                                        // "actual 0.00 / limit 200.00" would turn "no pressure exists" into "the pressure
                                        // is zero", which is the same lie in a quieter voice.
                                        AppText(
                                            if (check.notAssessed) localizedCheckName(check.name) + ": " + (check.reason ?: "")
                                            else localizedCheckName(check.name),
                                            modifier = Modifier.weight(1f).padding(end = 12.dp), fontSize = 13.sp
                                        )
                                        if (!check.notAssessed) {
                                            AppText(
                                                "\u2066actual ${"%.2f".format(check.value)} / limit ${"%.2f".format(check.limit)} ${check.unit}\u2069",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (check.isSafe) Color(0xFF2E7D32) else Color.Red
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Unified report button row — same position as all other pages
                item {
                    Spacer(modifier = Modifier.height(24.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "retaining_wall_export_pdf",
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { /* Handle completion */ }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isExporting,
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )

                        AppButton(
                            label = stringResource(R.string.save),
                            onClick = { showSaveDialog = true },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Save,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                        )
                    }
                }

                item {
                    var selectedViewMode by remember { mutableStateOf(0) }
                    // Responsive height: scale proportionally to screen width
                    val wRatio = screenW.value / 360f  // baseline 360dp
                    val drawingHeight = when (selectedViewMode) {
                        1 -> (420 * wRatio).toInt().coerceIn(280, 550)
                        2 -> (320 * wRatio).toInt().coerceIn(220, 450)
                        3 -> (580 * wRatio).toInt().coerceIn(380, 750)
                        else -> (780 * wRatio).toInt().coerceIn(500, 1000)
                    }
                    // The strip picks what the card shows: every index is a view of the same sheet the PDF and the DXF use.
                    val sheetView = when (selectedViewMode) {
                        1 -> com.civileg.app.utils.ElementDxfDrawings.SheetView.SECTION
                        2 -> com.civileg.app.utils.ElementDxfDrawings.SheetView.PRESSURE
                        3 -> com.civileg.app.utils.ElementDxfDrawings.SheetView.REINFORCEMENT
                        else -> com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL
                    }
                    val fittedHeight = androidx.compose.runtime.remember(res, screenW, sheetView) {
                        viewModel.buildDxfDrawing(sheetView)?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, screenW.value - 32f, 1000) }
                    }
                    InteractiveDrawingScreen(
                        designCode = res.code,
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.rw_drawing_title),
                        subtitle = stringResource(R.string.rw_drawing_subtitle),
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.view_section), stringResource(R.string.rw_view_soil_pressure), stringResource(R.string.view_reinforcement)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingHeightDp = fittedHeight ?: drawingHeight,
                        drawingContent = {
                            // The sheet is the same drawing the PDF and the DXF export use.
                            val rwSheet = androidx.compose.runtime.remember(res, sheetView) { viewModel.buildDxfDrawing(sheetView) }
                            if (rwSheet != null) {
                                androidx.compose.runtime.key(sheetView) {
                                    com.civileg.app.ui.compose.components.drawings.DxfSheetView(
                                        rwSheet, Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                            // The section is drawn from the dimensions the design ran with. It used to be drawn
                            // from a B/3 split of the base and the stem's own thickness, so on the default 4 m wall
                            // the sheet showed a 0.667 m toe and a 0.933 m heel against a designed 0.600 and 1.000,
                            // and a base as thick as the stem. The result carries all three.
                            val stemTopT = if (res.stemTopThicknessMm > 0.0) res.stemTopThicknessMm
                                else kotlin.math.max(200.0, res.stemThickness * 0.5)
                            val baseWm = res.baseWidth / 1000.0
                            val toeW = if (res.toeLengthMm > 0.0) res.toeLengthMm / 1000.0 else baseWm / 3.0
                            val heelW = if (res.heelLengthMm > 0.0) res.heelLengthMm / 1000.0
                                else baseWm - toeW - (res.stemThickness / 1000.0)
                            val baseTm = if (res.baseThicknessMm > 0.0) res.baseThicknessMm / 1000.0
                                else res.stemThickness / 1000.0
                            ProfessionalRetainingWallDrawing(
                                designCode = res.code,
                                wallHeight = res.height,
                                wallTopThickness = stemTopT / 1000,
                                wallBottomThickness = res.stemThickness / 1000,
                                baseWidth = baseWm,
                                baseThickness = baseTm,
                                toeLength = toeW,
                                heelLength = heelW.coerceAtLeast(0.0),
                                mainRebarDia = res.stemReinforcement.diameter.toDouble() / 1000,
                                mainRebarSpacing = res.stemReinforcement.spacing.toDouble() / 1000,
                                // The distribution mesh the design produced, not a fixed 10 @ 200: on the page's
                                // own defaults ECP asks for 5 x 14 and the table printed dia 10 @200mm beside it. Same
                                // shape as the inner mesh below, which has always come from the result.
                                distRebarDia = (res.stemDistribution?.diameter ?: 0).toDouble() / 1000,
                                distRebarSpacing = (res.stemDistribution?.spacing ?: 0).toDouble() / 1000,
                                baseRebarDia = res.baseReinforcement.diameter.toDouble() / 1000,
                                baseRebarSpacing = res.baseReinforcement.spacing.toDouble() / 1000,
                                // The heel top steel the design produced, not the stem distribution mesh.
                                heelRebarDia = (res.heelReinforcement?.diameter ?: 0).toDouble() / 1000,
                                heelRebarSpacing = (res.heelReinforcement?.spacing ?: 0).toDouble() / 1000,
                                // The diagram prints the design's own ka; it used to compute a second one.
                                ka = res.ka,
                                // The cover the design ran on, not a second table in the screen: the drawing used
                                // to pass 65 mm on SBC against a design computed at 75, and no citation produced 65.
                                cover = res.coverMm / 1000.0,
                                backfillAngle = res.backfillAngle,
                                // No key is drawn, because no design produced one: the result carries no key, the
                                // DXF section draws none, and a key is not a detail of the wall - ECP 203 7/2/4/3
                                // drops the sliding limit from 2.00 to 1.50 where one joins the stem
                                // (ECPRetainingWall.kt:19), so a sheet showing one invites the lower limit on a
                                // design computed at the higher. A failing sliding check says "Add shear key";
                                // when a key is actually designed, it arrives as a result field and is drawn from it.
                                fsOverturning = res.factorOfSafetyOverturning,
                                fsSliding = res.factorOfSafetySliding,
                                maxBearingPressure = res.maxBearingPressure,
                                bearingNote = res.safetyChecks.firstOrNull { it.name == "Bearing" && it.notAssessed }?.reason,
                                allowableBearingPressure = res.allowableBearingKpa,
                                overturningLimit = res.overturningLimit,
                                slidingLimit = res.slidingLimit,
                                innerRebarDia = (res.stemInnerMesh?.diameter ?: 0).toDouble() / 1000,
                                innerRebarSpacing = (res.stemInnerMesh?.spacing ?: 0).toDouble() / 1000,
                                viewMode = selectedViewMode,
                                resultSummary = retainingWallDrawingSummary(res, wallLengthM, scheduleSteelKg),
                                modifier = Modifier.fillMaxWidth()
                            )
                            }
                        }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        result?.let { res ->
            // As above: the drawn section takes the design's own toe, heel, base and stem-top dimensions.
            val stemTopT = if (res.stemTopThicknessMm > 0.0) res.stemTopThicknessMm
                else kotlin.math.max(200.0, res.stemThickness * 0.5)
            val baseWm = res.baseWidth / 1000.0
            val toeW = if (res.toeLengthMm > 0.0) res.toeLengthMm / 1000.0 else baseWm / 3.0
            val heelW = if (res.heelLengthMm > 0.0) res.heelLengthMm / 1000.0
                else baseWm - toeW - (res.stemThickness / 1000.0)
            val baseTm = if (res.baseThicknessMm > 0.0) res.baseThicknessMm / 1000.0
                else res.stemThickness / 1000.0
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    ProfessionalRetainingWallDrawing(
                        designCode = res.code,
                        wallHeight = res.height,
                        wallTopThickness = stemTopT / 1000,
                        wallBottomThickness = res.stemThickness / 1000,
                        baseWidth = baseWm,
                        baseThickness = baseTm,
                        toeLength = toeW,
                        heelLength = heelW.coerceAtLeast(0.0),
                        mainRebarDia = res.stemReinforcement.diameter.toDouble() / 1000,
                        mainRebarSpacing = res.stemReinforcement.spacing.toDouble() / 1000,
                        // The design's own distribution mesh: see the note at the call above.
                        distRebarDia = (res.stemDistribution?.diameter ?: 0).toDouble() / 1000,
                        distRebarSpacing = (res.stemDistribution?.spacing ?: 0).toDouble() / 1000,
                        baseRebarDia = res.baseReinforcement.diameter.toDouble() / 1000,
                        baseRebarSpacing = res.baseReinforcement.spacing.toDouble() / 1000,
                        heelRebarDia = (res.heelReinforcement?.diameter ?: 0).toDouble() / 1000,
                        heelRebarSpacing = (res.heelReinforcement?.spacing ?: 0).toDouble() / 1000,
                        ka = res.ka,
                        // The design's own cover: one source, so the drawing cannot draw a value the design did not use.
                        cover = res.coverMm / 1000.0,
                        backfillAngle = res.backfillAngle,
                        // No key: see the note at the call above. The drawing defaults to no key, and the screen
                        // must not put one there that the design did not produce.
                        fsOverturning = res.factorOfSafetyOverturning,
                        fsSliding = res.factorOfSafetySliding,
                        maxBearingPressure = res.maxBearingPressure,
                        bearingNote = res.safetyChecks.firstOrNull { it.name == "Bearing" && it.notAssessed }?.reason,
                        allowableBearingPressure = res.allowableBearingKpa,
                        overturningLimit = res.overturningLimit,
                        slidingLimit = res.slidingLimit,
                        innerRebarDia = (res.stemInnerMesh?.diameter ?: 0).toDouble() / 1000,
                        innerRebarSpacing = (res.stemInnerMesh?.spacing ?: 0).toDouble() / 1000,
                        viewMode = 0,
                        resultSummary = retainingWallDrawingSummary(res, wallLengthM, scheduleSteelKg),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        // Loading overlay
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier.padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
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
                        AppText(stringResource(R.string.calculating), fontSize = 14.sp, color = Color.Gray)
                    }
                }
            }
        }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { AppText(stringResource(R.string.save_design_in_project)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = designName,
                        onValueChange = { designName = it },
                        label = { AppText(stringResource(R.string.rw_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.rw_no_projects), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    } else {
                        Column(modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                            projects.forEach { project ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedProjectId = project.id }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selectedProjectId == project.id,
                                        onClick = { selectedProjectId = project.id }
                                    )
                                    AppText(project.name, modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The only way to keep the saved wall and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second wall is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveRetainingWallAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveRetainingWall(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                }
            },
            dismissButton = {
                AppButton(
                    label = stringResource(R.string.cancel),
                    onClick = { showSaveDialog = false },
                    style = AppButtonStyle.Text,
                    fillMaxWidth = false
                )
            }
        )
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label)
        AppText(value, fontWeight = FontWeight.Bold)
    }
}
}
