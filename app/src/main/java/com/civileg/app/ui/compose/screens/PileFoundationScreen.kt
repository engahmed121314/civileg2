package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.entities.DesignCode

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.livedata.observeAsState
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.*
import com.civileg.app.ui.compose.components.EngineNotesCard
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.PileSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalPileDrawing
import com.civileg.app.ui.compose.components.drawings.pileDrawingSummary
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.viewmodel.PileFoundationViewModel
import com.civileg.app.viewmodel.ProjectViewModel
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PileFoundationScreen(
    viewModel: PileFoundationViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val bbsEntries by viewModel.bbsEntries.collectAsState()
    val boqRows by viewModel.boqRows.collectAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val error by viewModel.error.observeAsState()
    // The projects a design can be saved into, and the dialog's own state. selectedProjectId starts at the page's
    // project when it was opened from one - FootingScreen.kt:138 does the same - so a page reached from a project
    // saves into that project instead of asking the user to pick it again.
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    var showSaveDialog by remember { mutableStateOf(false) }
    var designName by remember { mutableStateOf("") }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }

    // PDF drawing capture: the export embeds the view that is on screen right now.
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val captureScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()
    // Hoisted out of the drawing item so the invisible capture area (below the list) can
    // render the same tab the user has selected.
    var selectedViewMode by remember { mutableStateOf(0) }

    // Show errors via Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    // ── Pile type & soil type selectors ──
    var expandedPileType by remember { mutableStateOf(false) }
    var expandedSoilType by remember { mutableStateOf(false) }
    var expandedPattern by remember { mutableStateOf(false) }
    var selectedPileType by remember { mutableStateOf(PileType.BORED) }
    var selectedSoilType by remember { mutableStateOf(SoilType.CLAY) }
    var selectedPattern by remember { mutableStateOf("2x2") }

    // ── Pile geometry ──
    var pileDiameter by remember { mutableStateOf("600") }
    var pileLength by remember { mutableStateOf("15") }
    var numberOfPiles by remember { mutableStateOf("4") }
    var spacing by remember { mutableStateOf("3") }

    // ── Loads ──
    var axialLoad by remember { mutableStateOf("2000") }
    var lateralLoad by remember { mutableStateOf("100") }
    var momentLoad by remember { mutableStateOf("50") }

    // ── Material ──
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var fyp by remember { mutableStateOf("400") }

    // ── Soil parameters ──
    var cu by remember { mutableStateOf("50") }
    var phi by remember { mutableStateOf("30") }
    // PILE-02: blank means not entered; the engine then asks for the value with a plain prompt
    // instead of estimating settlement from an assumed modulus.
    var soilModulusEs by remember { mutableStateOf("") }
    var allowableSettlement by remember { mutableStateOf("") }
    // PILE-NSF-5: the dragload depth is entered, never assumed. An empty field is not a depth of zero.
    var settlingLayerDepth by remember { mutableStateOf("") }
    var gammaSoil by remember { mutableStateOf("18") }
    var waterTableDepth by remember { mutableStateOf("5") }
    var embedmentDepth by remember { mutableStateOf("1.5") }
    var safetyFactor by remember { mutableStateOf("3") }
    var selectedLoadCase by remember { mutableStateOf(com.civileg.app.domain.PileLoadCase.NORMAL) }
    var scourDepth by remember { mutableStateOf("0") }

    // Site quantities (cap excavation / blinding)
    var excavationDepth by remember { mutableStateOf("1.5") }
    var workingSpace by remember { mutableStateOf("0.5") }
    var blindingThickness by remember { mutableStateOf("0.1") }

    // ── Eccentricity ──
    var eccentricityX by remember { mutableStateOf("0") }
    var eccentricityY by remember { mutableStateOf("0") }

    // ── Pile cap / column ──
    var capCover by remember { mutableStateOf("75") }
    var columnWidth by remember { mutableStateOf("400") }
    var columnLength by remember { mutableStateOf("400") }

    // ── Design code (ADR-002: per-code engine dispatch) ──
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    // The strength entry is fcu (cube) for ECP and f'c (cylinder) for SBC/ACI; no conversion is applied, so switching between them clears it.
    var strengthNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var calculatedCode by remember { mutableStateOf(defaultDesignCode()) }

    // ── Expandable sections ──
    var showSoilParams by remember { mutableStateOf(true) }
    var showCapParams by remember { mutableStateOf(true) }
    var showAdvanced by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.pile_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ─── HEADER ─────────────────────────────────────────
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Foundation,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(stringResource(R.string.pile_header_ecp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // ─── DESIGN CODE ────────────────────────────────────
            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { code ->
                        if ((selectedCode == DesignCode.ECP) != (code == DesignCode.ECP)) {
                            strengthNotice = Pair(selectedCode == DesignCode.ECP, fcu)
                            fcu = ""
                        }
                        selectedCode = code
                    }
                )
            }
            strengthNotice?.let { n ->
                item {
                    AppText(
                        stringResource(if (n.first) R.string.slab_fcu_cleared else R.string.slab_fc_cleared, n.second.ifBlank { "-" }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            // ─── PILE TYPE & SOIL TYPE ────────────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.pile_config_section), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))

                        // Pile type selector
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(stringResource(R.string.pile_type), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ExposedDropdownMenuBox(
                                    expanded = expandedPileType,
                                    onExpandedChange = { expandedPileType = !expandedPileType }
                                ) {
                                    OutlinedTextField(
                                        value = selectedPileType.displayName,
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedPileType) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expandedPileType,
                                        onDismissRequest = { expandedPileType = false }
                                    ) {
                                        PileType.entries.forEach { type ->
                                            DropdownMenuItem(
                                                text = { AppText(type.displayName) },
                                                onClick = { selectedPileType = type; expandedPileType = false }
                                            )
                                        }
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(stringResource(R.string.pile_soil_type), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ExposedDropdownMenuBox(
                                    expanded = expandedSoilType,
                                    onExpandedChange = { expandedSoilType = !expandedSoilType }
                                ) {
                                    OutlinedTextField(
                                        value = selectedSoilType.displayName,
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedSoilType) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expandedSoilType,
                                        onDismissRequest = { expandedSoilType = false }
                                    ) {
                                        SoilType.entries.forEach { type ->
                                            DropdownMenuItem(
                                                text = { AppText(type.displayName) },
                                                onClick = { selectedSoilType = type; expandedSoilType = false }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ─── PILE GEOMETRY ───────────────────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.pile_geometry_section), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PileInputField(pileDiameter, stringResource(R.string.pile_diameter), { pileDiameter = it }, Modifier.weight(1f))
                            PileInputField(pileLength, stringResource(R.string.pile_length), { pileLength = it }, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PileInputField(numberOfPiles, stringResource(R.string.pile_num_piles), { numberOfPiles = it }, Modifier.weight(1f), KeyboardType.Number)
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(stringResource(R.string.pile_pattern), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ExposedDropdownMenuBox(
                                    expanded = expandedPattern,
                                    onExpandedChange = { expandedPattern = !expandedPattern }
                                ) {
                                    OutlinedTextField(
                                        value = selectedPattern,
                                        onValueChange = {},
                                        readOnly = true,
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedPattern) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    ExposedDropdownMenu(
                                        expanded = expandedPattern,
                                        onDismissRequest = { expandedPattern = false }
                                    ) {
                                        listOf("1x1", "2x1", "2x2", "3x2", "3x3", "4x3", "4x4").forEach { p ->
                                            DropdownMenuItem(
                                                text = { AppText(p) },
                                                onClick = { selectedPattern = p; expandedPattern = false }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        PileInputField(spacing, stringResource(R.string.pile_spacing_dia), { spacing = it }, Modifier.fillMaxWidth())
                    }
                }
            }

            // ─── LOADS ────────────────────────────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ArrowDownward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            AppText(stringResource(R.string.pile_loads_section), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PileInputField(axialLoad, stringResource(R.string.pile_axial_load), { axialLoad = it }, Modifier.weight(1f))
                            PileInputField(lateralLoad, stringResource(R.string.pile_lateral_load), { lateralLoad = it }, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        PileInputField(momentLoad, stringResource(R.string.pile_moment_load), { momentLoad = it }, Modifier.fillMaxWidth())
                    }
                }
            }

            // ─── MATERIAL STRENGTHS ───────────────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Science, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            AppText(stringResource(R.string.pile_materials_section), fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PileInputField(fcu, if (selectedCode == DesignCode.ECP) stringResource(R.string.pile_fcu) else stringResource(R.string.slab_fc_cylinder_label), { fcu = it; strengthNotice = null }, Modifier.weight(1f))
                            PileInputField(fy, stringResource(R.string.pile_fy_cap), { fy = it }, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        PileInputField(fyp, stringResource(R.string.pile_fy_pile), { fyp = it }, Modifier.fillMaxWidth())
                    }
                }
            }

            // ─── SOIL PARAMETERS (expandable) ─────────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Landscape, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                AppText(stringResource(R.string.pile_soil_params_section), fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { showSoilParams = !showSoilParams }) {
                                Icon(
                                    if (showSoilParams) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle"
                                )
                            }
                        }

                        if (showSoilParams) {
                            Spacer(Modifier.height(12.dp))

                            // Dynamic soil fields based on type
                            // PILE-02: the cu field doubles as intact rock strength qu for rock sockets,
                            // same pattern as the cube/cylinder strength field convention.
                            if (selectedSoilType == SoilType.CLAY || selectedSoilType == SoilType.ROCK) {
                                PileInputField(
                                    cu,
                                    stringResource(if (selectedSoilType == SoilType.ROCK) R.string.pile_qu_rock else R.string.pile_cu),
                                    { cu = it },
                                    Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            if (selectedSoilType == SoilType.SAND) {
                                PileInputField(phi, stringResource(R.string.pile_phi), { phi = it }, Modifier.fillMaxWidth())
                                Spacer(Modifier.height(8.dp))
                            }
                            // PILE-02: settlement needs the soil modulus and the limit from the user;
                            // rock sockets have no settlement row, so no fields there.
                            if (selectedSoilType != SoilType.ROCK) {
                                // PILE-NSF-5: the settling-layer depth the dragload acts over. Empty means
                                // no dragload and a plain prompt, not a depth of zero.
                                PileInputField(
                                    settlingLayerDepth,
                                    stringResource(R.string.pile_settling_layer),
                                    { settlingLayerDepth = it },
                                    Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    PileInputField(soilModulusEs, stringResource(R.string.pile_soil_modulus_es), { soilModulusEs = it }, Modifier.weight(1f))
                                    PileInputField(allowableSettlement, stringResource(R.string.pile_allowable_settlement), { allowableSettlement = it }, Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PileInputField(gammaSoil, stringResource(R.string.pile_gamma), { gammaSoil = it }, Modifier.weight(1f))
                                PileInputField(waterTableDepth, stringResource(R.string.pile_water_table), { waterTableDepth = it }, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PileInputField(embedmentDepth, stringResource(R.string.pile_embedment), { embedmentDepth = it }, Modifier.weight(1f))
                                PileInputField(safetyFactor, stringResource(R.string.pile_fos), { safetyFactor = it }, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            // PILE-FOS-UI-1: load case sets the factor of safety, the design reference
                            AppText(stringResource(R.string.pile_load_case), style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.civileg.app.domain.PileLoadCase.values().forEach { lc ->
                                    FilterChip(
                                        selected = selectedLoadCase == lc,
                                        onClick = { selectedLoadCase = lc },
                                        label = {
                                            AppText(
                                                when (lc) {
                                                    com.civileg.app.domain.PileLoadCase.NORMAL -> stringResource(R.string.pile_lc_normal)
                                                    com.civileg.app.domain.PileLoadCase.WIND -> stringResource(R.string.pile_lc_wind)
                                                    com.civileg.app.domain.PileLoadCase.SEISMIC -> stringResource(R.string.pile_lc_seismic)
                                                } + " (FS " + lc.fos + ")"
                                            )
                                        }
                                    )
                                }
                            }
                            if (selectedLoadCase != com.civileg.app.domain.PileLoadCase.NORMAL) {
                                AppText(stringResource(R.string.pile_lc_note), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // ─── PILE CAP & COLUMN (expandable) ──────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Domain, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                AppText(stringResource(R.string.pile_cap_col_section), fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { showCapParams = !showCapParams }) {
                                Icon(
                                    if (showCapParams) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle"
                                )
                            }
                        }

                        if (showCapParams) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PileInputField(columnWidth, stringResource(R.string.pile_col_width), { columnWidth = it }, Modifier.weight(1f))
                                PileInputField(columnLength, stringResource(R.string.pile_col_length), { columnLength = it }, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            PileInputField(capCover, stringResource(R.string.pile_conc_cover), { capCover = it }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // ─── ADVANCED PARAMETERS (expandable) ────────────────
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                AppText(stringResource(R.string.pile_advanced_section), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { showAdvanced = !showAdvanced }) {
                                Icon(
                                    if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle"
                                )
                            }
                        }

                        if (showAdvanced) {
                            Spacer(Modifier.height(12.dp))
                            AppText(stringResource(R.string.pile_eccentricities), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PileInputField(eccentricityX, stringResource(R.string.pile_ex), { eccentricityX = it }, Modifier.weight(1f))
                                PileInputField(eccentricityY, stringResource(R.string.pile_ey), { eccentricityY = it }, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            PileInputField(scourDepth, stringResource(R.string.pile_scour), { scourDepth = it }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f)
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        AppText(stringResource(R.string.boq_site_title), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PileInputField(excavationDepth, stringResource(R.string.boq_excavation_depth), { excavationDepth = it }, Modifier.weight(1f))
                            PileInputField(workingSpace, stringResource(R.string.boq_working_space), { workingSpace = it }, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        PileInputField(blindingThickness, stringResource(R.string.boq_blinding_thickness), { blindingThickness = it }, Modifier.fillMaxWidth())
                    }
                }
            }

            // ─── ERROR DISPLAY ────────────────────────────────────
            error?.let { err ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0x22FF0000)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Error, null, tint = Color.Red)
                            Spacer(Modifier.width(8.dp))
                            AppText(err, color = Color.Red, fontSize = 13.sp)
                        }
                    }
                }
            }

            // ─── DESIGN BUTTON ────────────────────────────────────
            item {
                // The design reads the soil, the embedment and the cap geometry, so a blank one of those used to design on
                // a number nobody typed: phi fell back to 30 degrees, gamma to 18 kN/m3, cu to 50 kPa, the water table to
                // 5 m, the embedment to 1.5 m and the safety factor to 3.0. A bearing capacity computed on an assumed
                // friction angle is a fabricated number, so those fields are required now. cu and phi are alternatives -
                // a clay design reads cu, a sand design reads phi - so the gate asks for one of them, not both.
                val soilKnown = cu.toDoubleOrNull()?.let { it > 0 } == true || phi.toDoubleOrNull()?.let { it > 0 } == true
                val inputValid = axialLoad.toDoubleOrNull()?.let { it > 0 } == true
                        && pileDiameter.toDoubleOrNull()?.let { it > 0 } == true
                        && pileLength.toDoubleOrNull()?.let { it > 0 } == true
                        && fcu.toDoubleOrNull()?.let { it > 0 } == true
                        && fy.toDoubleOrNull()?.let { it > 0 } == true
                        && numberOfPiles.toIntOrNull()?.let { it > 0 } == true
                        && soilKnown
                        && gammaSoil.toDoubleOrNull()?.let { it > 0 } == true
                        && waterTableDepth.toDoubleOrNull()?.let { it >= 0 } == true
                        && embedmentDepth.toDoubleOrNull()?.let { it > 0 } == true
                        && safetyFactor.toDoubleOrNull()?.let { it > 0 } == true
                        && capCover.toDoubleOrNull()?.let { it > 0 } == true
                        && columnWidth.toDoubleOrNull()?.let { it > 0 } == true
                        && columnLength.toDoubleOrNull()?.let { it > 0 } == true

                AppButton(
                    label = stringResource(R.string.pile_design_button),
                    onClick = {
                        if (!inputValid) return@AppButton
                        viewModel.excavationDepthM = excavationDepth.toDoubleOrNull() ?: 0.0
                        viewModel.workingSpaceM = workingSpace.toDoubleOrNull() ?: 0.5
                        viewModel.blindingThicknessM = blindingThickness.toDoubleOrNull() ?: 0.0
                        calculatedCode = selectedCode
                        viewModel.designPileFoundation(
                            pileType = selectedPileType,
                            pileDiameter = pileDiameter.toDouble()!!,
                            pileLength = pileLength.toDouble()!!,
                            numberOfPiles = numberOfPiles.toInt()!!,
                            spacing = spacing.toDouble() ?: 3.0,
                            axialLoad = axialLoad.toDouble()!!,
                            lateralLoad = lateralLoad.toDoubleOrNull() ?: 0.0,
                            momentLoad = momentLoad.toDoubleOrNull() ?: 0.0,
                            fcu = fcu.toDouble()!!,
                            fy = fy.toDouble()!!,
                            fyp = fyp.toDoubleOrNull() ?: fy.toDouble()!!,
                            soilType = selectedSoilType,
                            // 0.0 is the engine's "not used": a blank cu or phi is a soil the design did not read,
                            // not a clay at 50 kPa. The gate above requires one of the two.
                            cu = cu.toDoubleOrNull() ?: 0.0,
                            phi = phi.toDoubleOrNull() ?: 0.0,
                            gammaSoil = gammaSoil.toDouble()!!,
                            waterTableDepth = waterTableDepth.toDouble()!!,
                            embedmentDepth = embedmentDepth.toDouble()!!,
                            safetyFactor = safetyFactor.toDouble()!!,
                            loadCase = selectedLoadCase,
                            pileGroupPattern = selectedPattern,
                            eccentricityX = eccentricityX.toDoubleOrNull() ?: 0.0,
                            eccentricityY = eccentricityY.toDoubleOrNull() ?: 0.0,
                            scourDepth = scourDepth.toDoubleOrNull() ?: 0.0,
                            capConcreteCover = capCover.toDouble()!!,
                            columnWidth = columnWidth.toDouble()!!,
                            columnLength = columnLength.toDouble()!!,
                            code = selectedCode,
                            soilModulusEsMpa = soilModulusEs.toDoubleOrNull() ?: 0.0,
                            allowableSettlementMm = allowableSettlement.toDoubleOrNull() ?: 0.0,
                            settlingLayerDepth = settlingLayerDepth.toDoubleOrNull()
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading && inputValid,
                    loading = isLoading,
                    icon = Icons.Default.Engineering
                )
            }

            // ─── RESULTS SECTION ──────────────────────────────────
            result?.let { res ->
                val cap = res.capResult
                val capacity = res.capacityResult
                val group = res.groupResult
                val settlement = res.settlementResult
                val reinf = res.pileReinforcement

                // ── Status Card ──
                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.pile_calc_steps_title)) }

                    if (bbsEntries.isNotEmpty()) {
                        item { BbsTableCard(bbsEntries, title = stringResource(R.string.pile_bbs_title)) }
                    }

                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.pile_boq_title)) }
                        // One line beside the quantities, the way a unit sits beside a figure. The numbers above are a
                        // ratio estimate, not designed reinforcement, and a reader has to see that where they read them.
                        if (!res.steelIsDesigned) {
                            item {
                                AppText(
                                    stringResource(R.string.pile_quantities_ratio_estimate),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item {
                    // PILE-02: one verdict, SAFE or NOT SAFE, from the engine's isSafe alone.
                    // Three states, not two: a check that failed, a condition the app declined to assess, and a
                    // missing input are three different messages to a reader, and only the first is his design failing.
                    val verdict = res.verdict
                    val statusColor = when (verdict) {
                        com.civileg.app.domain.calculations.base.PileVerdict.NOT_ESTABLISHED ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        com.civileg.app.domain.calculations.base.PileVerdict.NOT_SAFE -> MaterialTheme.colorScheme.error
                        com.civileg.app.domain.calculations.base.PileVerdict.SAFE -> MaterialTheme.colorScheme.primary
                        null -> if (res.isSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    }
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ),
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
                                        // Neither a tick nor a warning for the middle state: a tick would read as a
                                        // pass and a warning as a failure, and it is neither.
                                        Icon(
                                            when (verdict) {
                                                com.civileg.app.domain.calculations.base.PileVerdict.SAFE -> Icons.Default.Verified
                                                com.civileg.app.domain.calculations.base.PileVerdict.NOT_ESTABLISHED -> Icons.Default.Info
                                                else -> Icons.Default.Warning
                                            },
                                            contentDescription = null, tint = statusColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            stringResource(
                                                when (verdict) {
                                                    com.civileg.app.domain.calculations.base.PileVerdict.SAFE -> R.string.pile_safe
                                                    com.civileg.app.domain.calculations.base.PileVerdict.NOT_ESTABLISHED ->
                                                        R.string.pile_status_not_established
                                                    else -> R.string.pile_status_failed
                                                }
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = statusColor
                                        )
                                    }
                                    AppText(
                                        "${calculatedCode.displayName} • ${res.pileType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Utilization gauge
                                Box(contentAlignment = Alignment.Center) {
                                    val animatedRatio by animateFloatAsState(
                                        targetValue = res.utilizationRatio.toFloat().coerceIn(0f, 1.5f),
                                        animationSpec = tween(1000), label = ""
                                    )
                                    CircularProgressIndicator(
                                        progress = { animatedRatio.coerceIn(0f, 1f) },
                                        modifier = Modifier.size(60.dp),
                                        strokeWidth = 6.dp,
                                        color = when {
                                            res.utilizationRatio > 1.0 -> Color.Red
                                            res.utilizationRatio > 0.9 -> Color(0xFFFF9800)
                                            res.utilizationRatio > 0.4 -> Color(0xFF4CAF50)
                                            else -> Color(0xFF2196F3)
                                        },
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        "${(res.utilizationRatio * 100).toInt()}%",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            // Warnings, split by what they are for. A BUILDING line changes how the piles or the
                            // cap are built - a geometry the cap cannot take, a refusal, a failed check - and it is
                            // printed. A NOT_ASSESSED line says a check did not run or an input it needs is missing,
                            // and it is printed too: it is the reason this design is not SAFE, so a reader who has to
                            // press a button to see it reads the capacity above as a design. An EXPLANATION says what
                            // a check that ran did or did not assess: it belongs in the report, and here it starts
                            // folded so it cannot crowd the lines that change the design. The split is the engines'
                            // own kinds, never a guess from the text.
                            if (res.warnings.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(8.dp))
                                PileWarningLines(
                                    building = res.buildingWarnings,
                                    notAssessed = res.notAssessedWarnings,
                                    explanation = res.explanationWarnings,
                                    accent = Color(0xFFFF9800),
                                    fontSize = AppFontSize.Small
                                )
                            }
                        }
                    }
                }

                // ── Pile Capacity Card ──
                item {
                    ResultCard(
                        title = stringResource(R.string.pile_capacity_card),
                        icon = Icons.Default.Speed
                    ) {
                        ResultRow(stringResource(R.string.pile_ultimate_cap), "${"%.1f".format(capacity.ultimateCapacity)} kN")
                        ResultRow(stringResource(R.string.pile_allowable_cap), "${"%.1f".format(capacity.allowableCapacity)} kN")
                        ResultRow(stringResource(R.string.pile_shaft_res), "${"%.1f".format(capacity.shaftResistance)} kN")
                        ResultRow(stringResource(R.string.pile_end_bearing), "${"%.1f".format(capacity.endBearingResistance)} kN")
                        ResultRow(stringResource(R.string.pile_fos), "${"%.1f".format(capacity.fs)}")
                        // The card used to print axialLoad / numberOfPiles, the average, which is the smallest pile in
                        // the group, while the sheet checked the elastic governing pile the engines store as
                        // governingPileLoadKn. The governing value stands in its place; the average is only used when
                        // the result carries no distribution. Naming the pile beside the number is a follow-up: the
                        // engine's label is an English string, and a localised one needs a key in both strings files.
                        val perPileLoad = pileCardLoadPerPile(res.governingPileLoadKn, res.axialLoad, res.numberOfPiles)
                        ResultRow(stringResource(R.string.pile_load_per_pile), "${"%.1f".format(perPileLoad)} kN")
                        if (res.negativeSkinFriction > 0.01) {
                            ResultRow(stringResource(R.string.pile_dragload), "${"%.1f".format(res.negativeSkinFriction)} kN")
                            ResultRow(stringResource(R.string.pile_design_axial), "${"%.1f".format(perPileLoad + res.negativeSkinFriction)} kN")
                        }
                    }
                }

                // ── Group Efficiency Card ──
                item {
                    ResultCard(
                        title = stringResource(R.string.pile_group_eff_card),
                        icon = Icons.Default.GridView
                    ) {
                        ResultRow(stringResource(R.string.pile_pattern), "${group.pattern} (${group.numberOfPiles} piles)")
                        // The layout check reads the spacing and the pattern off the result. When the record does not carry
                        // them, the check did not run, and that is said here rather than left looking passed.
                        if (res.pileSpacingMm <= 0.0 || res.pilePattern.isBlank()) {
                            // The status line comes first: the pattern row beside it prints a half-empty pattern and
                            // the spacing row prints 0 mm, and neither of those is a verdict. This line says the
                            // layout was not checked, in the page's own words, and the sentence under it says why.
                            AppText(
                                stringResource(R.string.pile_layout_not_checked),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            AppText(
                                stringResource(R.string.pile_layout_check_not_run),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ResultRow(stringResource(R.string.rebar_excess_mod), "${"%.3f".format(group.efficiencyFactor)}")
                        ResultRow(stringResource(R.string.pile_indiv_cap), "${"%.1f".format(group.individualCapacity)} kN")
                        ResultRow(stringResource(R.string.pile_group_cap), "${"%.1f".format(group.groupCapacity)} kN")
                        ResultRow(stringResource(R.string.rebar_bar_spacing_label), "${group.spacing.toInt()} mm")
                    }
                }

                // ── Settlement Card ──
                // PILE-02: hidden when the settlement inputs were not entered (the prompt sits in the warnings).
                if (settlement.computed) {
                item {
                    ResultCard(
                        title = stringResource(R.string.pile_settlement_card),
                        icon = Icons.Default.Height
                    ) {
                        ResultRow(stringResource(R.string.pile_immediate_set), "${"%.2f".format(settlement.immediateSettlement)} mm")
                        if (settlement.consolidationSettlement > 0.01) {
                            ResultRow(stringResource(R.string.pile_consolidation), "${"%.2f".format(settlement.consolidationSettlement)} mm")
                        }
                        ResultRow(stringResource(R.string.pile_total_set), "${"%.2f".format(settlement.totalSettlement)} mm")
                        ResultRow(stringResource(R.string.pile_allowable_set), "${"%.1f".format(settlement.allowableSettlement)} mm")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AppText(stringResource(R.string.pile_status))
                            AppText(
                                if (settlement.isOk) stringResource(R.string.pile_ok) else stringResource(R.string.pile_exceeds),
                                fontWeight = FontWeight.Bold,
                                color = if (settlement.isOk) Color(0xFF2E7D32) else Color(0xFFC62828)
                            )
                        }
                    }
                }
                }

                // ── Lateral Capacity Card ──
                if (res.lateralCapacity > 0) {
                    item {
                        ResultCard(
                            title = stringResource(R.string.pile_lateral_cap_card),
                            icon = Icons.Default.SwapHoriz
                        ) {
                            ResultRow(stringResource(R.string.pile_allow_lateral), "${"%.1f".format(res.lateralCapacity)} kN")
                            ResultRow(stringResource(R.string.pile_applied_lateral), "${"%.1f".format(res.lateralLoad / res.numberOfPiles)} kN/pile")
                            ResultRow(stringResource(R.string.steel_util_ratio), "${"%.0f".format(res.lateralUtilizationRatio * 100)}%")
                            if (res.negativeSkinFriction > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                ResultRow(stringResource(R.string.pile_neg_friction), "${"%.1f".format(res.negativeSkinFriction)} kN")
                            }
                        }
                    }
                }

                // ── Pile Cap Design Card ──
                item {
                    ResultCard(
                        title = stringResource(R.string.pile_cap_design_card),
                        icon = Icons.Default.Domain
                    ) {
                        ResultRow(stringResource(R.string.pile_cap_size), "${cap.capWidth.toInt()} × ${cap.capLength.toInt()} × ${cap.capThickness.toInt()} mm")
                        ResultRow(stringResource(R.string.fs_concrete), "${"%.3f".format(cap.concreteVolume)} m³")
                        ResultRow(stringResource(R.string.fs_steel), "${"%.1f".format(cap.steelWeight)} kg")
                        SteelBasisNote(PileSteelBasis.CAP_NOTE, R.string.pile_cap_steel_basis)

                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        AppText(stringResource(R.string.pile_shear_checks), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)

                        // PILE-C2 (pile-02 form): the app's own rule, with no ECP cite - at or below 3D
                        // spacing the cap is treated as a stocky element, the shear rows are left out and
                        // the plain strut-and-tie note shows in the warnings.
                        val capModelNA = group.spacing <= 3.0 * res.pileDiameterMm
                        if (!capModelNA) {
                            ShearCheckRow(
                                stringResource(R.string.pile_punching_shear),
                                cap.punchingShearStress, cap.punchingShearCapacity, "MPa",
                                cap.punchingShearOk
                            )
                            if (cap.pilePunchingCapacity > 0.0) {
                                ShearCheckRow(
                                    stringResource(R.string.pile_pile_punching_shear),
                                    cap.pilePunchingStress, cap.pilePunchingCapacity, "MPa",
                                    cap.pilePunchingOk
                                )
                            }
                            ShearCheckRow(
                                stringResource(R.string.pile_beam_shear),
                                cap.beamShearStress, cap.beamShearCapacity, "MPa",
                                cap.beamShearOk
                            )
                        }

                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        AppText(stringResource(R.string.pile_reinforcement), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (cap.flexureOverReinforced) {
                            ResultRow(stringResource(R.string.pile_flexural), stringResource(R.string.pile_cap_over_reinforced))
                        } else {
                            ResultRow(stringResource(R.string.pile_flexural), cap.flexuralReinforcement.barString)
                            cap.reinforcementAlongX?.let { ResultRow(stringResource(R.string.pile_flexural_x), it.barString) }
                            cap.reinforcementAlongY?.let { ResultRow(stringResource(R.string.pile_flexural_y), it.barString) }
                        }
                        if (cap.punchingReinforcement != null) {
                            ResultRow(stringResource(R.string.pile_punching_reinf), cap.punchingReinforcement!!.barString)
                        }
                        // The cap's own notes carry kinds too, written where the cap wrote them: the layout and the
                        // refusals print, the not-assessed lines print with them, and the method and assumption lines
                        // fold.
                        PileWarningLines(
                            building = cap.notes.filterIndexed { i, _ ->
                                cap.warningKinds.getOrNull(i).let { it != PileWarningKind.EXPLANATION && it != PileWarningKind.NOT_ASSESSED }
                            },
                            notAssessed = cap.notes.filterIndexed { i, _ ->
                                cap.warningKinds.getOrNull(i) == PileWarningKind.NOT_ASSESSED
                            },
                            explanation = cap.notes.filterIndexed { i, _ ->
                                cap.warningKinds.getOrNull(i) == PileWarningKind.EXPLANATION
                            },
                            accent = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = AppFontSize.Small
                        )
                    }
                }

                // The clauses and the lines behind the numbers. The cap card above carries the cap's own notes; this
                // carries the pile design's, which this page printed nowhere.
                if (res.codeNotes.isNotEmpty()) {
                    item { EngineNotesCard(res.codeNotes) }
                }

                // ── Pile Reinforcement Card ──
                item {
                    ResultCard(
                        title = stringResource(R.string.pile_struct_reinf_card),
                        icon = Icons.Default.BuildCircle
                    ) {
                        ResultRow(stringResource(R.string.pile_longitudinal), reinf.barString)
                        ResultRow(stringResource(R.string.pile_steel_ratio), "${"%.3f".format(reinf.ratio)} (${"%.2f".format(reinf.ratio * 100)}%)")
                        // One verdict on the page: a section that passes never shows green while the overall design check has failed.
                        val sectionOk = reinf.isSafe && res.isSafe
                        ResultRow("${stringResource(R.string.pile_reinforcement)}: ${stringResource(R.string.pile_status)}",
                            when {
                                !reinf.isSafe -> stringResource(R.string.pile_increase_bars)
                                !res.isSafe -> stringResource(R.string.pile_ratio_ok_overall_failed)
                                else -> stringResource(R.string.pile_adequate)
                            },
                            if (sectionOk) Color(0xFF2E7D32) else Color(0xFFC62828)
                        )
                    }
                }

                // ── Export Buttons ──
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pile_pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "pile_export_pdf",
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
                            enabled = !isExporting,
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )

                        // The save path this viewmodel already had and nothing on the page reached:
                        // saveDesign(projectId, name) at PileFoundationViewModel.kt:344. Same control, same dialog
                        // and the same disabled rule as the footing, beam and column pages, so one action has one
                        // look across the family rather than a fifth shape.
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

                // ─── DRAWING ────────────────────────────────────
                item {
                    val configuration = LocalConfiguration.current
                    // Sized to the sheet it shows, the way the column card is: the cap sheet is 5200 x 5200 mm on the
                    // fixture, and a fixed 480 dp fits that down until the plan reads as a grey rectangle.
                    val sheetForCard = remember(res) { viewModel.buildDxfDrawing() }
                    val drawingHeight = sheetForCard
                        ?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, screenWidthPx - 32f, 1000) }
                        ?: if (configuration.smallestScreenWidthDp >= 600) 580 else 480
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.pile_detail_drawing),
                        subtitle = stringResource(R.string.pile_drawing_sub),
                        drawingHeightDp = drawingHeight,
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.view_section), stringResource(R.string.view_elevation)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingContent = {
                            // The sheet first, the way the column card does it: DxfSheetView draws the same DXF the
                            // export writes, so what the reader sees is the deliverable, and it records every text box
                            // it places - which is what the overlap gate measures. This page composed only the Compose
                            // drawing, nothing on the device ever drew the sheet's text, and the boxes file beside
                            // 03-drawing.dxf carried a header and no boxes: the checker refused to measure it (exit 3,
                            // "not a verdict") and the page could not pass its own sheet condition. The Compose drawing
                            // stays as the fallback for a result whose sheet is null.
                            val sheet = sheetForCard
                            if (sheet != null) {
                                com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                            } else {
                                ProfessionalPileDrawing(
                                    pileDiameter = res.pileDiameterMm,
                                    pileLength = res.pileLengthM,
                                    numberOfPiles = res.numberOfPiles,
                                    pileSpacing = group.spacing,
                                    pattern = group.pattern,
                                    capWidth = cap.capWidth,
                                    capLength = cap.capLength,
                                    capThickness = cap.capThickness,
                                    columnWidth = res.columnWidth, // from input, use default
                                    columnLength = res.columnLength,
                                    longitBars = reinf.longitudinalBars,
                                    longitDia = reinf.longitudinalDiameter,
                                    tiesDia = reinf.tiesDiameter,
                                    tiesSpacing = reinf.tiesSpacing,
                                    capRebarDia = cap.flexuralReinforcement.diameter,
                                    capRebarCount = cap.flexuralReinforcement.bars,
                                    soilType = res.soilType,
                                    viewMode = selectedViewMode,
                                    designCode = calculatedCode,
                                    resultSummary = pileDrawingSummary(res),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }

        // Invisible duplicate of the on-screen drawing, rendered at the selected view mode, so
        // the exported PDF shows exactly what the user is looking at. The ViewModel still falls
        // back to PdfDrawingGenerator.generatePileDrawing when no capture is available.
        result?.let { res ->
            val cap = res.capResult
            val group = res.groupResult
            val reinf = res.pileReinforcement
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    run {
                        // The PDF embeds the same sheet the page now shows, and it is the sheet the export writes, so
                        // the capture and the file cannot disagree.
                        val sheet = remember(res) { viewModel.buildDxfDrawing() }
                        if (sheet != null) {
                            com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                        } else {
                            ProfessionalPileDrawing(
                                pileDiameter = res.pileDiameterMm,
                                pileLength = res.pileLengthM,
                                numberOfPiles = res.numberOfPiles,
                                pileSpacing = group.spacing,
                                pattern = group.pattern,
                                capWidth = cap.capWidth,
                                capLength = cap.capLength,
                                capThickness = cap.capThickness,
                                columnWidth = res.columnWidth,
                                columnLength = res.columnLength,
                                longitBars = reinf.longitudinalBars,
                                longitDia = reinf.longitudinalDiameter,
                                tiesDia = reinf.tiesDiameter,
                                tiesSpacing = reinf.tiesSpacing,
                                capRebarDia = cap.flexuralReinforcement.diameter,
                                capRebarCount = cap.flexuralReinforcement.bars,
                                soilType = res.soilType,
                                viewMode = selectedViewMode,
                                designCode = calculatedCode,
                                resultSummary = pileDrawingSummary(res),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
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
                        AppText(stringResource(R.string.pile_calculating), fontSize = 14.sp, color = Color.Gray)
                    }
                }
            }
        }

        // Save into a project. The dialog is FootingScreen's, line for line: a name, the project radios, and a Save
        // that is disabled until a project is selected - a design saved into no project is a row no list can show.
        if (showSaveDialog) {
            AlertDialog(
                onDismissRequest = { showSaveDialog = false },
                title = { AppText(stringResource(R.string.save_design_in_project)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = designName,
                            onValueChange = { designName = it },
                            label = { AppText(stringResource(R.string.footing_name_hint)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                        if (projects.isEmpty()) {
                            AppText(
                                stringResource(R.string.no_projects_available),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = AppFontSize.Small
                            )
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
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            viewModel.saveDesign(selectedProjectId, designName)
                            showSaveDialog = false
                        }
                    )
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
    }
}

// ══════════════════════════════════════════════════════════
// REUSABLE COMPOSABLE COMPONENTS
// ══════════════════════════════════════════════════════════

@Composable
private fun PileInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Decimal
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label, fontSize = 13.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        singleLine = true
    )
}

@Composable
private fun ResultRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AppText(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(value, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = valueColor)
    }
}
}

@Composable
private fun ShearCheckRow(
    name: String,
    applied: Double,
    capacity: Double,
    unit: String,
    isOk: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            if (isOk) "✓" else "✗",
            color = if (isOk) Color(0xFF2E7D32) else Color(0xFFC62828),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        Spacer(Modifier.width(8.dp))
        AppText(name, modifier = Modifier.weight(1f), fontSize = 13.sp)
        AppText(
            "${"%.2f".format(applied)} / ${"%.2f".format(capacity)} $unit",
            fontSize = 12.sp,
            color = if (isOk) Color(0xFF2E7D32) else Color(0xFFC62828)
        )
    }
}

@Composable
private fun ResultCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                AppText(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

/**
 * The one way this page prints a result's lines: what changes the design is printed, what a check did or did not
 * assess starts folded.
 *
 * A pile design raises both kinds by the dozen - the cap alone carries a dozen method and assumption lines - and
 * printed as one list the explanation lines bury the two or three that change what is built. The kinds come from the
 * engines ([com.civileg.app.domain.PileWarningKind]), so a line moves between the two lists when the engine says so,
 * not when someone re-reads its wording.
 */
@Composable
private fun PileWarningLines(
    building: List<String>,
    notAssessed: List<String>,
    explanation: List<String>,
    accent: Color,
    fontSize: TextUnit
) {
    if (building.isEmpty() && notAssessed.isEmpty() && explanation.isEmpty()) return
    var showExplanations by rememberSaveable { mutableStateOf(false) }
    Column {
        building.forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The mark takes the app's own small size: a font-size literal here is what the contrast check counts,
                // and one stray .sp on a new line turns a correct patch into a red pipeline.
                AppText("⚠", color = accent, fontSize = AppFontSize.Medium)
                Spacer(Modifier.width(4.dp))
                AppTextBlock(line, fontSize = fontSize, color = accent)
            }
            Spacer(Modifier.height(2.dp))
        }
        // The questions the page is asking, printed rather than folded. A "?" rather than the "⚠" above it: a missing
        // input is not a defect in what was built, it is the reason nothing was built, and the two read differently to
        // the engineer who has to answer one of them. This is also the half a page artifact can measure - a folded line
        // is never composed, so a required sentence behind the Notes button cannot pass any text condition.
        notAssessed.forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText("?", color = accent, fontSize = AppFontSize.Medium)
                Spacer(Modifier.width(4.dp))
                AppTextBlock(line, fontSize = fontSize, color = accent)
            }
            Spacer(Modifier.height(2.dp))
        }
        if (explanation.isNotEmpty()) {
            // No new string: "Notes" is the app's own word for the lines that say what a design did and did not
            // assess, and the count is the number behind the fold.
            AppButton(
                label = stringResource(R.string.notes) + " (${explanation.size})",
                onClick = { showExplanations = !showExplanations },
                style = AppButtonStyle.Text,
                fillMaxWidth = false
            )
            if (showExplanations) {
                explanation.forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText("ℹ", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppFontSize.Small)
                        Spacer(Modifier.width(4.dp))
                        AppTextBlock(line, fontSize = fontSize, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
