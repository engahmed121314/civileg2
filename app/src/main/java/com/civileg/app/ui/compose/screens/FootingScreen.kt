package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.fillMaxSize
import com.civileg.app.ui.compose.components.localizedCheckName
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
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.plan2d.FootingInputsFill
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.viewmodel.FootingViewModel
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.drawings.footingDrawingSummary
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalFootingDrawing
import com.civileg.app.ui.compose.components.drawings.ProfessionalCombinedFootingDrawing
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.viewmodel.CombinedFootingViewModel
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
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

/**
 * The banner a page carries when it was opened on a saved design: the design's name, its date, and a line that
 * says a change starts a new calculation rather than altering this one.
 *
 * The numbers under it are the design's own stored result. Nothing on the page is recomputed when it opens.
 */
@Composable
private fun SavedDesignBanner(label: com.civileg.app.domain.plan2d.StoredDesignLabel) {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(label.savedAtMillis))
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                com.civileg.app.domain.calculations.fsT("تصميم محفوظ", "SAVED DESIGN"),
                style = MaterialTheme.typography.labelLarge
            )
            Text(label.name, style = MaterialTheme.typography.titleMedium)
            Text(date, style = MaterialTheme.typography.bodySmall)
            Text(
                com.civileg.app.domain.calculations.fsT(
                    "الحفظ من هنا يضيف تصميمًا جديدًا ولا يغيّر هذا التصميم",
                    "Saving from here adds a new design; this saved design is not altered"
                ),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** What the page says after a save that moved the plan element it was opened for. */
@Composable
private fun ElementSaveNote(message: String) {
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Check, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(message, style = MaterialTheme.typography.bodySmall)
                Text(
                    com.civileg.app.domain.calculations.fsT(
                        "حفظ آخر ينقل العنصر إلى التصميم الأحدث",
                        "Saving again moves the element to the newest design"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

/** The page's own banner for a saved design whose inputs could not be filled, naming what is missing. */
@Composable
private fun FillRefusalCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text(text = message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FootingScreen(
    viewModel: FootingViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    /** When set, the page opens on that saved design instead of starting a fresh calculation. */
    designId: Long? = null,
    /**
     * When set, the page was opened from that plan element: it shows the element's design, and a save here
     * points the element at the design it writes.
     */
    elementId: Int? = null,
    onNavigateBack: () -> Unit = {},
    onNavigateToStrap: () -> Unit = {},
    onNavigateToPile: () -> Unit = {},
    onNavigateToRaft: () -> Unit = {},
    onNavigateToStrip: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val storedLabel by viewModel.storedLabel.observeAsState()
    LaunchedEffect(designId, elementId) {
        // Only on the way in: a recomposition must not reload the saved row over a calculation the user has
        // since started, and a null design id is a fresh page. An element with no design yet is a fresh page
        // too, which is how an element gets its first design.
        when {
            designId != null -> viewModel.openStoredDesign(designId)
            elementId != null && projectId > 0 -> viewModel.openElementDesign(projectId, elementId)
        }
    }
    val saveNote by viewModel.saveNote.observeAsState()
    val solvedInputs by viewModel.solvedInputs.observeAsState()
    // What the drawing is drawn with: the solved inputs, or the record of the design this page was opened on.
    val drawingInputs by viewModel.drawingInputs.observeAsState()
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
    var barDiameter by remember { mutableStateOf("16") }
    var barSpacing by remember { mutableStateOf("150") }
    
    var axialLoad by remember { mutableStateOf("1200") }
    var axialServiceLoad by remember { mutableStateOf("") } // required project input, no assumed value
    var soilCapacity by remember { mutableStateOf("150") }
    var colLength by remember { mutableStateOf("600") }
    var colWidth by remember { mutableStateOf("300") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    
    // Combined Footing and Boundary Parameters
    var axialLoad2 by remember { mutableStateOf("1000") }
    // Combined only. 600 mm is the depth the combined design has always used; it is now an input so a failing shear check can be answered by
    // thickening instead of by the app silently changing a dimension the engineer signs.
    var combinedThickness by remember { mutableStateOf("600") }
    var colDistance by remember { mutableStateOf("3.5") }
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

    // The inputs a saved design was solved from, as the boxes show them. A record that is not whole fills
    // nothing at all: the page names the fields it could not fill and every box keeps what it had, so a blank
    // box can never be read as "the saved design had nothing here".
    val storedInputs by viewModel.storedInputs.observeAsState()
    val storedForm = remember(storedInputs) { storedInputs?.snapshot?.let { FootingInputsFill.toForm(it) } }
    val storedType = remember(storedForm) {
        storedForm?.let { v -> CalculatorEngine.FootingType.values().firstOrNull { it.name == v.type } }
    }
    val storedCode = remember(storedForm) {
        storedForm?.let { v -> DesignCode.values().firstOrNull { it.name == v.code } }
    }
    LaunchedEffect(storedInputs) {
        val v = storedForm ?: return@LaunchedEffect
        val type = storedType ?: return@LaunchedEffect
        val code = storedCode ?: return@LaunchedEffect
        form.clearAll()
        selectedType = type
        expandedType = false
        selectedCode = code
        barDiameter = v.preferredDiameter
        barSpacing = v.preferredSpacing
        axialLoad = v.pu
        axialServiceLoad = v.ps
        soilCapacity = v.soil
        colLength = v.colT
        colWidth = v.colB
        fcu = v.fcu
        fy = v.fy
        axialLoad2 = v.pu2
        combinedThickness = v.combinedThicknessMm
        colDistance = v.distanceM
        maxLeft = v.maxLeftM
        limitLeftOn = v.maxLeftM.isNotBlank()
        maxRight = v.maxRightM
        limitRightOn = v.maxRightM.isNotBlank()
        excavationDepth = v.excavationDepthM
        workingSpace = v.workingSpaceM
        blindingThickness = v.blindingThicknessM
        colBarDia = v.columnBarDiaMm
        colBarCount = v.columnBarCount
        colTieDia = v.columnTieDiaMm
        colTieSpacing = v.columnTieSpacingMm
        colHeight = v.columnHeightMm
    }

    val fillRefusal: String? = storedInputs?.let { st ->
        when {
            st.missing.isNotEmpty() || st.unreadable.isNotEmpty() -> buildList {
                add(
                    com.civileg.app.domain.calculations.fsT(
                        "لم يُملأ النموذج: هذا التصميم المحفوظ لا يحمل كل المدخلات التي يطلبها النموذج.",
                        "Nothing was filled in: this saved design does not carry every input the form asks for."
                    )
                )
                if (st.missing.isNotEmpty()) add(
                    com.civileg.app.domain.calculations.fsT("المفقود: ", "Missing: ") + st.missing.joinToString(", ")
                )
                if (st.unreadable.isNotEmpty()) add(
                    com.civileg.app.domain.calculations.fsT("غير مقروء: ", "Unreadable: ") + st.unreadable.joinToString(", ")
                )
            }.joinToString("\n")
            st.ok && storedType == null -> com.civileg.app.domain.calculations.fsT(
                "نوع القاعدة في هذا التصميم المحفوظ غير معروف لهذه الصفحة: ",
                "This saved design names a footing type this page does not have: "
            ) + storedForm?.type
            st.ok && storedCode == null -> com.civileg.app.domain.calculations.fsT(
                "كود التصميم في هذا التصميم المحفوظ غير معروف لهذه الصفحة: ",
                "This saved design names a design code this page does not have: "
            ) + storedForm?.code
            else -> null
        }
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
            item { SectionHeader(stringResource(R.string.footing_inputs), R.drawable.ic_footing) }

            item {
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

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "colLength", colLength, stringResource(R.string.footing_column_length_mm), { colLength = it; touch("colLength") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "colWidth", colWidth, stringResource(R.string.footing_column_width_mm), { colWidth = it; touch("colWidth") }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "fcu", fcu, stringResource(R.string.footing_fcu_label), { fcu = it; touch("fcu") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "fy", fy, stringResource(R.string.footing_fy_label), { fy = it; touch("fy") }, Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "axialLoad", axialLoad, stringResource(R.string.footing_pu1_label), { axialLoad = it; touch("axialLoad") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "soilCapacity", soilCapacity, stringResource(R.string.footing_soil_label), { soilCapacity = it; touch("soilCapacity") }, Modifier.weight(1f))
                }
            }

            if (selectedType != CalculatorEngine.FootingType.COMBINED) {
                item {
                    // Unfactored column load for plan size and bearing. Pu above is used for strength checks; neither is derived from the other.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "axialServiceLoad", axialServiceLoad, stringResource(R.string.footing_ps_label), { axialServiceLoad = it; touch("axialServiceLoad") }, Modifier.weight(1f))
                    }
                }
            }

            if (selectedType == CalculatorEngine.FootingType.COMBINED) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "axialLoad2", axialLoad2, stringResource(R.string.footing_pu2_label), { axialLoad2 = it; touch("axialLoad2") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "colDistance", colDistance, stringResource(R.string.footing_distance_label), { colDistance = it; touch("colDistance") }, Modifier.weight(1f))
                    }
                    // Requested depth. The engine may raise it to its code minimum (ECP 203-2025 6-7-1 item 5, printed) and says so in the report.
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "combinedThickness", combinedThickness, stringResource(R.string.footing_thickness_label2), { combinedThickness = it; touch("combinedThickness") }, Modifier.weight(1f))
                    }
                }
            }

            item {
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

            item {
                AppText(stringResource(R.string.footing_rebar_options), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "barDiameter", barDiameter, stringResource(R.string.footing_bar_diameter), { barDiameter = it; touch("barDiameter") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "barSpacing", barSpacing, stringResource(R.string.footing_bar_spacing), { barSpacing = it; touch("barSpacing") }, Modifier.weight(1f))
                }
            }

            item {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { if (selectedCode != it) viewModel.clearResult(); selectedCode = it }
                )
            }

            item {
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
                item {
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
                // LazyColumn item index per field (the combined-only row shifts later rows by one).
                val shift = 1 // the combined-only row or the service-load row always occupies item 5
                val fieldItemIndex = mapOf(
                    "colLength" to 2, "colWidth" to 2, "fcu" to 3, "fy" to 3,
                    "axialLoad" to 4, "soilCapacity" to 4, "axialServiceLoad" to 5, "axialLoad2" to 5, "colDistance" to 5, "combinedThickness" to 5,
                    "maxLeft" to 5 + shift, "maxRight" to 5 + shift,
                    "barDiameter" to 6 + shift, "barSpacing" to 6 + shift,
                    "excavationDepth" to 8 + shift, "workingSpace" to 8 + shift, "blindingThickness" to 8 + shift,
                    "colBarDia" to 10, "colBarCount" to 10, "colTieDia" to 10, "colTieSpacing" to 10, "colHeight" to 10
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
                                FieldSpec("axialLoad", axialLoad, FieldKind.POSITIVE),
                                FieldSpec("soilCapacity", soilCapacity, FieldKind.POSITIVE),
                                FieldSpec("axialServiceLoad", axialServiceLoad, FieldKind.POSITIVE, group = "single"),
                                // Engine runs the combined design only when p2 > 0 and distance > 0.
                                FieldSpec("axialLoad2", axialLoad2, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("colDistance", colDistance, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("combinedThickness", combinedThickness, FieldKind.POSITIVE, group = "combined"),
                                FieldSpec("maxLeft", maxLeft, FieldKind.POSITIVE, group = "left"),
                                FieldSpec("maxRight", maxRight, FieldKind.POSITIVE, group = "right"),
                                FieldSpec("barDiameter", barDiameter, FieldKind.POSITIVE_INT),
                                FieldSpec("barSpacing", barSpacing, FieldKind.POSITIVE),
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
                                    fieldItemIndex[id]?.let { listState.scrollItemToCenter(it) }
                                }
                            }
                            return@AppButton
                        }
                        viewModel.calculateFooting(
                            type = selectedType,
                            p = checked.value("axialLoad"),
                            ps = if (combined) null else checked.value("axialServiceLoad"),
                            fcu = checked.value("fcu"),
                            fy = checked.value("fy"),
                            soil = checked.value("soilCapacity"),
                            colB = checked.value("colWidth"),
                            colT = checked.value("colLength"),
                            code = selectedCode,
                            preferredDiameter = checked.value("barDiameter").toInt(),
                            preferredSpacing = checked.value("barSpacing"),
                            // Not applicable (type != COMBINED): engine ignores them; 0.0 = "not used".
                            p2 = checked.valueOrNull("axialLoad2") ?: 0.0,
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

            storedLabel?.let { label -> item { SavedDesignBanner(label) } }

            // A save from a plan element's page changes the plan, so the page says so rather than leaving the
            // reader to find out from the drawing.
            saveNote?.let { note -> item { ElementSaveNote(note) } }

            fillRefusal?.let { message -> item { FillRefusalCard(message) } }

            result?.let { res ->
                item { SectionHeader(stringResource(R.string.slab_results), R.drawable.ic_calculator) }
                
                item {
                    // isOptimal is an unassessed default, never a verdict; the header follows the real safety checks only.
                    // same rule as the drawing status box: a failing listed check outranks the engine's overall flag
                    val footingFailed = com.civileg.app.ui.compose.components.drawings.footingListedChecksFailed(res)
                    val ecoColor = if (!footingFailed) Color(0xFFF57C00) else Color(0xFFC62828)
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
                                            if (!footingFailed) stringResource(R.string.footing_safe_review)
                                            else stringResource(R.string.footing_unsafe_review),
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
                            ResultRow(stringResource(R.string.column_concrete_vol), "${"%.2f".format(res.concreteVolume)} m³")
                            ResultRow(stringResource(R.string.column_steel_weight), "${"%.2f".format(res.steelWeight)} kg")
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
                                "Bar bending schedule: PRELIMINARY. Bottom bars run the footing length and width less cover at both ends; top bars run the same length plus one 90 degree hook with a 12 phi tail (ECP 203-2025 Table 4-7; the design reference). No bend arc, no lap, no cut-off. Not for fabrication."
                            else
                                "Bar bending schedule: PRELIMINARY. Cutting lengths on the drawing use the SBC 304-CR-2018 hook, bend and lap tables (Table 25.3.1.5.1). Not for fabrication.",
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
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                AppText(
                                    stringResource(R.string.safety_checks),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                res.safetyChecks.filter { !it.notAssessed }.forEach { check ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AppText(
                                            if (check.isSafe) "✓" else if (check.notAssessed) "?" else "✗",
                                            color = if (check.isSafe) Color(0xFF2E7D32) else if (check.notAssessed) Color(0xFFEF6C00) else Color(0xFFC62828),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                            AppText(localizedCheckName(check.name), fontSize = MaterialTheme.typography.bodyMedium.fontSize, fontWeight = FontWeight.Medium)
                                            AppText(
                                                if (check.notAssessed) "غير مقيّم / Not assessed" else "\u2066${String.format("%.2f", check.value)} / ${String.format("%.2f", check.limit)} ${check.unit}\u2069",
                                                fontSize = 11.sp,
                                                color = if (check.notAssessed) Color(0xFFEF6C00) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (check.notAssessed) {
                                                res.assessmentIncomplete.orEmpty().forEach { reason ->
                                                    AppText(reason, fontSize = MaterialTheme.typography.labelSmall.fontSize, color = Color(0xFFEF6C00))
                                                }
                                            }
                                        }
                                    }
                                }
                                // Nov 29 rule: not-computed checks get a plain note, no row.
                                res.assessmentIncomplete.orEmpty().forEach { reason ->
                                    AppText(reason, fontSize = MaterialTheme.typography.labelSmall.fontSize, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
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
                                    col2Width = res.column1Size.first,
                                    col2Depth = res.column1Size.second,
                                    longBottomDia = res.barDiameter.toDouble(),
                                    longBottomCount = res.barsX,
                                    longTopDia = res.topBarDiameter.toDouble(),
                                    longTopCount = res.reinforcementTopX,
                                    transBottomDia = (res.transverseBarDiameter.takeIf { it > 0 } ?: res.barDiameter).toDouble(),
                                    transBottomCount = res.barsY,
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
                                    rebarYDia = res.barDiameter.toDouble(),
                                    rebarYCount = res.barsY,
                                    cover = res.coverMm,
                                    rebarXSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                                    rebarYSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                                    col1X = col1XPos,
                                    col2X = col2XPos,
                                    soilPressureMax = res.soilPressure,
                                    soilPressureMin = res.soilPressure,
                                    column = drawingInputs?.column,
                                    fyMpa = drawingInputs?.fyMpa ?: 0.0,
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
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        result?.let { res ->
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
                            col2Width = res.column1Size.first,
                            col2Depth = res.column1Size.second,
                            longBottomDia = res.barDiameter.toDouble(),
                            longBottomCount = res.barsX,
                            longTopDia = res.topBarDiameter.toDouble(),
                            longTopCount = res.reinforcementTopX,
                            transBottomDia = (res.transverseBarDiameter.takeIf { it > 0 } ?: res.barDiameter).toDouble(),
                            transBottomCount = res.barsY,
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
                            rebarYDia = res.barDiameter.toDouble(),
                            rebarYCount = res.barsY,
                            cover = res.coverMm,
                            rebarXSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                            rebarYSpacingMm = res.reinforcementBottom.spacing.toDouble(),
                            col1X = col1XPos,
                            col2X = col2XPos,
                            soilPressureMax = res.soilPressure,
                            soilPressureMin = res.soilPressure,
                            column = drawingInputs?.column,
                            fyMpa = drawingInputs?.fyMpa ?: 0.0,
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
                AppButton(
                    label = stringResource(R.string.save),
                    fillMaxWidth = false,
                    enabled = projects.any { it.id == selectedProjectId },
                    onClick = {
                        result?.let { viewModel.saveFooting(selectedProjectId, designName, it, elementId) }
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


