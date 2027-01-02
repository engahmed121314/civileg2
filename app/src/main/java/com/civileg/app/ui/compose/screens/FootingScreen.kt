package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.fillMaxSize
import com.civileg.app.ui.compose.components.SafetyChecksCard
import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.ui.compose.components.cardRow
import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.ui.compose.components.EngineNotesCard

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.livedata.observeAsState
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.FootingRowNotes
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.viewmodel.FootingViewModel
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.FootingSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.drawings.footingDrawingSummary
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalFootingDrawing
import com.civileg.app.ui.compose.components.drawings.ProfessionalCombinedFootingDrawing
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FieldSpec
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.validation.FormErrorSummary
import com.civileg.app.ui.compose.validation.OptionalInputGroup
import com.civileg.app.ui.compose.validation.ValidatedNumberField
import com.civileg.app.ui.compose.validation.rememberFormValidationState
import com.civileg.app.ui.compose.validation.scrollItemToCenter
import androidx.compose.foundation.lazy.rememberLazyListState
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor


// The engine selects the bar diameter and the spacing from its own layout, and the result card prints them. The page
// takes neither as an input: a typed spacing it may override was a control that mostly did nothing (16 mm at 150 mm
// typed, 16 mm at 100 mm designed, nothing on the page saying why). These two only fill the engine's zero-return
// fallback, which its own selection never produces, and they are the engine's declared defaults.
// The bar diameter the cover table is read with, not a design value: the table needs a diameter to name a cover row,
// and the design picks its own bars. It never reaches a drawing. (The 150 mm spacing that stood beside it did, and is
// gone: it filled a mesh the design had not stated.)
private const val ENGINE_BAR_FALLBACK_DIAMETER = 16

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FootingScreen(
    viewModel: FootingViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {},
    onNavigateToStrap: () -> Unit = {},
    onNavigateToPile: () -> Unit = {},
    onNavigateToRaft: () -> Unit = {},
    onNavigateToStrip: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    val solvedInputs by viewModel.solvedInputs.observeAsState()
    // The dowel bond length is formed from this design's own fcu, fy and dowel diameter; null when the code has
    // no compression equation or no dowel was entered, and the dowel panel then says not computed.
    val dowelDev = solvedInputs?.let { si ->
        com.civileg.app.domain.calculations.base.FootingDowelDevelopment.forDowel(
            code = si.code,
            fcuMpa = si.fcu,
            fyMpa = si.fy,
            dowelDiaMm = si.column?.barDiaMm ?: 0.0
        )
    }
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val vmError by viewModel.error.observeAsState()

    // Show errors via Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(vmError) {
        vmError?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val footingDefaultName = stringResource(R.string.footing_default_name)
    var designName by remember { mutableStateOf(footingDefaultName) }

    var selectedType by remember { mutableStateOf(CalculatorEngine.FootingType.ISOLATED) }
    var expandedType by remember { mutableStateOf(false) }
    
    var axialLoad by remember { mutableStateOf("1200") }
    var axialServiceLoad by remember { mutableStateOf("") } // required project input, no assumed value
    var soilCapacity by remember { mutableStateOf("150") }
    var colLength by remember { mutableStateOf("600") }
    var colWidth by remember { mutableStateOf("300") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    // Cover the user wants, mm. Blank = the one per-code default (FootingCover), which is the app's cast-in-ground rule and not a
    // clause value: ECP gives no cover for a footing beyond Table 4-13 by exposure class, and it does not assign a footing a class.
    var coverMm by remember { mutableStateOf("") }
    // Exposure class for the Table 4-13 lookup, 1 to 3. Blank = the app's cast-in-ground default and no lookup. The code does not
    // assign a footing a class, so this is the user's judgment; the table value it produces is shown under the field.
    var exposureClass by remember { mutableStateOf("") }
    // The environment row of Tables 2-21 to 2-23, by enum name, whose cover is the clause 2-4-3-2-7 floor on an ECP
    // footing. Blank = not chosen, and an ECP footing then has no cover: the code prints no cast-against-ground cover,
    // so the page asks for the two inputs instead of designing on a constant.
    var durabilityRow by remember { mutableStateOf("") }
    
    // Combined Footing and Boundary Parameters
    var axialLoad2 by remember { mutableStateOf("1000") }
    // The service load under each column, as entered. Blank, because the page must be told it: recovering it from the
    // factored load means assuming the dead-to-live ratio, which is the defect these fields exist to remove.
    var serviceLoad1 by remember { mutableStateOf("") }
    var serviceLoad2 by remember { mutableStateOf("") }
    // Combined only. 600 mm is the depth the combined design has always used; it is now an input so a failing shear check can be answered by
    // thickening instead of by the app silently changing a dimension the engineer signs.
    var combinedThickness by remember { mutableStateOf("600") }
    var colDistance by remember { mutableStateOf("3.5") }
    // The second column's own size, mm. Blank on purpose: a combined footing whose second column is typed here is the
    // case the design could not express before (both columns were designed on the first one's dimensions), so the page
    // asks rather than copying the first column. Blank is a field error on Solve, never a silent copy.
    var col2Width by remember { mutableStateOf("") }
    var col2Depth by remember { mutableStateOf("") }
    var maxLeft by remember { mutableStateOf("") }
    var maxRight by remember { mutableStateOf("") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }

    // Site quantities (excavation / blinding)
    var excavationDepth by remember { mutableStateOf("1.5") }
    var workingSpace by remember { mutableStateOf("0.5") }
    var blindingThickness by remember { mutableStateOf("0.1") }

    // Optional column data for the footing drawing (dowels, ties, height). Blank = NOT DEFINED on the sheet; never assumed.
    var colBarDia by remember { mutableStateOf("") }
    var colBarCount by remember { mutableStateOf("") }
    var colTieDia by remember { mutableStateOf("") }
    var colTieSpacing by remember { mutableStateOf("") }
    var colHeight by remember { mutableStateOf("") }

    // Optional boundary limits: blank used to mean "no limit". Now an explicit checkbox decides.
    var limitLeftOn by remember { mutableStateOf(false) }
    var limitRightOn by remember { mutableStateOf(false) }

    // Shared field-anchored validation (ui/compose/validation). No silent defaults.
    val form = rememberFormValidationState()
    val listState = rememberLazyListState()
    // Any input change makes the shown result stale: drop it and that field's old error.
    fun touch(id: String) {
        form.clear(id)
        viewModel.clearResult()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_footing_title), fontWeight = FontWeight.Bold) },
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
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "footing_header") { SectionHeader(stringResource(R.string.footing_inputs), R.drawable.ic_footing) }

            item(key = "footing_type") {
                Column {
                    AppText(stringResource(R.string.footing_type_label), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                    ExposedDropdownMenuBox(
                        expanded = expandedType,
                        onExpandedChange = { expandedType = !expandedType }
                    ) {
                        OutlinedTextField(
                            value = selectedType.displayName,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedType) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = expandedType,
                            onDismissRequest = { expandedType = false }
                        ) {
                            // Only the types this page can design from its inputs (single or
                            // two columns). STRAP/STRIP/RAFT/PILE_CAP need inputs this page does
                            // not collect and have dedicated screens; the engine refuses them.
                            listOf(
                                CalculatorEngine.FootingType.ISOLATED,
                                CalculatorEngine.FootingType.COMBINED
                            ).forEach { type ->
                                DropdownMenuItem(
                                    text = { AppText(type.displayName) },
                                    onClick = {
                                        expandedType = false
                                        when (type) {
                                            CalculatorEngine.FootingType.STRAP -> onNavigateToStrap()
                                            CalculatorEngine.FootingType.PILE_CAP -> onNavigateToPile()
                                            CalculatorEngine.FootingType.RAFT -> onNavigateToRaft()
                                            CalculatorEngine.FootingType.STRIP -> onNavigateToStrip()
                                            else -> {
                                                if (selectedType != type) { form.clearAll(); viewModel.clearResult() }
                                                selectedType = type
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "footing_dimensions") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "colLength", colLength, stringResource(R.string.footing_column_length_mm), { colLength = it; touch("colLength") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "colWidth", colWidth, stringResource(R.string.footing_column_width_mm), { colWidth = it; touch("colWidth") }, Modifier.weight(1f))
                }
            }

            item(key = "footing_materials") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The label follows the selected code: the number typed is that code's own strength, and nothing converts it.
                    ValidatedNumberField(form, "fcu", fcu, stringResource(if (selectedCode == DesignCode.ECP) R.string.footing_fcu_label else R.string.footing_fc_label), { fcu = it; touch("fcu") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "fy", fy, stringResource(R.string.footing_fy_label), { fy = it; touch("fy") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "coverMm", coverMm, stringResource(R.string.footing_cover_label), { coverMm = it; touch("coverMm") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "exposureClass", exposureClass, stringResource(R.string.footing_exposure_label), { exposureClass = it; touch("exposureClass") }, Modifier.weight(1f))
                }
                Text(
                    stringResource(if (selectedCode == DesignCode.ECP) R.string.footing_strength_basis_ecp else R.string.footing_strength_basis_fc),
                    style = MaterialTheme.typography.labelSmall
                )
                // The other basis for the same concrete, from the engine's own 0.8 rather than a second conversion here.
                // The basis line above says which strength the field carries; this says what the same concrete is in
                // the other code's strength, which is the number the line leaves out.
                fcu.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { entered ->
                    Text(
                        if (selectedCode == DesignCode.ECP) {
                            stringResource(
                                R.string.footing_strength_conversion_cube,
                                com.civileg.app.domain.calculations.base.ConcreteStrength.cylinderFromCube(entered)
                            )
                        } else {
                            stringResource(
                                R.string.footing_strength_conversion_cylinder,
                                com.civileg.app.domain.calculations.base.ConcreteStrength.cubeFromCylinder(entered)
                            )
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                val cls = exposureClass.trim().toIntOrNull()
                if (cls != null && cls in 1..4) {
                    val tableMm = FootingCover.tableCoverMm(cls, fcu.toDoubleOrNull() ?: 0.0, ENGINE_BAR_FALLBACK_DIAMETER.toDouble())
                    Text(
                        stringResource(R.string.footing_cover_table_hint, tableMm.let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                // ECP: the environment row the cover's durability floor is read from. The chip carries the condition
                // and nothing else - not the table it comes from, not the cover it yields - because those are the app's
                // answers to give, and the answer below prints the number with the table and the row it was read from.
                // No row is preselected: a row nobody chose is a fabricated input, and on a cover it stays silent
                // because 35 mm looks plausible.
                if (selectedCode == DesignCode.ECP) {
                    val durabilityRows = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.footing_cover_row_label), style = MaterialTheme.typography.labelMedium)
                    // One list of conditions, not three lists headed by the code's own tables. The engineer picks the
                    // condition he recognises; the app resolves it to the table, the row and the cover, and the answer
                    // below prints all three. One flat list is safe on this enum only because the eleven condition
                    // phrases are distinct (CARBONATION_VERY_DRY through SEA_WATER_IMMERSED_CAST_IN_PLACE), so no two
                    // chips read the same - a row added with a phrase that repeats another's would need this revisited.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        durabilityRows.forEach { row ->
                            FilterChip(
                                selected = durabilityRow == row.name,
                                onClick = { durabilityRow = if (durabilityRow == row.name) "" else row.name },
                                label = { Text("${row.labelEn} / ${row.labelAr}", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    result?.let { r ->
                        val rowText = r.coverRow
                        if (rowText != null) {
                            Text(
                                stringResource(R.string.footing_cover_answer) + " " +
                                    "${r.coverMm.toInt()} mm - ${r.coverTable ?: ""}: $rowText",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item(key = "footing_loads") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "axialLoad", axialLoad, stringResource(R.string.footing_pu1_label), { axialLoad = it; touch("axialLoad") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "soilCapacity", soilCapacity, stringResource(R.string.footing_soil_label), { soilCapacity = it; touch("soilCapacity") }, Modifier.weight(1f))
                }
            }

            if (selectedType != CalculatorEngine.FootingType.COMBINED) {
                item(key = "footing_service_load") {
                    // Unfactored column load for plan size and bearing. Pu above is used for strength checks; neither is derived from the other.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("row_footing_service_load")) {
                        ValidatedNumberField(form, "axialServiceLoad", axialServiceLoad, stringResource(R.string.footing_ps_label), { axialServiceLoad = it; touch("axialServiceLoad") }, Modifier.weight(1f))
                    }
                }
            }

            if (selectedType == CalculatorEngine.FootingType.COMBINED) {
                item(key = "footing_combined") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "axialLoad2", axialLoad2, stringResource(R.string.footing_pu2_label), { axialLoad2 = it; touch("axialLoad2") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "colDistance", colDistance, stringResource(R.string.footing_distance_label), { colDistance = it; touch("colDistance") }, Modifier.weight(1f))
                    }
                    // The service load under each column, entered rather than recovered: Pu cannot be turned back into a
                    // service load without assuming the dead-to-live ratio, and the assumption comes out low on a
                    // dead-heavy footing. Blank on first render - the page must be told, not told by itself.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "serviceLoad1", serviceLoad1, stringResource(R.string.footing_ps1_label), { serviceLoad1 = it; touch("serviceLoad1") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "serviceLoad2", serviceLoad2, stringResource(R.string.footing_ps2_label), { serviceLoad2 = it; touch("serviceLoad2") }, Modifier.weight(1f))
                    }
                    // Requested depth. The engine may raise it to its code minimum (ECP 203-2025 6-7-1 item 5, printed) and says so in the report.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "combinedThickness", combinedThickness, stringResource(R.string.footing_thickness_label2), { combinedThickness = it; touch("combinedThickness") }, Modifier.weight(1f))
                    }
                    // The second column's own width and depth. The first column's two fields are above, and they are not
                    // repeated here: a combined footing is often a big column beside a small one, and designing both on
                    // the first one's dimensions is the defect these fields remove.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "col2Width", col2Width, stringResource(R.string.footing_col2_width_mm), { col2Width = it; touch("col2Width") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "col2Depth", col2Depth, stringResource(R.string.footing_col2_depth_mm), { col2Depth = it; touch("col2Depth") }, Modifier.weight(1f))
                    }
                }
            }

            item(key = "footing_boundary") {
                AppText(stringResource(R.string.footing_boundary_label), fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionalInputGroup(
                        label = stringResource(R.string.footing_max_left_label),
                        checked = limitLeftOn,
                        onCheckedChange = { limitLeftOn = it; touch("maxLeft") },
                        testTag = "optional_maxLeft"
                    ) {
                        ValidatedNumberField(form, "maxLeft", maxLeft, stringResource(R.string.footing_max_left_label), { maxLeft = it; touch("maxLeft") }, Modifier.fillMaxWidth())
                    }
                    OptionalInputGroup(
                        label = stringResource(R.string.footing_max_right_label),
                        checked = limitRightOn,
                        onCheckedChange = { limitRightOn = it; touch("maxRight") },
                        testTag = "optional_maxRight"
                    ) {
                        ValidatedNumberField(form, "maxRight", maxRight, stringResource(R.string.footing_max_right_label), { maxRight = it; touch("maxRight") }, Modifier.fillMaxWidth())
                    }
                }
            }

            item(key = "footing_code") {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { if (selectedCode != it) viewModel.clearResult(); selectedCode = it }
                )
            }

            item(key = "footing_site") {
                AppText(stringResource(R.string.boq_site_title), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "excavationDepth", excavationDepth, stringResource(R.string.boq_excavation_depth), { excavationDepth = it; touch("excavationDepth") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "workingSpace", workingSpace, stringResource(R.string.boq_working_space), { workingSpace = it; touch("workingSpace") }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "blindingThickness", blindingThickness, stringResource(R.string.boq_blinding_thickness), { blindingThickness = it; touch("blindingThickness") }, Modifier.weight(1f))
                }
            }

            if (selectedType == CalculatorEngine.FootingType.ISOLATED) {
                item(key = "footing_column_starter") {
                    AppText(stringResource(R.string.footing_col_starter_title), fontWeight = FontWeight.Bold)
                    AppText(
                        stringResource(R.string.footing_col_starter_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "colBarDia", colBarDia, stringResource(R.string.footing_col_bar_dia), { colBarDia = it; touch("colBarDia") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "colBarCount", colBarCount, stringResource(R.string.footing_col_bar_count), { colBarCount = it; touch("colBarCount") }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "colTieDia", colTieDia, stringResource(R.string.footing_col_tie_dia), { colTieDia = it; touch("colTieDia") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "colTieSpacing", colTieSpacing, stringResource(R.string.footing_col_tie_spacing), { colTieSpacing = it; touch("colTieSpacing") }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "colHeight", colHeight, stringResource(R.string.footing_col_height), { colHeight = it; touch("colHeight") }, Modifier.weight(1f))
                    }
                }
            }

            item {
                // The row that owns each field, by the row's own key. This was a map of item positions with a
                // hand-maintained `shift = 1` for the combined-only row, and the shift was correct only because the
                // service-load row and the combined row are mutually exclusive and equal in count: exactly one of them
                // exists whatever the foundation type, so every later index stayed put. That is a coincidence the page
                // had to keep, and nothing on the page checked it. A key names the row it means and cannot drift.
                val fieldRowKey = mapOf(
                    "colLength" to "footing_dimensions", "colWidth" to "footing_dimensions",
                    "fcu" to "footing_materials", "fy" to "footing_materials",
                    "coverMm" to "footing_materials", "exposureClass" to "footing_materials",
                    "axialLoad" to "footing_loads", "soilCapacity" to "footing_loads",
                    "axialServiceLoad" to "footing_service_load", "axialLoad2" to "footing_combined",
                    "colDistance" to "footing_combined", "col2Width" to "footing_combined",
                    "col2Depth" to "footing_combined", "serviceLoad1" to "footing_combined",
                    "serviceLoad2" to "footing_combined", "combinedThickness" to "footing_combined",
                    "maxLeft" to "footing_boundary", "maxRight" to "footing_boundary",
                    "excavationDepth" to "footing_site", "workingSpace" to "footing_site",
                    "blindingThickness" to "footing_site", "colBarDia" to "footing_column_starter",
                    "colBarCount" to "footing_column_starter", "colTieDia" to "footing_column_starter",
                    "colTieSpacing" to "footing_column_starter", "colHeight" to "footing_column_starter",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormErrorSummary(form)
                AppButton(
                    label = stringResource(R.string.footing_design_now),
                    onClick = {
                        viewModel.clearResult() // never leave a stale result on screen
                        val combined = selectedType == CalculatorEngine.FootingType.COMBINED
                        val groups = buildSet {
                            if (combined) add("combined") else add("single")
                            if (limitLeftOn) add("left")
                            if (limitRightOn) add("right")
                            // Cover is optional: blank means the per-code default, so only a typed value is validated.
                            if (coverMm.isNotBlank()) add("cover")
                            if (exposureClass.isNotBlank()) add("exp")
                            // Optional column fields are validated only when something is typed in them (isolated footing only).
                            if (selectedType == CalculatorEngine.FootingType.ISOLATED) {
                                if (colBarDia.isNotBlank()) add("colBarDia")
                                if (colBarCount.isNotBlank()) add("colBarCount")
                                if (colTieDia.isNotBlank()) add("colTieDia")
                                if (colTieSpacing.isNotBlank()) add("colTieSpacing")
                                if (colHeight.isNotBlank()) add("colHeight")
                            }
                        }
                        // Order = on-screen order. Only physical rules (positive / non-negative / whole);
                        // no code limits are invented here.
                        val checked = FormValidator.validate(
                            listOf(
                                FieldSpec("colLength", colLength, FieldKind.POSITIVE),
                                FieldSpec("colWidth", colWidth, FieldKind.POSITIVE),
                                FieldSpec("fcu", fcu, FieldKind.POSITIVE),
                                FieldSpec("fy", fy, FieldKind.POSITIVE),
                                FieldSpec("coverMm", coverMm, FieldKind.POSITIVE, group = "cover"),
                                // Table 4-13 carries four classes of the tension surface, so a class outside 1 to 4 is a field
                                // error here rather than an exception inside the click handler.
                                FieldSpec("exposureClass", exposureClass, FieldKind.POSITIVE_INT, group = "exp", min = 1.0, max = 4.0),
                                FieldSpec("axialLoad", axialLoad, FieldKind.POSITIVE),
                                FieldSpec("soilCapacity", soilCapacity, FieldKind.POSITIVE),
                                FieldSpec("axialServiceLoad", axialServiceLoad, FieldKind.POSITIVE, group = "single"),
                                // Engine runs the combined design only when p2 > 0 and distance > 0.
                                FieldSpec("axialLoad2", axialLoad2, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("serviceLoad1", serviceLoad1, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("serviceLoad2", serviceLoad2, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("colDistance", colDistance, FieldKind.POSITIVE, group = "combined"),
                                // The second column's size is required for a combined design: the engine refuses without
                                // it, and the refusal names this field.
                                FieldSpec("col2Width", col2Width, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("col2Depth", col2Depth, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("combinedThickness", combinedThickness, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("maxLeft", maxLeft, FieldKind.POSITIVE, group = "left"),
                                FieldSpec("maxRight", maxRight, FieldKind.POSITIVE, group = "right"),
                                FieldSpec("excavationDepth", excavationDepth, FieldKind.NON_NEGATIVE),
                                FieldSpec("workingSpace", workingSpace, FieldKind.NON_NEGATIVE),
                                FieldSpec("blindingThickness", blindingThickness, FieldKind.NON_NEGATIVE),
                                FieldSpec("colBarDia", colBarDia, FieldKind.POSITIVE, group = "colBarDia"),
                                FieldSpec("colBarCount", colBarCount, FieldKind.POSITIVE_INT, group = "colBarCount", min = 4.0),
                                FieldSpec("colTieDia", colTieDia, FieldKind.POSITIVE, group = "colTieDia"),
                                FieldSpec("colTieSpacing", colTieSpacing, FieldKind.POSITIVE, group = "colTieSpacing"),
                                FieldSpec("colHeight", colHeight, FieldKind.POSITIVE, group = "colHeight")
                            ),
                            activeGroups = groups
                        )
                        form.apply(checked)
                        if (!checked.isValid) {
                            scope.launch {
                                form.focusFirstInvalid(checked) { id ->
                                    fieldRowKey[id]?.let { listState.scrollItemToCenter(it) }
                                }
                            }
                            return@AppButton
                        }
                        viewModel.calculateFooting(
                            type = selectedType,
                            // A typed cover is the user's own input and wins. Otherwise an ECP footing's cover is read from
                            // Table 4-13 by the exposure class and fcu, and from the clause 2-4-3-2-7 floor of the environment
                            // row in Tables 2-21 to 2-23: the larger governs, and the result names the table and the row.
                            coverMm = checked.valueOrNull("coverMm"),
                            ecpCover = if (selectedCode == DesignCode.ECP && checked.valueOrNull("coverMm") == null) {
                                val ecpClass = checked.valueOrNull("exposureClass")?.toInt()?.let { n ->
                                    runCatching {
                                        com.civileg.app.domain.calculations.exposure.EcpExposureClass.of(n)
                                    }.getOrNull()
                                }
                                val ecpRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries
                                    .firstOrNull { it.name == durabilityRow }
                                if (ecpClass != null && ecpRow != null) {
                                    com.civileg.app.domain.calculations.exposure.EcpColumnInputs(
                                        ecpClass, checked.value("fcu"), ecpRow
                                    )
                                } else null
                            } else null,
                            p = checked.value("axialLoad"),
                            ps = if (combined) null else checked.value("axialServiceLoad"),
                            fcu = checked.value("fcu"),
                            fy = checked.value("fy"),
                            soil = checked.value("soilCapacity"),
                            colB = checked.value("colWidth"),
                            colT = checked.value("colLength"),
                            // The second column as entered. Null for a single footing, where there is no second column.
                            col2B = if (combined) checked.valueOrNull("col2Width") else null,
                            col2T = if (combined) checked.valueOrNull("col2Depth") else null,
                            code = selectedCode,
                            // Not applicable (type != COMBINED): engine ignores them; 0.0 = "not used".
                            p2 = checked.valueOrNull("axialLoad2") ?: 0.0,
                            serviceLoad1Kn = checked.valueOrNull("serviceLoad1"),
                            serviceLoad2Kn = checked.valueOrNull("serviceLoad2"),
                            distance = (checked.valueOrNull("colDistance") ?: 0.0) * 1000.0,
                            maxLeft = checked.valueOrNull("maxLeft")?.let { it * 1000.0 },
                            maxRight = checked.valueOrNull("maxRight")?.let { it * 1000.0 },
                            excavationDepthM = checked.value("excavationDepth"),
                            workingSpaceM = checked.value("workingSpace"),
                            blindingThicknessM = checked.value("blindingThickness"),
                            // Only what was typed; a blank field stays 0 = NOT DEFINED on the drawing.
                            // Absent for the single footing (the field is combined-only), where 600.0 is what the engine already used.
                            combinedThickness = checked.valueOrNull("combinedThickness") ?: 600.0,
                            column = if (selectedType == CalculatorEngine.FootingType.ISOLATED &&
                                listOf("colBarDia", "colBarCount", "colTieDia", "colTieSpacing", "colHeight").any { checked.valueOrNull(it) != null }
                            ) com.civileg.app.utils.ColumnStarterData(
                                barDiaMm = checked.valueOrNull("colBarDia") ?: 0.0,
                                barCount = checked.valueOrNull("colBarCount")?.toInt() ?: 0,
                                tieDiaMm = checked.valueOrNull("colTieDia") ?: 0.0,
                                tieSpacingMm = checked.valueOrNull("colTieSpacing") ?: 0.0,
                                columnHeightMm = checked.valueOrNull("colHeight") ?: 0.0
                            ) else null
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
                }
            }

            result?.let { res ->
                // A refusal is the whole card: the engine's own sentence as a node, and nothing composed behind it.
                // A refusal returned cleanly and still drawn would be worse than the throw it replaced.
                if (res.refusalEn != null) {
                    item { SectionHeader(stringResource(R.string.slab_results), R.drawable.ic_calculator) }
                    item { FootingRefusalCard(res) }
                } else {
                item { SectionHeader(stringResource(R.string.slab_results), R.drawable.ic_calculator) }
                item {
                    val footingNotes = ValidationNotes.of(validationReport)
                    if (!footingNotes.isEmpty) ValidationWarningsCard(footingNotes)
                }
                item {
                    // The clauses and figures the engine wrote for this design, in its own words. The card above is the
                    // validator's - it says what the validator found about the result; this one says what the design was
                    // checked against, which is what a reader needs in order to trust the numbers. Empty when the engine
                    // wrote none, and never a card with nothing in it.
                    if (res.codeNotes.isNotEmpty()) EngineNotesCard(res.codeNotes)
                }
                
                item {
                    // isOptimal is an unassessed default, never a verdict; the header follows the real safety checks only.
                    // same rule as the drawing status box: a failing listed check outranks the engine's overall flag, and a check that
                    // was not performed is its own state - it is neither "passed" nor "unsafe", so the header says the assessment is incomplete.
                    val footingFailed = com.civileg.app.domain.calculations.base.footingListedChecksFailed(res)
                    val footingIncomplete = !footingFailed &&
                        com.civileg.app.domain.calculations.base.footingAssessmentIncomplete(res)
                    val ecoColor = when {
                        footingFailed -> Color(0xFFC62828)
                        footingIncomplete -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color(0xFF2E7D32)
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
                                        Icon(Icons.Default.Info, 
                                            contentDescription = null, tint = ecoColor)
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            if (footingFailed) stringResource(R.string.footing_unsafe_review)
                                            else if (footingIncomplete) stringResource(R.string.footing_incomplete_review)
                                            else stringResource(R.string.footing_safe_review),
                                            fontWeight = FontWeight.Bold,
                                            color = ecoColor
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
                                        progress = { animatedRatio },
                                        modifier = Modifier.size(60.dp),
                                        strokeWidth = 6.dp,
                                        color = if (footingFailed) Color.Red else Color(0xFF757575),
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        "${(res.utilizationRatio * 100).toInt()}%",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(12.dp))

                            ResultRow(stringResource(R.string.footing_dims), "${res.width.toInt()} x ${res.length.toInt()} mm")
                            ResultRow(stringResource(R.string.footing_thickness_label2), "${res.thickness.toInt()} mm")
                            // The engine's own selection. A record with no spacing recorded prints the diameter alone: a
                            // zero here would read as a 0 mm spacing rather than as a value nobody recorded.
                            ResultRow(
                                stringResource(R.string.footing_rebar_selected),
                                "${res.reinforcementBottom.diameter} mm" +
                                    (if (res.reinforcementBottom.spacing > 0.0) " @ ${res.reinforcementBottom.spacing.toInt()} mm" else "")
                            )
                            ResultRow(stringResource(R.string.column_concrete_vol), "${"%.2f".format(res.concreteVolume)} m³")
                            ResultRow(stringResource(R.string.column_steel_weight), "${"%.2f".format(res.steelWeight)} kg")
                            SteelBasisNote(FootingSteelBasis.NOTE, R.string.footing_steel_basis)
                            ResultRow(stringResource(R.string.footing_allowable_pressure), "${"%.1f".format(res.allowablePressure)} kN/m²")
                            ResultRow(stringResource(R.string.column_estimated_cost), "Unavailable (no price basis)")
                            if (selectedType == CalculatorEngine.FootingType.COMBINED) {
                                Spacer(Modifier.height(8.dp))
                                AppText(
                                    "Method: unified combined-footing design — centroid-balanced soil pressure, " +
                                        "longitudinal and transverse bending, one-way and punching shear. " +
                                        "ECP 203 uses the dedicated combined-footing engine; " +
                                        "ACI 318 / SBC 304 route through the shared footing design interface.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                // A bar row the design does not hold is stated here, in the page's own language. The drawing
                                // and the exported sheet print the same sentence (FootingRowNotes), so the page, the screen
                                // drawing and the sheet cannot say different things about the same row - and a row that
                                // simply disappears from the table stops reading as an omission.
                                FootingRowNotes.missing(res).forEach { row ->
                                    Spacer(Modifier.height(6.dp))
                                    AppText(
                                        stringResource(
                                            when (row) {
                                                FootingRowNotes.Row.LONGITUDINAL_TOP -> R.string.footing_row_note_top
                                                FootingRowNotes.Row.TRANSVERSE_BOTTOM -> R.string.footing_row_note_transverse
                                            }
                                        ),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (!res.isCombined && res.serviceLoadKn == null) {
                    item {
                        AppText(
                            "Service-load basis unknown: this result has no entered service load Ps (saved before that input existed). Bearing and plan size are not redesigned. Enter Ps and calculate again.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.footing_calc_steps)) }
                }

                // BBS/BOQ are heavy pure functions: remember them so recomposition
                // (typing, scrolling, snackbars) does not regenerate the tables.
                item {
                    // Bar bending schedule PRELIMINARY: cut lengths per SBC 304 tables on the drawing.
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AppText(
                            if (res.isCombined)
                                "Bar bending schedule: PRELIMINARY. Bottom bars run the footing length and width less cover at both ends; top bars run the same length plus one 90 degree hook with a 12 phi tail (" +
                                    (if (selectedCode == DesignCode.ECP) "bend per ECP 203 Table 4-7; " else "bend source: -; ") +
                                    "the 12 phi tail is this app's detailing convention, not a clause). No bend arc, no lap, no cut-off. Not for fabrication."
                            else
                                "Bar bending schedule: PRELIMINARY. " + com.civileg.app.domain.calculations.detailing.HookGeometry.LEG_NOTE + ". " +
                                    (if (selectedCode == DesignCode.SBC) "Lap lengths are the SBC 304-CR tables." else "Lap source: -.") + " Not for fabrication.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.error
                        )
                        AppText(
                            BbsGenerator.footingNetLengthNote(res),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item {
                    val solvedIn = solvedInputs
                    val boqRows = remember(res, solvedIn) {
                        if (solvedIn == null) emptyList() else runCatching {
                            BoqEstimator.footingRows(
                                res, "F1",
                                solvedIn.excavationDepthM, solvedIn.workingSpaceM, solvedIn.blindingThicknessM
                            )
                        }.getOrDefault(emptyList())
                    }
                    if (boqRows.isNotEmpty()) {
                        BoqTableCard(boqRows, title = stringResource(R.string.footing_boq_title))
                    }
                }

                if (res.safetyChecks.isNotEmpty()) {
                    item {
                        SafetyChecksCard(
                            title = stringResource(R.string.safety_checks),
                            // Every check the engine produced, in its order. A check that did not run keeps its row and states
                            // its reason; the filter that dropped those rows made the page read as if everything had been checked.
                            rows = res.safetyChecks.map { check ->
                                val row = check.cardRow()
                                // The ceiling row says what capped the spacing and where that number is written, the
                                // same sentence the report prints, so the page never shows a capped spacing without
                                // naming the clause that capped it.
                                if (check.name == FootingBarSpacingCeiling.ROW_NAME)
                                    row.copy(basis = FootingBarSpacingCeiling.basisText(res.code, res.thickness))
                                else row
                            },
                            // The combined footing repeats each column's punching reason in assessmentIncomplete with a "Column 1:"
                            // tag. That reason is already on the Punching Shear row, so the tagged copy is not printed twice; a
                            // result-level reason no check carries (the ECP rigid-footing condition, 6-7-3-2) stays.
                            notes = res.assessmentIncomplete.orEmpty()
                                .filterNot { note ->
                                    val body = note.substringAfter(": ", note)
                                    res.safetyChecks.any { it.notAssessed && body == it.reason.orEmpty() && body.isNotBlank() }
                                }
                                // The engine states a note in English because the report it also feeds is English. The
                                // page is not English: a note this page knows is printed in the page's own language, and
                                // a note it does not know is printed as the engine wrote it rather than dropped.
                                .map { note ->
                                    if (note == ECPFooting.PUNCHING_INTERIOR_ONLY)
                                        stringResource(R.string.footing_punching_interior_only)
                                    else note
                                }
                        )
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { file -> }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isExporting,
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf,
                            // The handle goes through AppButton's own parameter, which puts the tag on the Button: a tag
                            // on the modifier lands on the BoxWithConstraints around it, and a case that matched that
                            // node would find the control and still be unable to press it.
                            testTag = "footing_pdf_report"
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
                    val configuration = LocalConfiguration.current
                    val screenW = configuration.screenWidthDp.dp
                    // Responsive height: scale proportionally to screen width
                    val wRatio = screenW.value / 360f  // baseline 360dp
                    val drawingHeight = when (selectedViewMode) {
                        1 -> (350 * wRatio).toInt().coerceIn(250, 450)
                        2 -> (320 * wRatio).toInt().coerceIn(220, 420)
                        3 -> (280 * wRatio).toInt().coerceIn(200, 380)
                        else -> (700 * wRatio).toInt().coerceIn(500, 900)
                    }
                    // Map footing type to English name expected by the drawing
                    val footingTypeEnglish = footingDrawingTypeName(res.type)
                    // For combined footings, compute column positions relative to footing left edge
                    val (col1XPos, col2XPos) = if (res.type == CalculatorEngine.FootingType.COMBINED) {
                        combinedColumnPositions(
                            columnWidthMm = res.column1Size.first,
                            distanceM = res.distanceBetweenColumns / 1000.0
                        )
                    } else {
                        Pair(0.0, 0.0)
                    }
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.footing_drawing_title),
                        subtitle = stringResource(R.string.footing_reinforcement_detail),
                        drawingHeightDp = drawingHeight,
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.view_section), stringResource(R.string.view_reinforcement)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingContent = {
                            if (res.type == CalculatorEngine.FootingType.COMBINED) {
                                ProfessionalCombinedFootingDrawing(
                                    footingLength = res.length.toDouble(),
                                    footingWidth = res.width.toDouble(),
                                    footingThickness = res.thickness.toDouble(),
                                    col1X = col1XPos,
                                    col1Width = res.column1Size.first,
                                    col1Depth = res.column1Size.second,
                                    col2X = col2XPos,
                                    // The second column's own size from the result. 0 = the record states none, and the
                                    // drawing prints COLUMN 2 NOT RECORDED instead of drawing column 1 twice.
                                    col2Width = res.column2Size?.first ?: 0.0,
                                    col2Depth = res.column2Size?.second ?: 0.0,
                                    longBottomDia = res.barDiameter.toDouble(),
                                    longBottomCount = res.barsX,
                                    longTopDia = res.topRowStated?.diameter?.toDouble() ?: 0.0,
                                    longTopCount = res.topRowStated?.numBars ?: 0,
                                    // The row the design states, or none: the old line drew a transverse mesh at the
                                    // main diameter whenever the result carried no transverse row of its own.
                                    // The row the design states, through the same accessor the schedule reads.
                                    transBottomDia = res.transverseRowStated?.diameter?.toDouble() ?: 0.0,
                                    transBottomCount = res.transverseRowStated?.numBars ?: 0,
                                    // A row the design does not hold is not drawn, and is stated under the table instead.
                                    refusalNotes = FootingRowNotes.forResult(res),
                                    cover = res.coverMm,
                                    soilPressureMax = res.soilPressure,
                                    soilPressureMin = res.soilPressure,
                                    viewMode = selectedViewMode,
                                    resultSummary = footingDrawingSummary(res),
                                    designCode = selectedCode,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                run {
                val solved = solvedInputs
                val sheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing() }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else if (solved == null) AppText(
                    stringResource(R.string.footing_drawing_needs_solved_inputs),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
                else ProfessionalFootingDrawing(
                                    designCode = solved.code,
                                    footingType = footingTypeEnglish,
                                    footingLengthX = res.length.toDouble(),
                                    footingLengthY = res.width.toDouble(),
                                    footingThickness = res.thickness.toDouble(),
                                    columnWidth = res.column1Size.first,
                                    columnDepth = res.column1Size.second,
                                    rebarXDia = res.barDiameter.toDouble(),
                                    rebarXCount = res.barsX,
                                    // Mark 2 is the transverse direction's own row, the one the design states for it.
                                    // It used to be the main row repeated, so the screen drew one mesh where the design
                                    // had two.
                                    rebarYDia = (res.transverseBottom?.diameter ?: res.barDiameter).toDouble(),
                                    rebarYCount = res.transverseBottom?.numBars ?: res.barsY,
                                    cover = res.coverMm,
                                    rebarXSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                                    rebarYSpacingMm = res.transverseBottom?.spacing ?: res.reinforcementBottom.spacing,
                                    col1X = col1XPos,
                                    col2X = col2XPos,
                                    soilPressureMax = res.soilPressure,
                                    soilPressureMin = res.soilPressure,
                                    column = solvedInputs?.column,
                                    fyMpa = solvedInputs?.fy ?: 0.0,
                                    excavationDepthM = solvedInputs?.excavationDepthM ?: 0.0,
                                    workingSpaceM = solvedInputs?.workingSpaceM ?: 0.0,
                                    blindingThicknessM = solvedInputs?.blindingThicknessM ?: 0.0,
                                    dowelLengthMm = dowelDev?.lengthMm,
                                    dowelClause = dowelDev?.clause,
                                    viewMode = selectedViewMode,
                                    resultSummary = footingDrawingSummary(res),
                                    modifier = Modifier.fillMaxWidth()
                                )
            }
                            }
                        }
                    )
                }
                }
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        result?.let { res ->
            // A refused design has no sheet: the capture area draws nothing for it.
            if (res.refusalEn == null) {
            val footingTypeEnglish = footingDrawingTypeName(res.type)
            val (col1XPos, col2XPos) = if (res.type == CalculatorEngine.FootingType.COMBINED) {
                combinedColumnPositions(
                    columnWidthMm = res.column1Size.first,
                    distanceM = res.distanceBetweenColumns / 1000.0
                )
            } else {
                Pair(0.0, 0.0)
            }
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    if (res.type == CalculatorEngine.FootingType.COMBINED) {
                        ProfessionalCombinedFootingDrawing(
                            footingLength = res.length.toDouble(),
                            footingWidth = res.width.toDouble(),
                            footingThickness = res.thickness.toDouble(),
                            col1X = col1XPos,
                            col1Width = res.column1Size.first,
                            col1Depth = res.column1Size.second,
                            col2X = col2XPos,
                            // Same rule as the on-screen call: the result's own second column, never column 1 again.
                            col2Width = res.column2Size?.first ?: 0.0,
                            col2Depth = res.column2Size?.second ?: 0.0,
                            longBottomDia = res.barDiameter.toDouble(),
                            longBottomCount = res.barsX,
                            longTopDia = res.topRowStated?.diameter?.toDouble() ?: 0.0,
                            longTopCount = res.topRowStated?.numBars ?: 0,
                            // The row the design states, through the same accessor the schedule reads.
                            transBottomDia = res.transverseRowStated?.diameter?.toDouble() ?: 0.0,
                            transBottomCount = res.transverseRowStated?.numBars ?: 0,
                            refusalNotes = FootingRowNotes.forResult(res),
                            cover = res.coverMm,
                            soilPressureMax = res.soilPressure,
                            soilPressureMin = res.soilPressure,
                            viewMode = 0,
                            resultSummary = footingDrawingSummary(res),
                            designCode = selectedCode,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        run {
                val solved = solvedInputs
                val sheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing() }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else if (solved != null) ProfessionalFootingDrawing(
                            designCode = solved.code,
                            footingType = footingTypeEnglish,
                            footingLengthX = res.length.toDouble(),
                            footingLengthY = res.width.toDouble(),
                            footingThickness = res.thickness.toDouble(),
                            columnWidth = res.column1Size.first,
                            columnDepth = res.column1Size.second,
                            rebarXDia = res.barDiameter.toDouble(),
                            rebarXCount = res.barsX,
                            // Mark 2 is the transverse direction's own row (see the other call site).
                            rebarYDia = (res.transverseBottom?.diameter ?: res.barDiameter).toDouble(),
                            rebarYCount = res.transverseBottom?.numBars ?: res.barsY,
                            cover = res.coverMm,
                            rebarXSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                            rebarYSpacingMm = res.transverseBottom?.spacing ?: res.reinforcementBottom.spacing,
                            col1X = col1XPos,
                            col2X = col2XPos,
                            soilPressureMax = res.soilPressure,
                            soilPressureMin = res.soilPressure,
                            column = solvedInputs?.column,
                            fyMpa = solvedInputs?.fy ?: 0.0,
                            excavationDepthM = solvedInputs?.excavationDepthM ?: 0.0,
                            workingSpaceM = solvedInputs?.workingSpaceM ?: 0.0,
                            blindingThicknessM = solvedInputs?.blindingThicknessM ?: 0.0,
                            dowelLengthMm = dowelDev?.lengthMm,
                            dowelClause = dowelDev?.clause,
                            viewMode = 0,
                            resultSummary = footingDrawingSummary(res),
                            modifier = Modifier.fillMaxWidth()
                        )
            }
                    }
                }
            }
        }
        // Loading overlay (single instance — the duplicate below was removed)
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier.padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 4.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        AppText(stringResource(R.string.loading), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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
                        label = { AppText(stringResource(R.string.footing_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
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
                    // The only way to keep the saved footing and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second footing is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            result?.let { viewModel.saveFootingAsNew(selectedProjectId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            result?.let { viewModel.saveFooting(selectedProjectId, designName, it) }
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
private fun SectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(id = iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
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

/**
 * Footing type name understood by [ProfessionalFootingDrawing].
 *
 * The drawing now implements every footing type, so each [CalculatorEngine.FootingType]
 * maps to its own plan; this used to send STRAP/STRIP/PILE_CAP to the "Isolated"
 * drawing, which produced wrong plans and reinforcement labels on screen and in PDF.
 *
 * `internal` so the regression test can assert one-to-one mapping.
 */
internal fun footingDrawingTypeName(type: CalculatorEngine.FootingType): String = when (type) {
    CalculatorEngine.FootingType.ISOLATED -> "Isolated"
    CalculatorEngine.FootingType.COMBINED -> "Combined"
    CalculatorEngine.FootingType.STRAP -> "Strap"
    CalculatorEngine.FootingType.RAFT -> "Raft"
    CalculatorEngine.FootingType.STRIP -> "Strip"
    CalculatorEngine.FootingType.PILE_CAP -> "Pile Cap"
}

/**
 * Column centres (mm, measured from the footing left edge) used by the combined
 * footing drawing: boundary column at the edge, second column one [distanceM] away.
 */
internal fun combinedColumnPositions(
    columnWidthMm: Double,
    distanceM: Double
): Pair<Double, Double> {
    val firstColCenter = columnWidthMm / 2.0 + 50.0
    return Pair(firstColCenter, firstColCenter + distanceM * 1000.0)
}




/**
 * A refused design, as one node.
 *
 * The sentence is the engine's own, printed rather than shown in a snackbar: a snackbar is gone before a reader or a
 * harness looks, and it is not part of the page a user keeps. Nothing else is composed beside it, because a refusal is
 * not a design with a warning on it - no checks, no drawing, no schedule, no save.
 */
@Composable
private fun FootingRefusalCard(res: CalculatorEngine.FootingResult) {
    val text = if (LocaleHelper.isArabic()) res.refusalAr ?: res.refusalEn else res.refusalEn
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = text.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}
