package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.compose.components.CheckCardRow
import com.civileg.app.ui.compose.components.CheckRowState
import com.civileg.app.ui.compose.components.SafetyChecksCard
import com.civileg.app.ui.compose.components.cardRow
import com.civileg.app.ui.compose.components.localizedCheckName
import com.civileg.app.ui.compose.components.EngineNotesCard
import com.civileg.app.ui.compose.components.EngineWarningsCard
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.entities.DesignCode

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FieldSpec
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.validation.FormErrorSummary
import com.civileg.app.ui.compose.validation.ValidatedNumberField
import com.civileg.app.ui.compose.validation.rememberFormValidationState
import com.civileg.app.ui.compose.validation.scrollItemToCenter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.livedata.observeAsState
import com.civileg.app.viewmodel.ProjectViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.SlabLapContext
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.SlabSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalSlabDrawing
import com.civileg.app.ui.compose.components.drawings.slabDrawingSummary
import com.civileg.app.ui.compose.components.drawings.ProfessionalWaffleSlabDrawing
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.ui.compose.components.drawings.ProfessionalHordiSlabDrawing
import com.civileg.app.viewmodel.SlabViewModel
import com.civileg.app.viewmodel.WaffleSlabViewModel
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlabScreen(
    viewModel: SlabViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shortSpan by remember { mutableStateOf("4.0") }
    var longSpan by remember { mutableStateOf("5.0") }
    var deadLoad by remember { mutableStateOf("2.5") }
    var liveLoad by remember { mutableStateOf("3.0") }
    var thickness by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    /** (previous code was ECP, the cleared number, new code): set when a code switch clears the strength field, dropped on the next edit of it. */
    var strengthNotice by remember { mutableStateOf<Triple<Boolean, String, DesignCode>?>(null) }
    var fy by remember { mutableStateOf("360") }
    // Optional unit prices typed by the user. Empty = unpriced; there is no built-in rate.
    var priceConcrete by remember { mutableStateOf("") }
    var priceSteel by remember { mutableStateOf("") }
    var preferredDiameter by remember { mutableStateOf("12") }
    // ECP 203-2025 Table 4-13 exposure class (1 to 4); sets the cover. Class 1 is the previous implicit assumption (20 mm).
    var exposureClass by remember { mutableStateOf(1) }
    // User confirmation of the ECP 4-3-1-3-1 conditions for skipping the deflection check; unconfirmed leaves the deflection check out of the verdict.
    var deflectionConditionsConfirmed by remember { mutableStateOf(false) }

    var columnSize by remember { mutableStateOf("400") }
    

    var ribWidth by remember { mutableStateOf("100") }
    var ribSpacing by remember { mutableStateOf("500") }
    var ribSpacingY by remember { mutableStateOf("500") }

    val form = rememberFormValidationState()
    val listState = rememberLazyListState()
    // Item index of each field row, recorded by the list builder below (rows shift with the slab type).
    val fieldItemIndex = remember { mutableMapOf<String, Int>() }
    var selectedType by remember { mutableStateOf(CalculatorEngine.SlabType.SOLID) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var expandedType by remember { mutableStateOf(false) }
    var expandedCode by remember { mutableStateOf(false) }
    // Field crank (takreeb) option for the solid slab schedule. Off by default: no existing design
    // silently gains steel.
    var slabCrankOn by remember { mutableStateOf(false) }
    // Declared support system. UNSPECIFIED means the user stated none: the page presumes nothing and
    // the Table 4-10 waiver stays off.
    var slabSupportCondition by remember { mutableStateOf(SlabSupportCondition.UNSPECIFIED) }
    LaunchedEffect(slabCrankOn) { viewModel.setCrankBottomBars(slabCrankOn) }
    
    val result by viewModel.result.observeAsState()
    val boqRows by viewModel.boqRows.collectAsState()
    // Input-consistency warnings (for example a dead load below the slab's own weight). Both this
    // screen and the PDF read this list, so a warning shown here is in the filed report too.
    val validationReport by viewModel.validationReport.observeAsState()
    val solved by viewModel.solvedInputs.observeAsState()
    // Any edit makes the shown result stale: drop it and that field's old error.
    fun touch(id: String) { form.clear(id); viewModel.clearResult() }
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
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    var showSaveDialog by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val defaultSlabName = stringResource(R.string.slab_default_name)
    var designName by remember { mutableStateOf(defaultSlabName) }
    val configuration = LocalConfiguration.current
    val screenW = configuration.screenWidthDp.dp


    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_slab_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (result != null) {
                        IconButton(onClick = { showSaveDialog = true }) {
                            Icon(Icons.Default.Save, contentDescription = stringResource(R.string.save_to_project), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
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
            var itemCounter = 0
            fun reg(vararg ids: String) { ids.forEach { fieldItemIndex[it] = itemCounter }; itemCounter++ }
            fieldItemIndex.clear()
            reg()
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = expandedType,
                        onExpandedChange = { expandedType = !expandedType },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = selectedType.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.slab_type_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedType) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = expandedType, onDismissRequest = { expandedType = false }) {
                            // Only the types this engine designs: a type that falls through to the
                            // solid path would come back as a solid-slab design under its own name. The waffle is not
                            // offered here on any code: this page carries a slab on columns, and on all three codes the
                            // waffle type drew a sheet for a member whose rib steel was never designed. The row under the
                            // list sends the engineer to the page that designs it. The type is not removed from the
                            // engine, so a saved project that already holds one still opens and shows the refusal reason
                            // where the sheet was.
                            CalculatorEngine.SlabType.values()
                                .filter { it.designedBySlabEngine && it != CalculatorEngine.SlabType.WAFFLE }
                                .forEach { type ->
                                    DropdownMenuItem(
                                        text = { AppText(type.displayName) },
                                        onClick = {
                                            if (selectedType != type) { form.clearAll(); viewModel.clearResult() }
                                            selectedType = type
                                            expandedType = false
                                        }
                                    )
                                }
                            DropdownMenuItem(
                                text = { AppText(stringResource(R.string.slab_waffle_redirect)) },
                                onClick = {},
                                enabled = false
                            )
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = expandedCode,
                        onExpandedChange = { expandedCode = !expandedCode },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = selectedCode.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.slab_code_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCode) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                            shape = RoundedCornerShape(12.dp)
                        )
                        ExposedDropdownMenu(expanded = expandedCode, onDismissRequest = { expandedCode = false }) {
                            DesignCode.values().forEach { code ->
                                DropdownMenuItem(
                                    text = { AppText(code.displayName) },
                                    onClick = {
                                        if (selectedCode != code) {
                                            viewModel.clearResult()
                                            // The strength entry changes meaning between ECP (fcu, cube) and SBC/ACI (f'c, cylinder). No conversion factor is printed in either code,
                                            // so none is applied: the field is cleared and the notice below keeps the old number visible.
                                            if ((selectedCode == DesignCode.ECP) != (code == DesignCode.ECP)) {
                                                strengthNotice = Triple(selectedCode == DesignCode.ECP, fcu, code)
                                                fcu = ""
                                                form.clear("fcu")
                                            }
                                        }
                                        selectedCode = code
                                        expandedCode = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Where the two types this page does not design are: the dedicated pages.
            item {
                AppText(
                    stringResource(R.string.slab_other_pages_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            reg()
            item { SectionHeader(stringResource(R.string.slab_dimensions_loading), R.drawable.ic_slab) }

            reg("shortSpan", "longSpan")
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "shortSpan", shortSpan, stringResource(R.string.span_x_label), { shortSpan = it; touch("shortSpan") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "longSpan", longSpan, stringResource(R.string.span_y_label), { longSpan = it; touch("longSpan") }, Modifier.weight(1f))
                }
            }

            reg("deadLoad", "liveLoad")
            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValidatedNumberField(form, "deadLoad", deadLoad, stringResource(R.string.slab_dl_label), { deadLoad = it; touch("deadLoad") }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ValidatedNumberField(form, "liveLoad", liveLoad, stringResource(R.string.slab_ll_label), { liveLoad = it; touch("liveLoad") }, Modifier.weight(1f))
                }
            }

            reg()
            item { SectionHeader(stringResource(R.string.beam_material_props), R.drawable.ic_calculator) }

            reg("fcu", "fy")
            item {
                Row(modifier = Modifier.testTag("row_slab_materials").fillMaxWidth()) {
                    ValidatedNumberField(form, "fcu", fcu, if (selectedCode == DesignCode.ECP) stringResource(R.string.fcu_label) else stringResource(R.string.slab_fc_cylinder_label), { fcu = it; strengthNotice = null; touch("fcu") }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ValidatedNumberField(form, "fy", fy, stringResource(R.string.fy_label), { fy = it; touch("fy") }, Modifier.weight(1f))
                }
            }
            
            strengthNotice?.let { n ->
                item {
                    AppText(
                        stringResource(if (n.first) R.string.slab_fcu_cleared else R.string.slab_fc_cleared, n.second.ifBlank { "-" }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            reg("priceConcrete", "priceSteel")
            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValidatedNumberField(form, "priceConcrete", priceConcrete, stringResource(R.string.slab_price_concrete), { priceConcrete = it; touch("priceConcrete") }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ValidatedNumberField(form, "priceSteel", priceSteel, stringResource(R.string.slab_price_steel), { priceSteel = it; touch("priceSteel") }, Modifier.weight(1f))
                }
            }

            reg("thickness", "preferredDiameter")
            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValidatedNumberField(form, "thickness", thickness, stringResource(R.string.slab_thickness_mm), { thickness = it; touch("thickness") }, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    ValidatedNumberField(form, "preferredDiameter", preferredDiameter, stringResource(R.string.slab_bar_diameter_mm), { preferredDiameter = it; touch("preferredDiameter") }, Modifier.weight(1f))
                }
            }

            if (selectedType == CalculatorEngine.SlabType.SOLID) {
                reg()
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (selectedCode == DesignCode.ECP) {
                            val fcuNow = fcu.toDoubleOrNull() ?: 25.0
                            val coverNow = com.civileg.app.domain.calculations.ecp.ECPSlab.slabCover(exposureClass, fcuNow)
                            AppText(stringResource(R.string.slab_exposure_cover, "%.0f".format(java.util.Locale.US, coverNow)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                (1..4).forEach { c ->
                                    FilterChip(
                                        selected = exposureClass == c,
                                        onClick = { exposureClass = c; viewModel.clearResult() },
                                        label = { AppText("$c") }
                                    )
                                }
                            }
                        }
                        if (selectedCode == DesignCode.ECP) {
                            AppText(stringResource(R.string.slab_support_condition), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    SlabSupportCondition.UNSPECIFIED to R.string.slab_sup_unspec,
                                    SlabSupportCondition.SIMPLY_SUPPORTED to R.string.slab_sup_simple,
                                    SlabSupportCondition.ONE_END_CONTINUOUS to R.string.slab_sup_one_end,
                                    SlabSupportCondition.BOTH_ENDS_CONTINUOUS to R.string.slab_sup_both_ends
                                ).forEach { (cond, labelRes) ->
                                    FilterChip(
                                        selected = slabSupportCondition == cond,
                                        onClick = { slabSupportCondition = cond; viewModel.clearResult() },
                                        label = { AppText(stringResource(labelRes)) }
                                    )
                                }
                            }
                            AppText(stringResource(R.string.slab_sup_hint), style = MaterialTheme.typography.bodySmall)
                        }
                        run {  // all codes: the user answer feeds the ECP 4-3-1-3-1 and the SBC/ACI 7.3.1.1 deflection exemptions
                            AppText(stringResource(if (selectedCode == DesignCode.ECP) R.string.slab_deflection_condition_note else R.string.slab_deflection_condition_note_sbc), style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = !deflectionConditionsConfirmed,
                                    onClick = { deflectionConditionsConfirmed = false; viewModel.clearResult() },
                                    label = { AppText(stringResource(R.string.slab_not_confirmed)) }
                                )
                                FilterChip(
                                    selected = deflectionConditionsConfirmed,
                                    onClick = { deflectionConditionsConfirmed = true; viewModel.clearResult() },
                                    label = { AppText(stringResource(R.string.slab_confirmed)) }
                                )
                            }
                        }
                        AppText(
                            "Supports: " + com.civileg.app.domain.calculations.base.SupportConditionNote.EDGES_DECLARED + ".",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE65100)
                        )
                    }
                }
            }

            if (selectedType == CalculatorEngine.SlabType.HOLLOW_BLOCK) {
                reg()
                item {
                    SectionHeader(stringResource(R.string.slab_ribbed_dims), R.drawable.ic_slab)
                }
                reg("ribWidth", "ribSpacing")
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "ribWidth", ribWidth, stringResource(R.string.slab_rib_width_mm), { ribWidth = it; touch("ribWidth") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "ribSpacing", ribSpacing, stringResource(R.string.slab_rib_spacing_mm), { ribSpacing = it; touch("ribSpacing") }, Modifier.weight(1f))
                    }
                }
            }

            if (selectedType == CalculatorEngine.SlabType.WAFFLE) {
                reg()
                item {
                    SectionHeader(stringResource(R.string.slab_waffle_dims), R.drawable.ic_slab)
                }
                reg("ribWidth", "ribSpacing")
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "ribWidth", ribWidth, stringResource(R.string.slab_rib_width_mm), { ribWidth = it; touch("ribWidth") }, Modifier.weight(1f))
                        ValidatedNumberField(form, "ribSpacing", ribSpacing, stringResource(R.string.slab_waffle_spacing_x_mm), { ribSpacing = it; touch("ribSpacing") }, Modifier.weight(1f))
                    }
                }
                reg("ribSpacingY")
                item {
                    ValidatedNumberField(form, "ribSpacingY", ribSpacingY, stringResource(R.string.slab_waffle_spacing_y_mm), { ribSpacingY = it; touch("ribSpacingY") }, Modifier.fillMaxWidth())
                }
                reg("columnSize")
                item {
                    // WAFFLE solid head uses the column size; it used to be an unseen 400 mm default.
                    ValidatedNumberField(form, "columnSize", columnSize, stringResource(R.string.slab_column_width_mm), { columnSize = it; touch("columnSize") }, Modifier.fillMaxWidth())
                }
            }

            reg()
            item {
                FormErrorSummary(form)
                AppButton(
                    label = stringResource(R.string.slab_design_now),
                    onClick = {
                        viewModel.clearResult() // never leave a stale result on screen
                        val groups = buildSet {
                            when (selectedType) {
                                // FLAT and POST_TENSION have no branches here: the type selector offers only the types
                                // this engine designs, and CalculatorEngine refuses both by name, pointing at the page
                                // that does design them. The groups these two lines switched on ("flat", "pt",
                                // "openings") are registered by no validation rule, so they validated nothing.
                                CalculatorEngine.SlabType.HOLLOW_BLOCK -> add("rib")
                                CalculatorEngine.SlabType.WAFFLE -> { add("rib"); add("waffle") }
                                else -> {}
                            }
                        }
                        // Physical rules only (positive / non-negative / whole). The old fcu 15-60, fy 200-700
                        // and thickness 50-500 cut-offs had no recorded code source and are not enforced.
                        val checked = FormValidator.validate(
                            listOf(
                                FieldSpec("shortSpan", shortSpan, FieldKind.POSITIVE),
                                FieldSpec("longSpan", longSpan, FieldKind.POSITIVE),
                                FieldSpec("deadLoad", deadLoad, FieldKind.NON_NEGATIVE),
                                FieldSpec("liveLoad", liveLoad, FieldKind.NON_NEGATIVE),
                                FieldSpec("fcu", fcu, FieldKind.POSITIVE),
                                FieldSpec("fy", fy, FieldKind.POSITIVE),
                                FieldSpec("thickness", thickness, FieldKind.POSITIVE),
                                FieldSpec("preferredDiameter", preferredDiameter, FieldKind.POSITIVE_INT),
                                FieldSpec("ribWidth", ribWidth, FieldKind.POSITIVE, group = "rib"),
                                FieldSpec("ribSpacing", ribSpacing, FieldKind.POSITIVE, group = "rib"),
                                FieldSpec("ribSpacingY", ribSpacingY, FieldKind.POSITIVE, group = "waffle"),
                                FieldSpec("columnSize", columnSize, FieldKind.POSITIVE, group = "waffle")
                            ) + listOfNotNull(
                                // Optional: validated only when something is typed.
                                if (priceConcrete.isNotBlank()) FieldSpec("priceConcrete", priceConcrete, FieldKind.POSITIVE) else null,
                                if (priceSteel.isNotBlank()) FieldSpec("priceSteel", priceSteel, FieldKind.POSITIVE) else null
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
                        viewModel.calculateSlabPro(
                            lx = checked.value("shortSpan"),
                            ly = checked.value("longSpan"),
                            deadLoad = checked.value("deadLoad"),
                            liveLoad = checked.value("liveLoad"),
                            fcu = checked.value("fcu"),
                            fy = checked.value("fy"),
                            ts = checked.value("thickness"),
                            preferredDiameter = checked.value("preferredDiameter").toInt(),
                            type = selectedType,
                            code = selectedCode,
                            // Not applicable for this type: the engine ignores them; 0.0 means "not used".
                            prestressForce = checked.valueOrNull("prestressForce") ?: 0.0,
                            dropPanelThickness = checked.valueOrNull("dropPanelThickness") ?: 0.0,
                            columnSize = checked.valueOrNull("columnSize") ?: 0.0,
                            openingWidth = checked.valueOrNull("openingWidth") ?: 0.0,
                            openingLength = checked.valueOrNull("openingLength") ?: 0.0,
                            ribWidth = checked.valueOrNull("ribWidth") ?: 0.0,
                            ribSpacing = checked.valueOrNull("ribSpacing") ?: 0.0,
                            exposureClass = exposureClass,
                            deflectionConditionsConfirmed = deflectionConditionsConfirmed,
                            unitPriceConcrete = checked.valueOrNull("priceConcrete"),
                            unitPriceSteel = checked.valueOrNull("priceSteel"),
                            supportCondition = slabSupportCondition
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
            }

            result?.let { res ->
                val sol = solved ?: return@let
                item { SectionHeader(stringResource(R.string.slab_results), R.drawable.ic_calculator) }
                
                if (res.code == DesignCode.ACI) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            AppText("ACI 318 evaluated from SBC 304 text", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                // The report's findings sit on the result they are about, in the same words the report prints:
                // the page and the PDF's input-warning section are built from this one list.
                val notes = ValidationNotes.of(validationReport)
                if (!notes.isEmpty) {
                    item { ValidationWarningsCard(notes) }
                }

                // What the engine found about the result it produced: a failed check, a missing input, a
                // qualification. Shown only when the engine wrote them as a pair - Arabic on the page, English on
                // the sheet - so this page never prints English under an Arabic header. A branch whose engine is
                // still English-only shows nothing here, exactly as it did before, and its findings still reach
                // the DXF sheet, which reads the English projection.
                val engineWarnings = res.warnings
                if (engineWarnings.isNotEmpty() && res.warningsEn.orEmpty().size == engineWarnings.size) {
                    item { EngineWarningsCard(engineWarnings) }
                }

                // The clauses and the lines behind the numbers. The card above carries what the engine found; this one
                // carries the reasons, which this page printed nowhere.
                if (res.codeNotes.isNotEmpty()) {
                    item { EngineNotesCard(res.codeNotes) }
                }

                item { SlabResultCard(res) }

                if (res.calculationSteps.isNotEmpty()) {
                    item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.stp_slab_title)) }

                    // Lap and stock-length context for the schedule: null when a grade is missing, and
                    // then the withheld note under the table says the laps are not applied.
                    val solLapContext = SlabLapContext.of(sol.code, sol.fcu, sol.fy, sol.ts)
                    val solCrank = if (slabCrankOn && res.coverMm > 0.0) BbsGenerator.slabCrank(
                        thicknessMm = res.thickness,
                        coverMm = res.coverMm,
                        barDiaMm = res.reinforcementMain.diameter,
                        // Clear span = the panel span less the declared support width; a blank support
                        // width leaves the full span, and the withheld note prints the value used.
                        clearSpanMm = sol.lx * 1000.0 - sol.columnSize.coerceAtLeast(0.0),
                        // The declared support system (chips above) sets the crank ends: edge L_clear/7,
                        // interior L_clear/5; not declared = both ends edge. Analysis stays simply supported.
                        supportCondition = slabSupportCondition
                    ) else null
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = slabCrankOn, role = Role.Switch, onValueChange = { slabCrankOn = it }),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Switch(checked = slabCrankOn, onCheckedChange = null)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    AppText(stringResource(R.string.slab_crank_toggle), fontWeight = FontWeight.Bold)
                                }
                                AppText(stringResource(R.string.slab_crank_hint), fontSize = AppFontSize.Small)
                            }
                        }
                    }
                    val bbsEntries = runCatching {
                        BbsGenerator.generateSlabBbs(
                            mark = "S1",
                            result = res,
                            lxMm = (sol.lx) * 1000.0,
                            lyMm = (sol.ly) * 1000.0,
                            // The cover the engine designed d with; 25 mm only when the result carries none.
                            coverMm = res.coverMm.takeIf { it > 0.0 } ?: 25.0,
                            lapContext = solLapContext,
                            crank = solCrank
                        )
                    }.getOrDefault(emptyList())
                    if (bbsEntries.isNotEmpty()) {
                        item { BbsTableCard(bbsEntries, title = stringResource(R.string.slab_bbs_title)) }
                        item {
                            AppText(
                                BbsGenerator.slabBbsWithheld(
                                    lapsApplied = solLapContext != null,
                                    crank = solCrank,
                                    // ECP 4-2-5-4-1 item ح: a bar over 32 mm is welded or coupled, never lapped.
                                    oversizeEcpBarMm = if (sol.code == DesignCode.ECP) listOf(
                                        res.reinforcementMain.diameter,
                                        res.reinforcementSecondary.diameter,
                                        res.topMeshBar.diameter
                                    ).firstOrNull { it > 32 } else null
                                ).joinToString("; "),
                                fontSize = AppFontSize.Small, color = Color(0xFFF57C00)
                            )
                        }
                    }

                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.slab_boq_title)) }
                    }
                }

                if (res.safetyChecks.isNotEmpty()) {
                    item {
                        // The three state rows of the hollow-block slab (material bond class, serviceability, engineering acceptance)
                        // and then every check the engine produced, in its order. A state row prints whether or not its flag
                        // holds: the row used to exist only when the news was good, so a missing declaration read as a line the
                        // page simply did not have. A false flag is a check that did not run, with the reason it did not, or a
                        // failure - never an absent row.
                        val declaredLabel = stringResource(R.string.slab_status_declared)
                        val assessedLabel = stringResource(R.string.slab_status_assessed)
                        val acceptedLabel = stringResource(R.string.slab_status_accepted)
                        val rows = ArrayList<CheckCardRow>()
                        if (res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) {
                            val bondMissing = !res.bondClassAssessed
                            val serviceabilityMissing = !res.serviceabilityAssessed
                            val checkFailed = res.assessedFailure ?: !res.isSafe
                            rows += CheckCardRow(
                                stringResource(R.string.slab_material_assessment),
                                if (bondMissing) HordiVerdict.BOND_NOT_ASSESSED else declaredLabel,
                                if (bondMissing) CheckRowState.DID_NOT_RUN else CheckRowState.PASS
                            )
                            rows += CheckCardRow(
                                stringResource(R.string.slab_serviceability_deflection),
                                if (serviceabilityMissing) HordiVerdict.DEFLECTION_NOT_ASSESSED else assessedLabel,
                                if (serviceabilityMissing) CheckRowState.DID_NOT_RUN else CheckRowState.PASS
                            )
                            // Acceptance is not a third flag of its own: it is false when a check failed, or when the two
                            // states above are still open. Those are two different things and the row says which.
                            val acceptanceState = when {
                                res.engineeringAcceptance -> CheckRowState.PASS
                                checkFailed -> CheckRowState.FAIL
                                else -> CheckRowState.DID_NOT_RUN
                            }
                            rows += CheckCardRow(
                                stringResource(R.string.slab_engineering_acceptance),
                                when (acceptanceState) {
                                    CheckRowState.PASS -> acceptedLabel
                                    CheckRowState.FAIL -> ""
                                    CheckRowState.DID_NOT_RUN -> listOfNotNull(
                                        HordiVerdict.BOND_NOT_ASSESSED.takeIf { bondMissing },
                                        HordiVerdict.DEFLECTION_NOT_ASSESSED.takeIf { serviceabilityMissing }
                                    ).joinToString(" ")
                                },
                                acceptanceState
                            )
                        }
                        rows += res.safetyChecks.map { it.cardRow() }
                        SafetyChecksCard(
                            title = stringResource(R.string.safety_checks),
                            // The deflection and cracking rows are the ones this page used to drop. They are required checks that
                            // did not run, and each row now states the exemption clause it failed (4-3-1-3-1, 4-3-2-6, Table 4-10)
                            // or the input the test was missing, so the card never reads as a full set of checks.
                            rows = rows
                        )
                    }
                }

                // The generic equation card was placeholder text, not the method of the selected code edition; the engine steps card above is the record.

                item {
                    val pdfErrorMsg = stringResource(R.string.beam_pdf_error)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "slab_export_pdf",
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { file ->
                                        if (file == null) {
                                            pdfError = pdfErrorMsg
                                        } else {
                                            pdfError = null
                                        }
                                    }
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
                    val drawingHeight = if (configuration.smallestScreenWidthDp >= 600) 580 else 480
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.slab_drawing_title),
                        subtitle = stringResource(R.string.slab_reinforcement_subtitle),
                        viewModes = when (sol.type) {
                            CalculatorEngine.SlabType.WAFFLE, CalculatorEngine.SlabType.HOLLOW_BLOCK -> listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.view_section), stringResource(R.string.slab_view_detail))
                            else -> listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.view_section), stringResource(R.string.view_reinforcement))
                        },
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingHeightDp = drawingHeight,
                        drawingContent = {
                            when (sol.type) {
                                CalculatorEngine.SlabType.WAFFLE -> {
                                    // A waffle the engine did not design has no member to draw. The sheet used to be
                                    // drawn anyway, so a refusal reached the page as a drawing of a slab nobody
                                    // designed; the engine's own reason takes the sheet's place instead.
                                    if (res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED) {
                                        WaffleRefusalNote(res.warnings)
                                    } else ProfessionalWaffleSlabDrawing(
                                        lx = (sol.lx) * 1000.0,
                                        ly = (sol.ly) * 1000.0,
                                        ribSpacing = sol.ribSpacing,
                                        ribWidth = sol.ribWidth,
                                        ribHeight = res.thickness.toDouble() - 50.0,
                                        toppingThickness = 50.0,
                                        // The head and column the engine designed with, read off its own result: no
                                        // floor and no literal here, so a design that stamped 0.0 draws the drawing's
                                        // own fallback rather than a head nobody designed.
                                        solidHeadSize = res.solidHeadSizeMm,
                                        columnWidth = res.columnWidthMm,
                                        ribBottomDia = res.reinforcementMain.diameter.toDouble(),
                                        ribBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                        ribTopDia = res.reinforcementSecondary.diameter.toDouble(),
                                        ribTopCount = res.reinforcementSecondary.numBars.coerceAtLeast(2),
                                        headBottomDia = res.reinforcementMain.diameter.toDouble(),
                                        // The head's bars are the rib's: the count the design states, not a literal 6.
                                        headBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                        // The cover the design ran on. 25.0 was the page's own default and it disagreed with
                                        // the waffle engine's 20 and with the waffle page, which passes the entered cover.
                                        cover = if (res.coverMm > 0.0) res.coverMm else 25.0,
                                        viewMode = selectedViewMode,
                                        designCode = sol.code,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                CalculatorEngine.SlabType.HOLLOW_BLOCK -> {
                                    ProfessionalHordiSlabDrawing(
                                        span = (sol.lx) * 1000.0,
                                        ribWidth = sol.ribWidth,
                                        ribSpacing = sol.ribSpacing,
                                        totalThickness = res.thickness.toDouble(),
                                        toppingThickness = 50.0,
                                        ribBottomDia = res.reinforcementMain.diameter.toDouble(),
                                        ribBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                        stirrupDia = HordiSlabDesign.DEFAULT_LINK_DIA_MM,
                                        stirrupSpacing = 200.0,
                                        cover = HordiSlabDesign.DEFAULT_COVER_MM,
                                        viewMode = selectedViewMode,
                                        designCode = sol.code,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                else -> {
                                    run {
                val sheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing() }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else ProfessionalSlabDrawing(
                                        designCode = sol.code,
                                        slabType = sol.type.displayNameEn,
                                        slabThickness = res.thickness.toDouble(),
                                        spanX = sol.lx,
                                        spanY = sol.ly,
                                        mainRebarDia = res.reinforcementMain.diameter.toDouble(),
                                        mainRebarSpacing = res.reinforcementMain.spacing.toDouble(),
                                        distRebarDia = res.reinforcementSecondary.diameter.toDouble(),
                                        distRebarSpacing = res.reinforcementSecondary.spacing.toDouble(),
                                        cover = if (res.coverMm > 0.0) res.coverMm else 25.0,
                                        dropPanelSize = 0.0, // thickness is not a plan size; the slab screen has no plan-size input
                                        ribWidth = if (sol.type == CalculatorEngine.SlabType.HOLLOW_BLOCK || sol.type == CalculatorEngine.SlabType.WAFFLE) sol.ribWidth else 0.0,
                                        ribSpacing = if (sol.type == CalculatorEngine.SlabType.HOLLOW_BLOCK || sol.type == CalculatorEngine.SlabType.WAFFLE) sol.ribSpacing else 0.0,
                                        viewMode = selectedViewMode,
                                        resultSummary = slabDrawingSummary(res),
                                        modifier = Modifier.fillMaxWidth(),
                                        momentX = res.momentX,
                                        momentY = res.momentY,
                                        factoredLoad = res.totalLoad,
                                        fcu = sol.fcu,
                                        fy = sol.fy,
                                        isSafe = res.isSafe,
                                        incomplete = res.isSafe && !res.serviceabilityAssessed,
                                        utilizationRatio = res.utilizationRatio,
                                mainAsReqFromEngine = res.safetyChecks.firstOrNull { it.key == CalculatorEngine.KEY_SLAB_FLEX_MAIN }?.limit,
                                distAsReqFromEngine = res.safetyChecks.firstOrNull { it.key == CalculatorEngine.KEY_SLAB_FLEX_SECONDARY }?.limit,
                                topMeshDia = if (res.topMeshRequired > 0.0) res.topMeshBar.diameter.toDouble() else 0.0,
                                topMeshSpacing = if (res.topMeshRequired > 0.0) res.topMeshBar.spacing.toDouble() else 0.0,
                                topMeshAsReqFromEngine = if (res.topMeshRequired > 0.0) res.topMeshRequired else null
                                    )
            }
                                }
                            }
                        }
                    )
                }
            }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        result?.let { res ->
            val sol = solved ?: return@let
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    when (sol.type) {
                        CalculatorEngine.SlabType.WAFFLE -> {
                            // The same rule in the capture layer: a refused waffle must not reach the PDF as a sheet.
                            if (res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED) {
                                WaffleRefusalNote(res.warnings)
                            } else ProfessionalWaffleSlabDrawing(
                                lx = (sol.lx) * 1000.0,
                                ly = (sol.ly) * 1000.0,
                                ribSpacing = sol.ribSpacing,
                                ribWidth = sol.ribWidth,
                                ribHeight = res.thickness.toDouble() - 50.0,
                                toppingThickness = 50.0,
                                // Same rule as the other waffle drawing call: the head the engine designed with.
                                solidHeadSize = res.solidHeadSizeMm,
                                columnWidth = res.columnWidthMm,
                                ribBottomDia = res.reinforcementMain.diameter.toDouble(),
                                ribBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                ribTopDia = res.reinforcementSecondary.diameter.toDouble(),
                                ribTopCount = res.reinforcementSecondary.numBars.coerceAtLeast(2),
                                headBottomDia = res.reinforcementMain.diameter.toDouble(),
                                headBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                cover = if (res.coverMm > 0.0) res.coverMm else 25.0,
                                viewMode = 0,
                                designCode = sol.code,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        CalculatorEngine.SlabType.HOLLOW_BLOCK -> {
                            ProfessionalHordiSlabDrawing(
                                span = (sol.lx) * 1000.0,
                                ribWidth = sol.ribWidth,
                                ribSpacing = sol.ribSpacing,
                                totalThickness = res.thickness.toDouble(),
                                toppingThickness = 50.0,
                                ribBottomDia = res.reinforcementMain.diameter.toDouble(),
                                ribBottomCount = res.reinforcementMain.numBars.coerceAtLeast(2),
                                stirrupDia = HordiSlabDesign.DEFAULT_LINK_DIA_MM,
                                stirrupSpacing = 200.0,
                                cover = HordiSlabDesign.DEFAULT_COVER_MM,
                                viewMode = 0,
                                designCode = sol.code,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        else -> {
                            run {
                val sheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing() }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else ProfessionalSlabDrawing(
                                designCode = sol.code,
                                slabType = sol.type.displayNameEn,
                                slabThickness = res.thickness.toDouble(),
                                spanX = sol.lx,
                                spanY = sol.ly,
                                mainRebarDia = res.reinforcementMain.diameter.toDouble(),
                                mainRebarSpacing = res.reinforcementMain.spacing.toDouble(),
                                distRebarDia = res.reinforcementSecondary.diameter.toDouble(),
                                distRebarSpacing = res.reinforcementSecondary.spacing.toDouble(),
                                cover = if (res.coverMm > 0.0) res.coverMm else 25.0,
                                dropPanelSize = 0.0, // thickness is not a plan size; the slab screen has no plan-size input
                                ribWidth = if (sol.type == CalculatorEngine.SlabType.HOLLOW_BLOCK || sol.type == CalculatorEngine.SlabType.WAFFLE) sol.ribWidth else 0.0,
                                ribSpacing = if (sol.type == CalculatorEngine.SlabType.HOLLOW_BLOCK || sol.type == CalculatorEngine.SlabType.WAFFLE) sol.ribSpacing else 0.0,
                                viewMode = 0,
                                resultSummary = slabDrawingSummary(res),
                                modifier = Modifier.fillMaxWidth(),
                                momentX = res.momentX,
                                momentY = res.momentY,
                                factoredLoad = res.totalLoad,
                                fcu = sol.fcu,
                                fy = sol.fy,
                                isSafe = res.isSafe,
                                        incomplete = res.isSafe && !res.serviceabilityAssessed,
                                utilizationRatio = res.utilizationRatio,
                                mainAsReqFromEngine = res.safetyChecks.firstOrNull { it.key == CalculatorEngine.KEY_SLAB_FLEX_MAIN }?.limit,
                                distAsReqFromEngine = res.safetyChecks.firstOrNull { it.key == CalculatorEngine.KEY_SLAB_FLEX_SECONDARY }?.limit,
                                topMeshDia = if (res.topMeshRequired > 0.0) res.topMeshBar.diameter.toDouble() else 0.0,
                                topMeshSpacing = if (res.topMeshRequired > 0.0) res.topMeshBar.spacing.toDouble() else 0.0,
                                topMeshAsReqFromEngine = if (res.topMeshRequired > 0.0) res.topMeshRequired else null
                            )
            }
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
                        AppText(stringResource(R.string.slab_calculating), style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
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
                        AppText(stringResource(R.string.slab_calculating), style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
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
                        label = { AppText(stringResource(R.string.slab_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
                    // The only way to keep the saved slab and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a variant is unreachable.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveSlabAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveSlab(pId, designName, it) }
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
private fun SlabResultCard(res: CalculatorEngine.SlabResult) {
    // A stand-in ratio gets no colour of its own: a green ring on a panel whose flexure failed reads as a pass.
    val utilizationNotMeasured = com.civileg.app.domain.calculations.utils.UtilizationDisplay.isNotMeasured(res)
    val utilizationColor = when {
        utilizationNotMeasured -> MaterialTheme.colorScheme.onSurfaceVariant
        res.utilizationRatio > 1.0 -> Color.Red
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
                    AppText(
                        stringResource(R.string.consultant_ratio),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // One verdict, and only where the result supports one: a failing check is FAIL; SAFE only when the
                    // deflection check has run too. A hollow-block result carries no verdict word at all.
                    val hollow = res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK
                    // A design nobody produced says so. It is not a failed design and it is not a pass: the state is
                    // read from the result's assessment, so no engine that produces nothing can reach the failure
                    // word or the failure colour by leaving isSafe at false.
                    val notAttempted = res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED
                    val verdictText: String? = when {
                        hollow -> null
                        notAttempted -> stringResource(R.string.slab_no_design_produced)
                        !res.isSafe -> stringResource(R.string.slab_unsafe)
                        !res.serviceabilityAssessed -> null
                        else -> stringResource(R.string.slab_verdict_safe)
                    }
                    val verdictDetail: String? = when {
                        hollow -> null
                        notAttempted -> null
                        !res.isSafe -> null
                        !res.serviceabilityAssessed -> null
                        else -> "SAFE - all checks pass (" + com.civileg.app.domain.calculations.base.SupportConditionNote.EDGES_SHORT + ")"
                    }
                    val verdictColor = when {
                        hollow -> if (res.engineeringAcceptance) MaterialTheme.colorScheme.onSurfaceVariant else Color.Red
                        notAttempted -> MaterialTheme.colorScheme.onSurfaceVariant
                        !res.isSafe -> Color.Red
                        !res.serviceabilityAssessed -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color(0xFF2E7D32)
                    }
                    if (verdictText != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (verdictColor == Color(0xFF2E7D32)) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = null,
                                tint = verdictColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Column {
                                AppText(
                                    verdictText,
                                    fontWeight = FontWeight.Bold,
                                    color = verdictColor
                                )
                                if (verdictDetail != null) {
                                    AppText(verdictDetail, style = MaterialTheme.typography.labelSmall, color = verdictColor)
                                }
                            }
                        }
                    }
                }

                Box(contentAlignment = Alignment.Center) {
                    val animatedRatio by animateFloatAsState(
                        targetValue = com.civileg.app.domain.calculations.utils.UtilizationDisplay.ringProgress(res),
                        animationSpec = tween(1000), label = ""
                    )
                    CircularProgressIndicator(
                        progress = { animatedRatio },
                        modifier = Modifier.size(54.dp),
                        strokeWidth = 5.dp,
                        // The ring reads the assessment, not the raw flag: an unproduced design has isSafe = false and
                        // would otherwise be painted in the failure colour for a design that does not exist.
                        color = if (utilizationNotMeasured || res.assessment == CalculatorEngine.SlabAssessment.NOT_ATTEMPTED || (res.isSafe && (!res.serviceabilityAssessed || (res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK && !res.engineeringAcceptance)))) MaterialTheme.colorScheme.onSurfaceVariant else utilizationColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    AppText(
                        if (utilizationNotMeasured) stringResource(R.string.hordi_val_util_check_failed)
                        else com.civileg.app.utils.DesignNumberFormat.percent(res.utilizationRatio),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            // The n/a is never anonymous: the engine names the check that closed, the same way the waffle page does.
            if (utilizationNotMeasured) {
                com.civileg.app.domain.calculations.utils.UtilizationDisplay.markerCheckName(res)?.let { check ->
                    AppText(
                        check,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ResultItem(stringResource(R.string.slab_thickness_label2), "${res.thickness} mm")
                ResultItem(stringResource(R.string.slab_moment_mx), "${"%.1f".format(java.util.Locale.US, res.momentX)} kN.m")
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ResultItem(stringResource(R.string.slab_moment_my), if (res.longAsMinGoverns) stringResource(R.string.slab_asmin_governs) else if (res.momentY <= 0.0) "\u2014" else "${"%.1f".format(java.util.Locale.US, res.momentY)} kN.m")
                ResultItem(stringResource(R.string.slab_punching_label), if (res.punchingSafe) stringResource(R.string.slab_punching_safe) else stringResource(R.string.slab_punching_unsafe))
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ResultItem(stringResource(R.string.slab_concrete_volume), "${"%.3f".format(java.util.Locale.US, res.concreteVolume)} m³")
                ResultItem(stringResource(R.string.slab_steel_weight), "${"%.1f".format(java.util.Locale.US, res.steelWeight)} kg")
            }
            if (res.type == CalculatorEngine.SlabType.WAFFLE)
                SteelBasisNote(SlabSteelBasis.NOTE_NONE, R.string.slab_steel_basis_none)
            else
                SteelBasisNote(SlabSteelBasis.NOTE, R.string.slab_steel_basis)

            // Cost is the user's own number (their unit prices x the quantities above). Without both prices the design is unpriced.
            ResultItem(stringResource(R.string.slab_cost_label), if (res.unitPriceConcrete != null && res.unitPriceSteel != null) "${"%,.2f".format(java.util.Locale.US, res.cost)}" else stringResource(R.string.slab_cost_enter_prices))

            if (res.trimmerReinforcement.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                AppText(stringResource(R.string.slab_opening_support), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                AppText(res.trimmerReinforcement, fontWeight = FontWeight.Bold)
            }
            
            if (res.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) {
                Spacer(Modifier.height(8.dp))
                AppText(stringResource(R.string.slab_rib_reinforcement), style = MaterialTheme.typography.labelMedium)
                AppText(stringResource(R.string.slab_per_rib, "\u2066${res.reinforcementMain.numBars} Ø ${res.reinforcementMain.diameter}\u2069"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            } else {
                Spacer(Modifier.height(8.dp))
                AppText(stringResource(R.string.slab_main_steel_lx), style = MaterialTheme.typography.labelMedium)
                AppText(res.reinforcementMain.barString, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                
                AppText(stringResource(R.string.slab_secondary_steel_ly), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                AppText(res.reinforcementSecondary.barString, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ResultItem(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Column {
        AppText(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppText(value, fontWeight = FontWeight.Bold)
    }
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
private fun FormulaItem(formula: String) {
    AppText(
        text = formula,
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.secondary
    )
}

/**
 * A waffle the engine refused has no designed member, so there is no sheet to draw. The engine's own reason stands
 * where the drawing was, so the page says why instead of showing a frame around a slab nobody designed.
 */
@Composable
private fun WaffleRefusalNote(warnings: List<String>) {
    val reason = warnings.firstOrNull { it.startsWith("Not designed: ") }
        ?: warnings.firstOrNull()
        ?: ""
    Box(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        AppText(text = reason, color = Color(0xFFF57C00))
    }
}
