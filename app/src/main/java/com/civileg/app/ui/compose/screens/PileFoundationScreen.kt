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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.livedata.observeAsState
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.*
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
import com.civileg.app.utils.captureToAndroidBitmap
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.pile.PileField
import com.civileg.app.domain.calculations.pile.PileInputCheck
import com.civileg.app.viewmodel.PileFoundationViewModel
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
/** The view-mode index that shows the export sheet. It is the page's default, and the four card modes follow it. */
private const val PILE_SHEET_VIEW_MODE = 4

@Composable
fun PileFoundationScreen(
    viewModel: PileFoundationViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val error by viewModel.error.observeAsState()

    // The page opens on the sheet, because the sheet is what the export writes. A fifth tab he has to think to
    // tap would only make the fix possible; opening on it means the first drawing he sees is the one that leaves
    // the office, and the four interactive modes stay one tap away.
    var selectedViewMode by remember { mutableStateOf(PILE_SHEET_VIEW_MODE) }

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
                // Every field on the page is required and refused by name when it is not a number. The parse
                // defaults that used to stand behind these arguments - cu 50 kPa, phi 30, gamma 18, water table
                // 5 m, embedment 1.5 m, safety factor 3, cap cover 75 mm, column 400x400 - were reachable, because
                // the button only checked six fields: a cleared soil field designed on a number the app chose and
                // printed a sheet that looked computed. Now nothing is calculated unless every field the page shows
                // parses, and the message names the ones that did not.
                AppButton(
                    label = stringResource(R.string.pile_design_button),
                    onClick = {
                        val refused = mutableListOf<String>()
                        // The rules live in PileInputCheck, which is pure Kotlin and tested on the JVM: this page
                        // keeps the field order and the names, the check keeps what "valid" means.
                        fun req(labelRes: Int, raw: String, rule: PileField.Rule): Double? {
                            val v = PileInputCheck.valueOf(PileField(labelRes, raw, rule))
                            if (v == null) refused += context.getString(labelRes)
                            return v
                        }
                        val nDia = req(R.string.pile_diameter, pileDiameter, PileField.Rule.POSITIVE)
                        val nLen = req(R.string.pile_length, pileLength, PileField.Rule.POSITIVE)
                        val nPiles = req(R.string.pile_num_piles, numberOfPiles, PileField.Rule.WHOLE_AT_LEAST_ONE)
                        val nSpacing = req(R.string.pile_spacing_dia, spacing, PileField.Rule.POSITIVE)
                        val nAxial = req(R.string.pile_axial_load, axialLoad, PileField.Rule.NON_NEGATIVE)
                        val nLateral = req(R.string.pile_lateral_load, lateralLoad, PileField.Rule.NON_NEGATIVE)
                        val nMoment = req(R.string.pile_moment_load, momentLoad, PileField.Rule.NON_NEGATIVE)
                        val nFcu = req(if (selectedCode == DesignCode.ECP) R.string.pile_fcu else R.string.slab_fc_cylinder_label, fcu, PileField.Rule.POSITIVE)
                        val nFy = req(R.string.pile_fy_cap, fy, PileField.Rule.POSITIVE)
                        val nFyp = req(R.string.pile_fy_pile, fyp, PileField.Rule.POSITIVE)
                        val nGamma = req(R.string.pile_gamma, gammaSoil, PileField.Rule.POSITIVE)
                        val nWater = req(R.string.pile_water_table, waterTableDepth, PileField.Rule.NON_NEGATIVE)
                        val nEmbed = req(R.string.pile_embedment, embedmentDepth, PileField.Rule.NON_NEGATIVE)
                        val nFos = req(R.string.pile_fos, safetyFactor, PileField.Rule.POSITIVE)
                        val nEx = req(R.string.pile_ex, eccentricityX, PileField.Rule.ANY)
                        val nEy = req(R.string.pile_ey, eccentricityY, PileField.Rule.ANY)
                        val nScour = req(R.string.pile_scour, scourDepth, PileField.Rule.NON_NEGATIVE)
                        val nCapCover = req(R.string.pile_conc_cover, capCover, PileField.Rule.POSITIVE)
                        val nColW = req(R.string.pile_col_width, columnWidth, PileField.Rule.POSITIVE)
                        val nColL = req(R.string.pile_col_length, columnLength, PileField.Rule.POSITIVE)
                        val nExcav = req(R.string.boq_excavation_depth, excavationDepth, PileField.Rule.NON_NEGATIVE)
                        val nWork = req(R.string.boq_working_space, workingSpace, PileField.Rule.NON_NEGATIVE)
                        val nBlind = req(R.string.boq_blinding_thickness, blindingThickness, PileField.Rule.NON_NEGATIVE)
                        // cu is on the page for clay and rock only, phi for sand only. The field that is shown is
                        // required; the other is passed as absent, never as the text sitting in its box, because
                        // that text survives a soil switch and would otherwise reach a design it was not typed for.
                        val strength = PileInputCheck.strengthsFor(
                            soilType = selectedSoilType,
                            cuText = cu,
                            phiText = phi,
                            cuLabelRes = if (selectedSoilType == SoilType.ROCK) R.string.pile_qu_rock else R.string.pile_cu,
                            phiLabelRes = R.string.pile_phi
                        )
                        if (strength.refused.isNotEmpty()) refused += strength.refused.map { context.getString(it) }
                        val nCu = strength.cu
                        val nPhi = strength.phi
                        if (refused.isNotEmpty()) {
                            viewModel.reportInputError(context.getString(R.string.pile_input_refusal, refused.joinToString(", ")))
                            return@AppButton
                        }
                        viewModel.excavationDepthM = nExcav!!
                        viewModel.workingSpaceM = nWork!!
                        viewModel.blindingThicknessM = nBlind!!
                        calculatedCode = selectedCode
                        viewModel.designPileFoundation(
                            pileType = selectedPileType,
                            pileDiameter = nDia!!,
                            pileLength = nLen!!,
                            numberOfPiles = nPiles!!.toInt(),
                            spacing = nSpacing!!,
                            axialLoad = nAxial!!,
                            lateralLoad = nLateral!!,
                            momentLoad = nMoment!!,
                            fcu = nFcu!!,
                            fy = nFy!!,
                            fyp = nFyp!!,
                            soilType = selectedSoilType,
                            cu = nCu!!,
                            phi = nPhi!!,
                            gammaSoil = nGamma!!,
                            waterTableDepth = nWater!!,
                            embedmentDepth = nEmbed!!,
                            safetyFactor = nFos!!,
                            loadCase = selectedLoadCase,
                            pileGroupPattern = selectedPattern,
                            eccentricityX = nEx!!,
                            eccentricityY = nEy!!,
                            scourDepth = nScour!!,
                            capConcreteCover = nCapCover!!,
                            columnWidth = nColW!!,
                            columnLength = nColL!!,
                            code = selectedCode,
                            // The three settlement fields are the only optional ones on the page: blank means not
                            // entered, and the engine reports the settlement row as not assessed rather than
                            // inventing a modulus.
                            soilModulusEsMpa = soilModulusEs.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0,
                            allowableSettlementMm = allowableSettlement.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0,
                            settlingLayerDepth = settlingLayerDepth.toDoubleOrNull()?.takeIf { it > 0.0 }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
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

                    val bbsEntries = runCatching {
                        BbsGenerator.generatePileBbs("PG1", res)
                    }.getOrDefault(emptyList())
                    if (bbsEntries.isNotEmpty()) {
                        item { BbsTableCard(bbsEntries, title = stringResource(R.string.pile_bbs_title)) }
                    }

                    val boqRows = runCatching {
                        BoqEstimator.pileRows(
                            res, "PG1",
                            viewModel.excavationDepthM, viewModel.workingSpaceM, viewModel.blindingThicknessM
                        )
                    }.getOrDefault(emptyList())
                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.pile_boq_title)) }
                    }
                }
                item {
                    // PILE-02: one verdict, SAFE or NOT SAFE, from the engine's isSafe alone.
                    val statusColor = if (res.isSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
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
                                        Icon(
                                            if (res.isSafe) Icons.Default.Verified else Icons.Default.Warning,
                                            contentDescription = null, tint = statusColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            stringResource(if (res.isSafe) R.string.pile_safe else R.string.pile_status_failed),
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

                            // Warnings
                            if (res.warnings.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                HorizontalDivider()
                                Spacer(Modifier.height(8.dp))
                                res.warnings.forEach { w ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AppText("⚠", color = Color(0xFFFF9800), fontSize = 13.sp)
                                        Spacer(Modifier.width(4.dp))
                                        AppTextBlock(w, fontSize = 12.sp, color = Color(0xFFFF9800))
                                    }
                                    Spacer(Modifier.height(2.dp))
                                }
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
                        cap.notes.forEach { n ->
                            AppText(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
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
                            onClick = { viewModel.exportToPdf(context) { } },
                            modifier = Modifier.weight(1f),
                            enabled = !isExporting,
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )
                    }
                }

                // ─── DRAWING ────────────────────────────────────
                item {
                    val configuration = LocalConfiguration.current
                    val drawingHeight = if (configuration.smallestScreenWidthDp >= 600) 580 else 480
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.pile_detail_drawing),
                        subtitle = stringResource(R.string.pile_drawing_sub),
                        drawingHeightDp = drawingHeight,
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.view_section), stringResource(R.string.view_elevation), stringResource(R.string.drawing_view_sheet)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingContent = {
                            // The sheet view is the drawing the DXF and PDF exports write, drawn by the same vector
                            // code: what he sees here is what leaves the office. The other four modes are the
                            // interactive card, one tap away.
                            val sheet = remember(res) { viewModel.buildDxfDrawing() }
                            if (selectedViewMode == PILE_SHEET_VIEW_MODE && sheet != null) {
                                com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                            } else ProfessionalPileDrawing(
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
                                cover = res.coverMm,
                                // A missing sheet still has to draw something; the card's "all" view is the honest
                                // stand-in, and it is the card's numbers, not a second drawing of the sheet's.
                                viewMode = if (selectedViewMode == PILE_SHEET_VIEW_MODE) 0 else selectedViewMode,
                                designCode = calculatedCode,
                                resultSummary = pileDrawingSummary(res),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }

        // There is no invisible second drawing on this page any more. It existed so the PDF could be built from a
        // capture of the card, with a comment claiming the PDF then showed what the user was looking at - which was
        // never true, because the export renders the sheet first. The report now carries the sheet, and the sheet is
        // a view on this page, so the two cannot part company.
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
