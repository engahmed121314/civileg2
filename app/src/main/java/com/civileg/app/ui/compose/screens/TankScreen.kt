package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.compose.components.SafetyChecksCard
import com.civileg.app.ui.compose.components.cardRow
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.calculations.base.TankBarSchedule
import com.civileg.app.domain.calculations.base.TankBasis
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine.TankType
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalTankDrawing
import com.civileg.app.ui.compose.components.drawings.tankDrawingSummary
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.CollapsibleCard
import com.civileg.app.viewmodel.TankViewModel
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.db.Project
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TankScreen(
    viewModel: TankViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val boqRows by viewModel.boqRows.collectAsState()
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    val configuration = LocalConfiguration.current
    val screenW = configuration.screenWidthDp.dp

    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val defaultTankName = stringResource(R.string.tank_default_name)
    var designName by remember { mutableStateOf(defaultTankName) }
    
    // تصحيح: تحديد النوع صراحة وحل مشكلة المسميات المفقودة
    var selectedType by remember { mutableStateOf<CalculatorEngine.TankType>(CalculatorEngine.TankType.RECTANGULAR_GROUND) }
    var capacity by remember { mutableStateOf("50.0") }
    var height by remember { mutableStateOf("3.5") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }

    // Site quantities (pit excavation / blinding)
    var excavationDepth by remember { mutableStateOf("2.0") }
    var blindingThickness by remember { mutableStateOf("0.1") }
    // An edited input makes the shown result stale: drop it so it cannot be read, exported or saved as the new case.
    LaunchedEffect(selectedType, capacity, height, fcu, fy, selectedCode, excavationDepth, blindingThickness) { viewModel.clearResult() }

    // Input validation states
    var capacityError by remember { mutableStateOf("") }
    var heightError by remember { mutableStateOf("") }
    var fcuError by remember { mutableStateOf("") }
    var fyError by remember { mutableStateOf("") }

    // Validation messages (captured in composable scope)
    val tankErrInvalid = stringResource(R.string.tank_err_invalid_number)
    val tankErrGtZero = stringResource(R.string.tank_err_gt_zero)
    val tankErrMax10000 = stringResource(R.string.tank_err_max_10000)
    val tankErrMinH = stringResource(R.string.tank_err_min_height)
    val tankErrMaxH = stringResource(R.string.tank_err_max_height)
    val tankErrMinFcu = stringResource(R.string.tank_err_min_fcu)
    val tankErrMaxFcu = stringResource(R.string.tank_err_max_fcu)
    val tankErrMinFy = stringResource(R.string.tank_err_min_fy)
    val tankErrMaxFy = stringResource(R.string.tank_err_max_fy)

    val validateInputs: () -> Boolean = {
        var valid = true
        val cap = capacity.toDoubleOrNull()
        val h = height.toDoubleOrNull()
        val f = fcu.toDoubleOrNull()
        val y = fy.toDoubleOrNull()
        capacityError = when {
            cap == null -> tankErrInvalid
            cap <= 0 -> tankErrGtZero
            cap > 10000 -> tankErrMax10000
            else -> { valid = valid && true; "" }
        }
        if (capacityError.isNotEmpty()) valid = false
        heightError = when {
            h == null -> tankErrInvalid
            h < 1.0 -> tankErrMinH
            h > 10.0 -> tankErrMaxH
            else -> ""
        }
        if (heightError.isNotEmpty()) valid = false
        fcuError = when {
            f == null -> tankErrInvalid
            f < 20.0 -> tankErrMinFcu
            f > 60.0 -> tankErrMaxFcu
            else -> ""
        }
        if (fcuError.isNotEmpty()) valid = false
        fyError = when {
            y == null -> tankErrInvalid
            y < 240.0 -> tankErrMinFy
            y > 500.0 -> tankErrMaxFy
            else -> ""
        }
        if (fyError.isNotEmpty()) valid = false
        valid
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_tank_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { SectionHeader(stringResource(R.string.tank_type_section), R.drawable.ic_water) }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // One question, one answer: is the tank underground. A location selector that changed no number was
                    // the defect; what is left is the one thing location decides, and a tank on columns is not silently
                    // designed as a tank on the ground - the line under the switch says it is not modelled.
                    val isUnderground = selectedType == CalculatorEngine.TankType.UNDERGROUND ||
                        selectedType == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .toggleable(
                                value = isUnderground,
                                role = Role.Switch,
                                onValueChange = { under ->
                                    selectedType = if (under) undergroundTypeOf(selectedType) else groundTypeOf(selectedType)
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.tank_location_underground), style = MaterialTheme.typography.labelMedium)
                        Switch(checked = isUnderground, onCheckedChange = null)
                    }
                    AppText(
                        stringResource(R.string.tank_elevated_not_modelled),
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AppText(stringResource(R.string.tank_section_shape), style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Shape stays because it changes the model: rectangular and circular are different designs.
                        val isRect = !isCircularTank(selectedType)
                        FilterChip(
                            selected = isRect,
                            onClick = {
                                selectedType = if (isUnderground) CalculatorEngine.TankType.UNDERGROUND
                                else CalculatorEngine.TankType.RECTANGULAR_GROUND
                            },
                            label = { AppText(stringResource(R.string.tank_shape_rectangular), fontSize = AppFontSize.Caption) }
                        )
                        FilterChip(
                            selected = !isRect,
                            onClick = {
                                selectedType = if (isUnderground) CalculatorEngine.TankType.CIRCULAR_UNDERGROUND
                                else CalculatorEngine.TankType.CIRCULAR_GROUND
                            },
                            label = { AppText(stringResource(R.string.tank_shape_circular), fontSize = AppFontSize.Caption) }
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TankInputField(capacity, stringResource(R.string.tank_capacity_m3), { capacity = it }, Modifier.weight(1f), capacityError)
                    TankInputField(height, stringResource(R.string.tank_height_m), { height = it }, Modifier.weight(1f), heightError)
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TankInputField(fcu, stringResource(R.string.tank_fcu_mpa), { fcu = it }, Modifier.weight(1f), fcuError)
                    TankInputField(fy, stringResource(R.string.tank_fy_mpa), { fy = it }, Modifier.weight(1f), fyError)
                }
            }

            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { selectedCode = it }
                )
            }

            item {
                AppText(stringResource(R.string.boq_site_title), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TankInputField(excavationDepth, stringResource(R.string.boq_excavation_depth), { excavationDepth = it }, Modifier.weight(1f), "")
                    TankInputField(blindingThickness, stringResource(R.string.boq_blinding_thickness), { blindingThickness = it }, Modifier.weight(1f), "")
                }
            }

            item {
                AppButton(
                    label = stringResource(R.string.tank_start_design),
                    onClick = {
                        if (!validateInputs()) return@AppButton
                        viewModel.excavationDepthM = excavationDepth.toDoubleOrNull() ?: 0.0
                        viewModel.blindingThicknessM = blindingThickness.toDoubleOrNull() ?: 0.0
                        viewModel.calculateTankPro(
                            type = selectedType,
                            capacity = capacity.toDoubleOrNull() ?: 50.0,
                            height = height.toDoubleOrNull() ?: 3.0,
                            fcu = fcu.toDoubleOrNull() ?: 30.0,
                            fy = fy.toDoubleOrNull() ?: 400.0,
                            code = selectedCode
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
            }

            result?.let { res ->
                item { SectionHeader(stringResource(R.string.tank_analysis_results), R.drawable.ic_calculator) }
                item {
                    val tankNotes = ValidationNotes.of(validationReport)
                    if (!tankNotes.isEmpty) ValidationWarningsCard(tankNotes)
                }


                // Scope banner: SBC 304-CR-18 1.4.8 excludes tanks/reservoirs, and no ACI 350 reference is verified,
                // so the SBC and ACI pages are generic member checks, never a tank design (never SAFE).
                if (res.code == DesignCode.SBC || res.code == DesignCode.ACI) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF757575).copy(alpha = 0.15f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFF757575))
                                Spacer(Modifier.width(8.dp))
                                AppText(
                                    stringResource(if (res.code == DesignCode.SBC) R.string.tank_scope_banner_sbc else R.string.tank_scope_banner_aci),
                                    fontSize = AppFontSize.Small,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item {
                    // Utilization above 1 is a failure only when the assessment is complete (it is not a verdict on an unsupported branch)
                    val tankFailed = !res.isSafe || (res.codeAcceptanceComplete && res.utilizationRatio > 1.0)
                    val ecoColor = when {
                        tankFailed -> Color.Red
                        !res.codeAcceptanceComplete -> Color(0xFF757575)   // Incomplete basis: neutral, a real failure above outranks it
                        res.utilizationRatio > 0.9 -> Color(0xFFFF9800)
                        res.utilizationRatio > 0.4 -> Color(0xFF4CAF50)
                        else -> Color(0xFF2196F3)
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (tankFailed) Icons.Default.Dangerous
                                            else if (!res.codeAcceptanceComplete) Icons.Default.Info
                                            else Icons.Default.Verified,
                                            contentDescription = null,
                                            tint = ecoColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        // Incomplete basis: no status word here; the ring in this row shows a dash.
                                        if (tankFailed || res.codeAcceptanceComplete) {
                                            AppText(
                                                if (tankFailed) stringResource(R.string.tank_design_unsafe)
                                                else if (res.utilizationRatio > 0.9) stringResource(R.string.section_high_utilization)
                                                else if (res.utilizationRatio > 0.4) stringResource(R.string.tank_design_ideal)
                                                else stringResource(R.string.tank_section_large),
                                                fontWeight = FontWeight.Bold,
                                                color = ecoColor
                                            )
                                        }
                                    }
                                    AppText(
                                        stringResource(R.string.consultant_ratio),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box(contentAlignment = Alignment.Center) {
                                    val animatedRatio by animateFloatAsState(
                                        targetValue = if (res.codeAcceptanceComplete || tankFailed) res.utilizationRatio.toFloat() else 0f,
                                        animationSpec = tween(1000), label = ""
                                    )
                                    CircularProgressIndicator(
                                        progress = { animatedRatio },
                                        modifier = Modifier.size(60.dp),
                                        strokeWidth = 6.dp,
                                        color = ecoColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        if (res.codeAcceptanceComplete || tankFailed) "${(res.utilizationRatio * 100).toInt()}%" else "–",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = AppFontSize.Small
                                    )
                                }
                            }
                        }
                    }
                }
                
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.1f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            ResultRow(stringResource(R.string.tank_wall_thickness), "${res.wallThickness.toInt()} mm")
                            ResultRow(stringResource(R.string.tank_base_thickness), "${res.baseThickness.toInt()} mm")
                            ResultRow(stringResource(R.string.tank_max_water_pressure), "${"%.1f".format(res.waterPressure)} kN/m²")
                            ResultRow(stringResource(R.string.tank_wall_reinforcement), res.wallReinforcement.barString)
                            ResultRow("Wall horizontal / أفقي", res.wallHorizontalBar.barString)
                            ResultRow(stringResource(R.string.lbl_concrete_volume), "${"%.3f".format(res.concreteVolume)} m³")
                            // The figure is printed only when a bar schedule produced it, with the label that says so.
                            // A design with no schedule printed "Steel (indicative ratio) 0.0 kg" here, over a sentence
                            // saying no weight is computed: a zero standing in for a number, and a label naming a basis
                            // the design does not have. The sheet already prints no line at all in that state.
                            if (res.steelFromSchedule) {
                                ResultRow(
                                    stringResource(R.string.tank_steel_schedule_label),
                                    "${"%.1f".format(res.steelWeight)} kg"
                                )
                            }
                            // The basis follows the figure: the schedule's total, or the statement that no schedule was
                            // issued and no weight is computed.
                            // The sentence and its Arabic resource are chosen by one rule, in two functions that
                            // take the same two flags: a screen cannot pick a resource the sentence does not say.
                            SteelBasisNote(
                                com.civileg.app.domain.calculations.base.TankSteelBasis.note(
                                    res.steelFromSchedule, res.type.name.contains("CIRCULAR")
                                ),
                                com.civileg.app.ui.compose.components.common.tankSteelNoteRes(
                                    res.steelFromSchedule, res.type.name.contains("CIRCULAR")
                                )
                            )
                        }
                    }
                }

                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.tk_calc_steps)) }

                    // The basis the sheet prints and the page did not: the clause lines the engine applied, the cover it
                    // adopted, the development and lap a bar is cut to, and the notes beside each bar group. Behind one
                    // control rather than printed across the results, because this is explanation and the numbers above
                    // it are the answer. The lines come from TankBasis, which calls the same functions the sheet calls,
                    // so the page cannot word the same design differently from the paper.
                    val basis = TankBasis.groups(
                        codeRefs = res.codeRefs,
                        coverMm = res.coverMm,
                        wallCount = res.wallVerticalBar.numBars,
                        wallDiaMm = res.wallVerticalBar.diameter.toDouble(),
                        wallSpacingMm = res.wallVerticalBar.spacing,
                        wallPlaceable = res.wallVerticalBar.placeable,
                        horizontalDiaMm = res.wallHorizontalBar.diameter.toDouble().takeIf { it > 0.0 },
                        horizontalSpacingMm = res.wallHorizontalBar.spacing.takeIf { it > 0.0 },
                        bondLengths = res.bondLengths
                    )
                    if (!basis.isEmpty) {
                        item {
                            CollapsibleCard(
                                title = stringResource(R.string.tank_basis_title),
                                icon = Icons.Default.Info
                            ) {
                                TankBasisGroup(stringResource(R.string.tank_basis_clauses), basis.clauses)
                                TankBasisGroup(stringResource(R.string.tank_basis_cover), basis.cover)
                                TankBasisGroup(stringResource(R.string.tank_basis_development), basis.development)
                                TankBasisGroup(stringResource(R.string.tank_basis_bars), basis.barNotes)
                            }
                        }
                    }

                    // The designed bars, from the one schedule this card and the PDF share (TankBarSchedule). Empty only
                    // when the generator refuses the case - a circular tank today - and then no card is drawn rather
                    // than a schedule assembled on the page.
                    val bbsEntries = TankBarSchedule.entries(res)
                    // A refusal is a card with a sentence, not an absent card: the circular tank issues no schedule and
                    // the page says so where the table would be.
                    val bbsNoneWhy = TankBarSchedule.refusal(res)
                    if (bbsEntries.isNotEmpty() || bbsNoneWhy != null) {
                        item {
                            BbsTableCard(
                                bbsEntries,
                                title = stringResource(R.string.tk_bbs_title),
                                // The wall horizontal bars are designed and not scheduled, so the total is partial and
                                // the label says so; the note naming the group is in the PDF, not on the page.
                                totalIsPartial = TankBarSchedule.withheld(res).isNotEmpty(),
                                // The sentence, not just the "partial" label: which group is missing and its bar.
                                partialWhy = TankBarSchedule.withheld(res).joinToString(" ").ifBlank { null },
                                noneWhy = bbsNoneWhy
                            )
                        }
                    }

                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.tk_boq_title)) }
                    }
                }

                if (res.safetyChecks.isNotEmpty()) {
                    item {
                        SafetyChecksCard(
                            title = stringResource(R.string.safety_checks),
                            // Every check the engine produced, in its order. A tank check the engine did not run (the code scope
                            // row, the cantilever wall height, the crack-control grade, the floor model, uplift) keeps its row and
                            // states its reason; dropping it made the page read as a tank design with nothing left out.
                            rows = res.safetyChecks.map { it.cardRow() }
                        )
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "tank_export_pdf",
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { /* Handle complete */ }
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
                        1 -> (480 * wRatio).toInt().coerceIn(300, 600)
                        2 -> (320 * wRatio).toInt().coerceIn(220, 450)
                        3 -> (580 * wRatio).toInt().coerceIn(380, 750)
                        else -> (780 * wRatio).toInt().coerceIn(500, 1000)
                    }
                    // The strip picks what the card shows. Strip index 1 (3D perspective) has no sheet equivalent and uses the
                    // perspective drawing; the other indexes are views of the same sheet the PDF and the DXF use.
                    val sheetView = when (selectedViewMode) {
                        2 -> com.civileg.app.utils.ElementDxfDrawings.SheetView.SECTION
                        3 -> com.civileg.app.utils.ElementDxfDrawings.SheetView.REINFORCEMENT
                        else -> com.civileg.app.utils.ElementDxfDrawings.SheetView.ALL
                    }
                    val useSheet = selectedViewMode != 1
                    val fittedHeight = androidx.compose.runtime.remember(res, screenW, sheetView) {
                        viewModel.buildDxfDrawing(sheetView)?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, screenW.value - 32f, 1000) }
                    }
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.tank_drawing_title),
                        subtitle = stringResource(R.string.tank_drawing_subtitle),
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.view_perspective), stringResource(R.string.view_section), stringResource(R.string.view_reinforcement)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingHeightDp = (if (useSheet) fittedHeight else null) ?: drawingHeight,
                        drawingContent = {
                            // The sheet is the same drawing the PDF and the DXF export use; the strip selects the part shown.
                            val tankSheet = androidx.compose.runtime.remember(res, sheetView) { viewModel.buildDxfDrawing(sheetView) }
                            if (tankSheet != null && useSheet) {
                                androidx.compose.runtime.key(sheetView) {
                                    com.civileg.app.ui.compose.components.drawings.DxfSheetView(
                                        tankSheet, Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                            ProfessionalTankDrawing(
                                tankType = selectedType.displayName,
                                length = res.length,
                                width = res.width,
                                height = res.height,
                                wallThickness = res.wallThickness,
                                baseThickness = res.baseThickness,
                                waterLevel = res.waterDepthMm / 1000.0, // metres: the depth the design used, read from the result
                                verticalRebarDia = res.wallVerticalBar.diameter.toDouble(),
                                verticalRebarSpacing = res.wallVerticalBar.spacing.toDouble(),
                                horizontalRebarDia = res.wallHorizontalBar.diameter.toDouble(),
                                horizontalRebarSpacing = res.wallHorizontalBar.spacing.toDouble(),
                                foundationDepth = 0.0, // the old 0.3H soil depth was an invented value the engine never uses
                                viewMode = selectedViewMode,
                                resultSummary = tankDrawingSummary(res),
                                designCode = res.code,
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
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    ProfessionalTankDrawing(
                        tankType = selectedType.displayName,
                        length = res.length,
                        width = res.width,
                        height = res.height,
                        wallThickness = res.wallThickness,
                        baseThickness = res.baseThickness,
                        waterLevel = res.waterDepthMm / 1000.0, // metres: the depth the design used, read from the result
                        verticalRebarDia = res.wallVerticalBar.diameter.toDouble(),
                        verticalRebarSpacing = res.wallVerticalBar.spacing.toDouble(),
                        horizontalRebarDia = res.wallHorizontalBar.diameter.toDouble(),
                        horizontalRebarSpacing = res.wallHorizontalBar.spacing.toDouble(),
                        foundationDepth = 0.0, // the old 0.3H soil depth was an invented value the engine never uses
                        viewMode = 0,
                        resultSummary = tankDrawingSummary(res),
                                designCode = res.code,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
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
                        "Calculating... / جاري الحساب...",
                        fontSize = AppFontSize.Body,
                        color = Color.Gray
                    )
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
                        label = { AppText(stringResource(R.string.tank_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = Color.Gray, fontSize = AppFontSize.Small)
                    } else {
                        projects.forEach { project ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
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
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The only way to keep the saved tank and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second tank is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveTankAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveTank(pId, designName, it) }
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
private fun TankTypeChip(type: CalculatorEngine.TankType, label: String, selected: CalculatorEngine.TankType, onSelect: (CalculatorEngine.TankType) -> Unit) {
    FilterChip(
        selected = type == selected,
        onClick = { onSelect(type) },
        label = { AppText(label) },
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun SectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(id = iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun TankInputField(value: String, label: String, onValueChange: (String) -> Unit, modifier: Modifier, errorText: String = "") {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { AppText(label) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            isError = errorText.isNotEmpty(),
            supportingText = if (errorText.isNotEmpty()) {{ AppText(errorText, color = MaterialTheme.colorScheme.error) }} else null
        )
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label)
        AppText(value, fontWeight = FontWeight.Bold)
    }
}
}

/** The shape of a tank type, for the shape chips. */
internal fun isCircularTank(type: CalculatorEngine.TankType): Boolean =
    type == CalculatorEngine.TankType.CIRCULAR_GROUND ||
        type == CalculatorEngine.TankType.CIRCULAR_UNDERGROUND ||
        type == CalculatorEngine.TankType.CIRCULAR_ELEVATED

/** The same tank on the ground: the underground switch going off must not change the shape the user chose. */
internal fun groundTypeOf(type: CalculatorEngine.TankType): CalculatorEngine.TankType = when (type) {
    CalculatorEngine.TankType.CIRCULAR_GROUND,
    CalculatorEngine.TankType.CIRCULAR_UNDERGROUND,
    CalculatorEngine.TankType.CIRCULAR_ELEVATED -> CalculatorEngine.TankType.CIRCULAR_GROUND
    else -> CalculatorEngine.TankType.RECTANGULAR_GROUND
}

/** The same tank underground: the switch going on must not change the shape the user chose. */
internal fun undergroundTypeOf(type: CalculatorEngine.TankType): CalculatorEngine.TankType = when (type) {
    CalculatorEngine.TankType.CIRCULAR_GROUND,
    CalculatorEngine.TankType.CIRCULAR_UNDERGROUND,
    CalculatorEngine.TankType.CIRCULAR_ELEVATED -> CalculatorEngine.TankType.CIRCULAR_UNDERGROUND
    else -> CalculatorEngine.TankType.UNDERGROUND
}

/**
 * One group inside the basis control: its label, then the sheet's own lines.
 *
 * Nothing is drawn for an empty group, so a design whose result carries no development length shows no heading for one
 * rather than a heading with nothing under it.
 */
@Composable
private fun TankBasisGroup(label: String, lines: List<String>) {
    if (lines.isEmpty()) return
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        AppText(label, fontWeight = FontWeight.Bold, fontSize = AppFontSize.Caption)
        lines.forEach { line ->
            AppText(line, fontSize = AppFontSize.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
