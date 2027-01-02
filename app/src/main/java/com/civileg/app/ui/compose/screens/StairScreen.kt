package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.compose.components.SafetyChecksCard
import com.civileg.app.ui.compose.components.cardRow
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.responsive.dimens

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.LandingSpanDirection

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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.calculations.utils.StairFlightGeometry
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine.StairType
import com.civileg.app.viewmodel.StairViewModel
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.StairSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.ProfessionalStairDrawing
import com.civileg.app.ui.compose.components.drawings.stairDrawingSummary
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.*
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.EngineNotesCard
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.domain.validation.CrossRule
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FieldSpec
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.validation.FormErrorSummary
import com.civileg.app.ui.compose.validation.FormScrollFailures
import com.civileg.app.ui.compose.validation.ValidatedNumberField
import com.civileg.app.ui.compose.validation.rememberFormValidationState
import com.civileg.app.ui.compose.validation.scrollItemToCenter
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StairScreen(
    viewModel: StairViewModel = hiltViewModel(),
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
    val vmError by viewModel.error.observeAsState()
    val projects by projectViewModel.allProjects.observeAsState(emptyList())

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
    // Export a drawing sheet, not a screenshot-shaped phone canvas.
    val drawingSheetHeightPx = (screenWidthPx * 1.05f).toInt()

    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val defaultStairName = stringResource(R.string.stair_default_name)
    var designName by remember { mutableStateOf(defaultStairName) }
    
    var selectedType by remember { mutableStateOf(CalculatorEngine.StairType.SINGLE_FLIGHT) }
    var span by remember { mutableStateOf("4.0") }
    var riser by remember { mutableStateOf("150") }
    var tread by remember { mutableStateOf("300") }
    var stairWidth by remember { mutableStateOf("1200") }
    var liveLoad by remember { mutableStateOf("4.0") }
    var deadLoad by remember { mutableStateOf("5.0") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var supportCondition by remember { mutableStateOf(StairSupportCondition.UNSPECIFIED) }
    var landingDeclared by remember { mutableStateOf(false) }
    var landingLength by remember { mutableStateOf("") }
    var landingWidth by remember { mutableStateOf("") }
    var landingThickness by remember { mutableStateOf("") }
    // No default: a landing spans its short side or its long side, the two are different slabs,
    // and the page does not say which one the drawing has. Until it is chosen the landing is
    // named not designed on the result rather than designed on an assumed span.
    var landingSpanDirection by remember { mutableStateOf<LandingSpanDirection?>(null) }
    var manualSteel by remember { mutableStateOf(false) }
    var botDia by remember { mutableStateOf("") }
    var botSp by remember { mutableStateOf("") }
    var topDia by remember { mutableStateOf("") }
    var topSp by remember { mutableStateOf("") }
    var beamSupported by remember { mutableStateOf(false) }
    var beamW by remember { mutableStateOf("") }
    var beamH by remember { mutableStateOf("") }
    var beamCover by remember { mutableStateOf("") }
    var stirDia by remember { mutableStateOf("") }
    var stirSp by remember { mutableStateOf("") }
    var beamSpan by remember { mutableStateOf("") }
    var cageH by remember { mutableStateOf("") }
    var cageL by remember { mutableStateOf("") }
    var cageSp by remember { mutableStateOf("") }
    var cageDia by remember { mutableStateOf("") }
    var stepDia by remember { mutableStateOf("") }
    var stepSp by remember { mutableStateOf("") }
    var expandedType by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }

    // Shared field-anchored validation (see ui/compose/validation). No silent defaults.
    val form = rememberFormValidationState()
    val listState = rememberLazyListState()
    // The row that owns each field, by the row's own key. This was a map of item positions, and every conditional
    // block on the page was outside it: the support, landing, manual-steel, beam and cage fields all live in one item,
    // and the map sent the top bars and every beam field to the design-code row below them. A key cannot drift when a
    // row or a conditional block is added, because it names the row instead of counting to it.
    val fieldRowKey = mapOf(
        "span" to "stair_dimensions_row", "riser" to "stair_dimensions_row",
        "tread" to "stair_geometry", "deadLoad" to "stair_geometry",
        "liveLoad" to "stair_loads", "fcu" to "stair_loads",
        "fy" to "stair_materials", "stairWidth" to "stair_materials",
        // Each key names the row that carries that field and nothing else. These used to point at one container that
        // held every support, landing, steel, beam and cage field, so the page centred the container and left the
        // field itself wherever it fell inside it - 311dp down a 457dp block for the beam width.
        "landingLength" to "stair_landing", "landingWidth" to "stair_landing",
        "landingThickness" to "stair_landing",
        "botDia" to "stair_manual_steel", "botSp" to "stair_manual_steel",
        "topDia" to "stair_manual_steel", "topSp" to "stair_manual_steel",
        "beamW" to "stair_beam", "beamH" to "stair_beam",
        "beamCover" to "stair_beam", "stirDia" to "stair_beam",
        "stirSp" to "stair_beam", "beamSpan" to "stair_beam",
        "cageH" to "stair_cage", "cageL" to "stair_cage",
        "cageSp" to "stair_cage", "cageDia" to "stair_cage",
        "stepDia" to "stair_step", "stepSp" to "stair_step"
    )
    // Any input change makes the shown result stale: drop it and that field's old error.
    fun touch(id: String) {
        form.clear(id)
        viewModel.clearResult()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_stair_title), fontWeight = FontWeight.Bold) },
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
            // 8dp between items. The six field blocks that used to share one item keep the 8dp they had inside it;
            // every other gap on the page keeps its 16dp by the top padding on the item that follows it, so the page
            // looks exactly as it did before the blocks were split.
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "stair_header") { SectionHeader(stringResource(R.string.stair_dimensions), R.drawable.ic_stairs) }

            item(key = "stair_type") {
                ExposedDropdownMenuBox(
                    expanded = expandedType,
                    onExpandedChange = { expandedType = !expandedType },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    OutlinedTextField(
                        value = selectedType.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.stair_type_label)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedType) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedType, onDismissRequest = { expandedType = false }) {
                        CalculatorEngine.StairType.values().forEach { type ->
                            DropdownMenuItem(
                                text = { AppText(type.displayName) },
                                onClick = {
                                    if (selectedType != type) viewModel.clearResult()
                                    selectedType = type
                                    // A step model has no support condition to declare: keep the
                                    // declaration only where a model reads it.
                                    if (type == CalculatorEngine.StairType.CANTILEVER ||
                                        type == CalculatorEngine.StairType.SPIRAL) {
                                        supportCondition = StairSupportCondition.UNSPECIFIED
                                    }
                                    // The landing dimensions are read by the double-flight landing
                                    // design only: a declaration made under another type must not be
                                    // inherited by a double flight later.
                                    if (type != CalculatorEngine.StairType.DOUBLE_FLIGHT) {
                                        landingDeclared = false
                                        landingSpanDirection = null
                                    }
                                    expandedType = false
                                }
                            )
                        }
                    }
                }
            }

            item(key = "stair_dimensions_row") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ValidatedNumberField(form, "span", span, stringResource(R.string.stair_horizontal_length), { span = it; touch("span") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "riser", riser, stringResource(R.string.stair_riser), { riser = it; touch("riser") }, Modifier.weight(1f))
                }
            }

            item(key = "stair_geometry") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ValidatedNumberField(form, "tread", tread, stringResource(R.string.stair_tread_mm), { tread = it; touch("tread") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "deadLoad", deadLoad, stringResource(R.string.stair_dead_load_kn_m2), { deadLoad = it; touch("deadLoad") }, Modifier.weight(1f))
                }
            }

            item(key = "stair_loads") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ValidatedNumberField(form, "liveLoad", liveLoad, stringResource(R.string.stair_live_load_kn_m2), { liveLoad = it; touch("liveLoad") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "fcu", fcu, stringResource(R.string.stair_fcu_mpa), { fcu = it; touch("fcu") }, Modifier.weight(1f))
                }
            }

            item(key = "stair_materials") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("row_stair_materials").padding(top = 8.dp)) {
                    ValidatedNumberField(form, "fy", fy, stringResource(R.string.stair_fy_mpa), { fy = it; touch("fy") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "stairWidth", stairWidth, stringResource(R.string.st_width), { stairWidth = it; touch("stairWidth") }, Modifier.weight(1f))
                }
            }

            item(key = "stair_support") {
                Column(Modifier.testTag("row_stair_support").padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val stepModel = selectedType == CalculatorEngine.StairType.CANTILEVER ||
                        selectedType == CalculatorEngine.StairType.SPIRAL
                    if (stepModel) {
                        // The step models do not read a support condition. Offering the chips would
                        // collect a declaration no analysis uses, and the results page would print it
                        // beside a cantilever design as if it were the design basis.
                        AppText(stringResource(R.string.st_sup_no_condition))
                    } else {
                        AppText(stringResource(R.string.st_support_cond))
                        StairSupportCondition.values().forEach { condition ->
                            FilterChip(
                                selected = supportCondition == condition,
                                onClick = { supportCondition = condition; viewModel.clearResult() },
                                label = { AppText(when (condition) {
                                    StairSupportCondition.UNSPECIFIED -> stringResource(R.string.st_sup_unspec)
                                    StairSupportCondition.SIMPLY_SUPPORTED -> stringResource(R.string.st_sup_simple)
                                    StairSupportCondition.CONTINUOUS_OVER_LANDING -> stringResource(R.string.st_sup_cont)
                                }) }
                            )
                        }
                    }
                }
            }

            if (selectedType == CalculatorEngine.StairType.DOUBLE_FLIGHT) {
                item(key = "stair_landing") {
                    Column(Modifier.testTag("row_stair_landing"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Only the double flight designs a landing slab from these numbers. Offered for
                        // every type, they were collected and discarded on the others, and a set entered
                        // under another type was read by a later double flight.
                        Row(
                            modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = landingDeclared, role = Role.Checkbox, onValueChange = {
                                landingDeclared = it
                                if (!it) landingSpanDirection = null
                                viewModel.clearResult()
                            }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = landingDeclared, onCheckedChange = null)
                            AppText(stringResource(R.string.st_declare_landing))
                        }
                        if (landingDeclared) {
                            ValidatedNumberField(form, "landingLength", landingLength, stringResource(R.string.st_landing_len), { landingLength = it; touch("landingLength") })
                            ValidatedNumberField(form, "landingWidth", landingWidth, stringResource(R.string.st_landing_w), { landingWidth = it; touch("landingWidth") })
                            ValidatedNumberField(form, "landingThickness", landingThickness, stringResource(R.string.st_landing_t), { landingThickness = it; touch("landingThickness") })
                            // The side the landing spans on. Two chips, neither selected to begin with:
                            // the span decides the landing's steel, so the page must not assume it.
                            AppText(stringResource(R.string.st_landing_span))
                            LandingSpanDirection.values().forEach { direction ->
                                FilterChip(
                                    selected = landingSpanDirection == direction,
                                    onClick = { landingSpanDirection = direction; viewModel.clearResult() },
                                    label = { AppText(stringResource(when (direction) {
                                        LandingSpanDirection.SHORT_SIDE -> R.string.st_landing_span_short
                                        LandingSpanDirection.LONG_SIDE -> R.string.st_landing_span_long
                                    })) }
                                )
                            }
                        }
                    }
                }
            }

            if (selectedCode == DesignCode.ECP) {
                item(key = "stair_manual_steel") {
                    Column(Modifier.testTag("row_stair_manual_steel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Entered bars are applied on the ECP lane only: the ACI and SBC lanes refuse the
                        // whole run when bars are entered, so offering the block there walked a user into
                        // a refusal for a design the page could have run on its own bars.
                        Row(
                            modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = manualSteel, role = Role.Checkbox, onValueChange = { manualSteel = it; viewModel.clearResult() }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = manualSteel, onCheckedChange = null)
                            AppText(stringResource(if (manualSteel) R.string.st_steel_manual else R.string.st_steel_auto))
                        }
                        if (manualSteel) {
                            ValidatedNumberField(form, "botDia", botDia, stringResource(R.string.st_bot_dia), { botDia = it; touch("botDia") })
                            ValidatedNumberField(form, "botSp", botSp, stringResource(R.string.st_bot_sp), { botSp = it; touch("botSp") })
                            ValidatedNumberField(form, "topDia", topDia, stringResource(R.string.st_top_dia), { topDia = it; touch("topDia") })
                            ValidatedNumberField(form, "topSp", topSp, stringResource(R.string.st_top_sp), { topSp = it; touch("topSp") })
                        }
                    }
                }
            }

            item(key = "stair_beam") {
                Column(Modifier.testTag("row_stair_beam"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.minimumInteractiveComponentSize().toggleable(value = beamSupported, role = Role.Checkbox, onValueChange = { beamSupported = it; viewModel.clearResult() }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = beamSupported, onCheckedChange = null)
                        AppText(stringResource(R.string.st_beam_supported))
                    }
                    if (beamSupported) {
                        ValidatedNumberField(form, "beamW", beamW, stringResource(R.string.st_beam_w), { beamW = it; touch("beamW") })
                        ValidatedNumberField(form, "beamH", beamH, stringResource(R.string.st_beam_h), { beamH = it; touch("beamH") })
                        ValidatedNumberField(form, "beamCover", beamCover, stringResource(R.string.st_beam_cover), { beamCover = it; touch("beamCover") })
                        ValidatedNumberField(form, "stirDia", stirDia, stringResource(R.string.st_beam_stir_dia), { stirDia = it; touch("stirDia") })
                        ValidatedNumberField(form, "stirSp", stirSp, stringResource(R.string.st_beam_stir_sp), { stirSp = it; touch("stirSp") })
                        ValidatedNumberField(form, "beamSpan", beamSpan, stringResource(R.string.st_beam_span), { beamSpan = it; touch("beamSpan") })
                    }
                }
            }

            item(key = "stair_cage") {
                Column(Modifier.testTag("row_stair_cage"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Optional stirrup-cage detail: blank = default size, spacing not defined. 
                    ValidatedNumberField(form, "cageH", cageH, stringResource(R.string.st_cage_h), { cageH = it; touch("cageH") })
                    ValidatedNumberField(form, "cageL", cageL, stringResource(R.string.st_cage_len), { cageL = it; touch("cageL") })
                    ValidatedNumberField(form, "cageSp", cageSp, stringResource(R.string.st_cage_sp), { cageSp = it; touch("cageSp") })
                    ValidatedNumberField(form, "cageDia", cageDia, stringResource(R.string.st_cage_dia), { cageDia = it; touch("cageDia") })
                }
            }

            item(key = "stair_step") {
                Column(Modifier.testTag("row_stair_step"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ValidatedNumberField(form, "stepDia", stepDia, stringResource(R.string.st_step_dia), { stepDia = it; touch("stepDia") })
                    ValidatedNumberField(form, "stepSp", stepSp, stringResource(R.string.st_step_sp), { stepSp = it; touch("stepSp") })
                }
            }

            item(key = "stair_code") {
                DesignCodeSelectorRow(
                    modifier = Modifier.testTag("row_stair_code").padding(top = 8.dp),
                    selectedCode = selectedCode,
                    onCodeSelected = {
                        if (selectedCode != it) viewModel.clearResult()
                        // Entered bars are applied on the ECP lane only; on another code they would
                        // refuse the whole run, so the block is cleared with the lane.
                        if (it != DesignCode.ECP) manualSteel = false
                        selectedCode = it
                    }
                )
            }

            item {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FormErrorSummary(form)
                AppButton(
                    label = stringResource(R.string.stair_design_now),
                    onClick = {
                        viewModel.clearResult() // never leave a stale result on screen
                        // The landing dimensions belong to the double-flight landing design; no other
                        // type reads them, so they are neither validated nor passed on another type.
                        val useLanding = landingDeclared && selectedType == CalculatorEngine.StairType.DOUBLE_FLIGHT
                        val useManualSteel = manualSteel && selectedCode == DesignCode.ECP
                        // Physical input checks only. Unverified legacy UI cutoffs are not code limits.
                        val checked = FormValidator.validate(
                            listOf(
                                FieldSpec("span", span, FieldKind.POSITIVE),
                                FieldSpec("riser", riser, FieldKind.POSITIVE),
                                FieldSpec("tread", tread, FieldKind.POSITIVE),
                                FieldSpec("deadLoad", deadLoad, FieldKind.NON_NEGATIVE),
                                FieldSpec("liveLoad", liveLoad, FieldKind.NON_NEGATIVE),
                                FieldSpec("fcu", fcu, FieldKind.POSITIVE),
                                FieldSpec("fy", fy, FieldKind.POSITIVE),
                                FieldSpec("stairWidth", stairWidth, FieldKind.POSITIVE)
                            ) + (if (useLanding) listOf(
                                FieldSpec("landingLength", landingLength, FieldKind.POSITIVE),
                                FieldSpec("landingWidth", landingWidth, FieldKind.POSITIVE),
                                FieldSpec("landingThickness", landingThickness, FieldKind.POSITIVE)
                            ) else emptyList()) + (if (useManualSteel) listOf(
                                FieldSpec("botDia", botDia, FieldKind.POSITIVE),
                                FieldSpec("botSp", botSp, FieldKind.POSITIVE),
                                FieldSpec("topDia", topDia, FieldKind.POSITIVE),
                                FieldSpec("topSp", topSp, FieldKind.POSITIVE)
                            ) else emptyList()) + (if (beamSupported) listOf(
                                FieldSpec("beamW", beamW, FieldKind.POSITIVE),
                                FieldSpec("beamH", beamH, FieldKind.POSITIVE),
                                FieldSpec("beamCover", beamCover, FieldKind.POSITIVE),
                                FieldSpec("stirDia", stirDia, FieldKind.POSITIVE),
                                FieldSpec("stirSp", stirSp, FieldKind.POSITIVE),
                                FieldSpec("beamSpan", beamSpan, FieldKind.POSITIVE)
                            ) else emptyList()) + listOfNotNull(
                                if (cageH.isNotBlank()) FieldSpec("cageH", cageH, FieldKind.POSITIVE) else null,
                                if (cageL.isNotBlank()) FieldSpec("cageL", cageL, FieldKind.POSITIVE) else null,
                                if (cageSp.isNotBlank()) FieldSpec("cageSp", cageSp, FieldKind.POSITIVE) else null,
                                if (cageDia.isNotBlank()) FieldSpec("cageDia", cageDia, FieldKind.POSITIVE) else null,
                                if (stepDia.isNotBlank()) FieldSpec("stepDia", stepDia, FieldKind.POSITIVE) else null,
                                if (stepSp.isNotBlank()) FieldSpec("stepSp", stepSp, FieldKind.POSITIVE) else null
                            ),
                            crossRules = if (beamSupported) listOf(
                                CrossRule("beamCover", setOf("beamCover", "beamW", "beamH"), "beamCoverTooLarge") { v ->
                                    2.0 * v.getValue("beamCover") < minOf(v.getValue("beamW"), v.getValue("beamH"))
                                },
                                CrossRule("stirSp", setOf("stirSp", "stirDia"), "stirSpacingTooSmall") { v ->
                                    v.getValue("stirSp") > v.getValue("stirDia")
                                }
                            ) else emptyList()
                        )
                        form.apply(checked)
                        if (!checked.isValid) {
                            scope.launch {
                                form.focusFirstInvalid(checked) { id ->
                                    val rowKey = fieldRowKey[id]
                                    // Every validated field on this page has a row. A missing key means the map and the
                                    // page have drifted apart again, and it must not be silent: from the outside that
                                    // looks exactly like a scroll that ran and landed nowhere.
                                    if (rowKey == null) FormScrollFailures.record(id, "no row key for field '$id'")
                                    else listState.scrollItemToCenter(rowKey, fieldId = id)
                                }
                            }
                            return@AppButton
                        }
                        viewModel.calculateStairPro(
                            type = selectedType,
                            span = checked.value("span"),
                            riser = checked.value("riser"),
                            tread = checked.value("tread"),
                            deadLoad = checked.value("deadLoad"),
                            liveLoad = checked.value("liveLoad"),
                            fcu = checked.value("fcu"),
                            fy = checked.value("fy"),
                            code = selectedCode,
                            stairWidthMm = checked.value("stairWidth"),
                            supportCondition = supportCondition,
                            landingLengthMm = if (useLanding) checked.value("landingLength") else null,
                            landingWidthMm = if (useLanding) checked.value("landingWidth") else null,
                            landingThicknessMm = if (useLanding) checked.value("landingThickness") else null,
                            landingSpanDirection = if (useLanding) landingSpanDirection else null,
                            manualMainDia = if (useManualSteel) checked.value("botDia").toInt() else null,
                            manualMainSpacing = if (useManualSteel) checked.value("botSp") else null,
                            manualTopDia = if (useManualSteel) checked.value("topDia").toInt() else null,
                            manualTopSpacing = if (useManualSteel) checked.value("topSp") else null,
                            beam = if (beamSupported) com.civileg.app.utils.ElementDxfDrawings.StairBeam(
                                widthMm = checked.value("beamW"), depthMm = checked.value("beamH"), coverMm = checked.value("beamCover"),
                                stirrupDiaMm = checked.value("stirDia"), stirrupSpacingMm = checked.value("stirSp"),
                                spanMm = checked.value("beamSpan") * 1000.0
                            ) else null,
                            cageHeightMm = if (cageH.isNotBlank()) checked.value("cageH") else null,
                            cageLengthMm = if (cageL.isNotBlank()) checked.value("cageL") else null,
                            cageSpacingMm = if (cageSp.isNotBlank()) checked.value("cageSp") else null,
                            cageDiaMm = if (cageDia.isNotBlank()) checked.value("cageDia") else null,
                            stepBarDiaMm = if (stepDia.isNotBlank()) checked.value("stepDia") else null,
                            stepBarSpacingMm = if (stepSp.isNotBlank()) checked.value("stepSp") else null
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    icon = Icons.Default.Calculate
                )
                }
            }

            result?.let { res ->
                if (res.calculationFailed) {
                    item { SectionHeader(stringResource(R.string.stair_results), R.drawable.ic_calculator) }
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                val failedTitle = stringResource(R.string.st_calc_failed)
                                AppText(failedTitle)
                                // A refusal carries its own reason; the catch-all only repeats the title.
                                res.suggestions.firstOrNull { it.isNotBlank() && !it.startsWith("Calculation failed") }
                                    ?.let { AppText(it) }
                            }
                        }
                    }
                    return@let
                }
                val designUsable = com.civileg.app.utils.StairResultGate.isDesignUsable(res)
                // One schedule, one number: the rows the sheet prints, summed once here, are what the summary
                // row and the BOQ both bill, so the two cannot disagree about the total. A refused case has no
                // rows and no number.
                val stairSchedule: Result<List<com.civileg.app.domain.calculations.utils.BbsEntry>> = if (designUsable) runCatching {
                    BbsGenerator.generateStairBbs(
                        mark = "ST1",
                        result = res,
                        stairWidthMm = res.stairWidthMm,
                        stepBarDiaMm = stepDia.toDoubleOrNull() ?: 0.0,
                        stepBarSpacingMm = stepSp.toDoubleOrNull() ?: 0.0,
                        cageDiaMm = cageDia.toDoubleOrNull() ?: 0.0,
                        cageSpacingMm = cageSp.toDoubleOrNull() ?: 0.0,
                        cageHeightMm = cageH.toDoubleOrNull() ?: 0.0,
                        cageLengthMm = cageL.toDoubleOrNull() ?: 0.0
                    )
                } else Result.success(emptyList())
                val stairScheduleRows = stairSchedule.getOrNull().orEmpty()
                val stairScheduledKg = stairScheduleRows.sumOf { it.totalWeightKg }
                item { SectionHeader(stringResource(R.string.stair_results), R.drawable.ic_calculator) }
                item {
                    val stairNotes = ValidationNotes.of(validationReport)
                    if (!stairNotes.isEmpty) ValidationWarningsCard(stairNotes)
                }

                // The notes the engine wrote about this design. StairResult carries them as qualificationNotes - the
                // engine's own codeNotes are copied into that field by CalculatorEngine, with the edition-specific
                // citations filtered out and replaced by one line saying so. The page read neither name before this,
                // and the notes reached only the exported sheet.
                //
                // Taken into a local first: `result` is a delegated property, and Kotlin will not smart-cast one, so a
                // null check on it does not make the member below readable.
                val stairEngineNotes = result?.qualificationNotes.orEmpty()
                if (stairEngineNotes.isNotEmpty()) {
                    item { EngineNotesCard(stairEngineNotes) }
                }


                if (!designUsable) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.1f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                // The engine's own reason for the case-model row, not a standing line:
                                // a refused declared continuity names the model that is missing, and a
                                // stair type the lane does not carry names the type.
                                val noDesignReason = res.safetyChecks
                                    .firstOrNull { it.notAssessed && it.name.contains("Case model support") }
                                    ?.reason?.takeIf { it.isNotBlank() }
                                AppText(noDesignReason ?: stringResource(R.string.st_no_model))
                                Spacer(Modifier.height(12.dp))
                                // The one thing a refusal can hand over: a page saying what was entered and what
                                // stopped the run. It is gated the other way to the design exports, so it cannot
                                // stand in for a design sheet.
                                AppButton(
                                    label = stringResource(R.string.st_refusal_record),
                                    onClick = { viewModel.exportRefusalRecord(context) { } },
                                    // The page swaps its design exports for this one when the run is refused, so the
                                    // artifact case cannot ask for pdf_report here: this control is the refusal's own
                                    // export, and it carries a handle the page owns.
                                    // On the Button, not on the modifier: AppButton's modifier lands on the
                                    // BoxWithConstraints around the button, so a tag there matches a node with no click
                                    // action - which is why the artifact case reported this control as "not a control
                                    // on this page" while the page was drawing it.
                                    testTag = "stair_refusal_record",
                                    enabled = !isExporting,
                                    loading = isExporting,
                                    icon = Icons.Default.PictureAsPdf
                                )
                            }
                        }
                    }
                }
                
                if (designUsable) {
                item {
                    // One measured flexure-row ratio (unclamped) or none. Never an approved/ideal reading while acceptance is incomplete.
                    val cardState = com.civileg.app.domain.calculations.base.flexureCardState(res.flexureRatio, res.codeAcceptanceComplete)
                    // No card when there is no measured ratio: the only content would be a statement that
                    // there is none, so the card is not drawn.
                    if (cardState == com.civileg.app.domain.calculations.base.FlexureCardState.UNAVAILABLE) return@item
                    val ecoColor = when (cardState) {
                        com.civileg.app.domain.calculations.base.FlexureCardState.EXCEEDS_LIMIT -> Color.Red
                        com.civileg.app.domain.calculations.base.FlexureCardState.PRELIMINARY -> MaterialTheme.colorScheme.onSurfaceVariant
                        com.civileg.app.domain.calculations.base.FlexureCardState.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> Color(0xFF4CAF50)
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
                                            when (cardState) {
                                                com.civileg.app.domain.calculations.base.FlexureCardState.EXCEEDS_LIMIT -> Icons.Default.Dangerous
                                                com.civileg.app.domain.calculations.base.FlexureCardState.WITHIN_LIMIT -> Icons.Default.Verified
                                                else -> Icons.Default.Warning
                                            },
                                            contentDescription = null,
                                            tint = ecoColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            when (cardState) {
                                                com.civileg.app.domain.calculations.base.FlexureCardState.EXCEEDS_LIMIT -> stringResource(R.string.st_flex_exceeds)
                                                com.civileg.app.domain.calculations.base.FlexureCardState.PRELIMINARY -> stringResource(R.string.chk_st_flexure)
                                                else -> stringResource(R.string.st_flex_within)
                                            },
                                            fontWeight = FontWeight.Bold,
                                            color = ecoColor
                                        )
                                    }
                                    AppText(
                                        stringResource(R.string.st_flex_basis_single, res.flexureRatioBasis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box(contentAlignment = Alignment.Center) {
                                    val animatedRatio by animateFloatAsState(
                                        targetValue = (res.flexureRatio ?: 0.0).coerceIn(0.0, 1.0).toFloat(),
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
                                        res.flexureRatio?.let { "${com.civileg.app.utils.DesignNumberFormat.percent(it)}" } ?: "n/a",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
                }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.1f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            // Printed for every result, UNSPECIFIED included: the row used to be
                            // suppressed in exactly the case where the engine applied a fallback, which
                            // is the case a reader has to see the declared support for. A step model
                            // reads no support condition, so a declaration restored with an older design
                            // is printed with that qualifier instead of as a design basis.
                            val declaredSupport = stringResource(when (res.supportCondition) {
                                StairSupportCondition.UNSPECIFIED -> R.string.st_sup_unspec
                                StairSupportCondition.SIMPLY_SUPPORTED -> R.string.st_sup_simple
                                StairSupportCondition.CONTINUOUS_OVER_LANDING -> R.string.st_sup_cont
                            })
                            val stepModelResult = res.type == CalculatorEngine.StairType.CANTILEVER ||
                                res.type == CalculatorEngine.StairType.SPIRAL
                            ResultRow(
                                stringResource(R.string.st_support_cond),
                                // The qualifier belongs only to a design the step model did produce. A
                                // declaration on a step model is refused by the engine, and the refusal row
                                // carries the reason; printing it as "not used" would read as a basis.
                                if (stepModelResult && designUsable) declaredSupport + " " + stringResource(R.string.st_sup_not_used)
                                else declaredSupport
                            )
                            if (designUsable) {
                            ResultRow(stringResource(R.string.stair_slab_thickness), "${res.thickness.toInt()} mm")
                            ResultRow(stringResource(R.string.stair_main_reinforcement), res.reinforcement.barString)
                            ResultRow(stringResource(R.string.stair_distribution_reinforcement), res.distributionReinforcement.barString)
                            ResultRow("Mu", "${"%.1f".format(res.mu)} kN.m")
                            ResultRow(stringResource(R.string.st_conc_vol), "${"%.3f".format(res.concreteVolume)} m³")
                            // The row bills what the schedule below prints. Only a withheld schedule falls back
                            // to the net flight figure, and then the row says so in its own label.
                            ResultRow(
                                stringResource(if (stairScheduledKg > 0.0) R.string.st_sched_steel else R.string.st_net_steel),
                                "${"%.1f".format(if (stairScheduledKg > 0.0) stairScheduledKg else res.steelWeight)} kg"
                            )
                            // Whichever number the row above printed, the basis travels with it. The net fallback is a
                            // partial quantity - net flight bars only - so it carries its own sentence, the same one the
                            // PDF prints, rather than the label alone.
                            if (stairScheduledKg > 0.0) SteelBasisNote(StairSteelBasis.NOTE, R.string.stair_steel_basis)
                            else SteelBasisNote(StairSteelBasis.NET_NOTE, R.string.stair_steel_net_basis)
                            if (res.cost > 0.0) ResultRow(stringResource(R.string.st_partial_cost), "${"%.2f".format(res.cost)}")
                            }
                        }
                    }
                }

                if (designUsable) {
                if (res.calculationSteps.isNotEmpty()) {
                    item {
                        if (com.civileg.app.ui.compose.components.common.isArabicUi()) StairStepsArabic(res)
                        else CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.st_calc_steps))
                    }

                    val bbsEntries = stairScheduleRows

                    val boqRows = runCatching {
                        BoqEstimator.stairRows(
                            res,
                            (res.stairWidthMm) / 1000.0,
                            "ST1",
                            scheduleSteelKg = bbsEntries.sumOf { it.totalWeightKg }
                        )
                    }.getOrDefault(emptyList())
                    if (boqRows.isNotEmpty()) {
                        if (res.analysisStatus != com.civileg.app.domain.calculations.base.StairAnalysisStatus.UNSUPPORTED_CASE) item { BoqTableCard(boqRows, title = stringResource(R.string.st_boq_title)) }
                    }
                }

                if (res.safetyChecks.isNotEmpty()) {
                    item {
                        SafetyChecksCard(
                            title = stringResource(R.string.st_safety_checks),
                            // Every check the engine produced, in its order, and the row name is the display name so a non-code row
                            // carries its "Assumption/model flag" or "Geometry limit" kind. The case-model row is the one that matters:
                            // on a stair type with no implemented model the engine refuses, and this card is where that refusal is read.
                            // The card is read in Arabic, so the two English lines it carries are worded here: the row
                            // name (with the kind prefix the card puts in front of it) and, on a check that did not run,
                            // the reason. A row that ran carries numbers and needs no wording.
                            rows = res.safetyChecks.map { check ->
                                val row = check.cardRow()
                                if (!com.civileg.app.ui.compose.components.common.isArabicUi()) row
                                else row.copy(
                                    name = com.civileg.app.domain.calculations.base.StairNoteArabic.checkName(row.name),
                                    detail = if (row.state == com.civileg.app.ui.compose.components.CheckRowState.DID_NOT_RUN)
                                        com.civileg.app.domain.calculations.base.StairNoteArabic.reason(row.detail) else row.detail
                                )
                            }
                        )
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            onClick = {
                                // A failed calculation has no sheet to capture: refuse before the bitmap is taken,
                                // not after, so a reader added later cannot pick up a drawing that does not exist.
                                if (res.calculationFailed) return@AppButton
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { /* Handle complete */ }
                                }
                            },
                            // A handle the page owns, so the artifact case never has to find this button by its text:
                            // the text matcher matched the label node inside the button, and scrolling to that node
                            // timed out at the case's report step on base and head alike.
                            modifier = Modifier.weight(1f),
                            testTag = "stair_pdf_report",
                            enabled = !isExporting && com.civileg.app.utils.StairResultGate.isDesignUsable(res),
                            loading = isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )

                        AppButton(
                            label = stringResource(R.string.save),
                            onClick = { showSaveDialog = true },
                            enabled = com.civileg.app.utils.StairResultGate.isDesignUsable(res),
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Save,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                        )
                    }
                }

                // The formulas trace is English only; the Arabic steps card above replaces it in the Arabic UI.
                item {
                    if (!com.civileg.app.ui.compose.components.common.isArabicUi()) {
                        AppText(stringResource(R.string.stair_equations_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        StairFormulasCard(res)
                    }
                }

                item {
                    var selectedViewMode by remember { mutableStateOf(0) }
                    val configuration = LocalConfiguration.current
                    val screenW = configuration.screenWidthDp.dp
                    val wRatio = screenW.value / 360f
                    val drawingHeight = when (selectedViewMode) {
                        1 -> (310 * wRatio).toInt().coerceIn(250, 650)
                        2 -> (350 * wRatio).toInt().coerceIn(280, 650)
                        3 -> (400 * wRatio).toInt().coerceIn(250, 550)
                        else -> (380 * wRatio).toInt().coerceIn(340, 850)
                    }
                    val fittedHeight = androidx.compose.runtime.remember(res, screenW) {
                        viewModel.buildDxfDrawing()?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, screenW.value - 32f, 1000) }
                    }
                    InteractiveDrawingScreen(
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.stair_drawing_title),
                        subtitle = stringResource(R.string.stair_drawing_subtitle),
                        drawingHeightDp = fittedHeight ?: drawingHeight,
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.view_elevation), stringResource(R.string.view_section), stringResource(R.string.view_reinforcement)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingContent = {
                            // The sheet is the same drawing the PDF and the DXF export use.
                            val stairSheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing() }
                            if (stairSheet != null) {
                                com.civileg.app.ui.compose.components.drawings.DxfSheetView(
                                    stairSheet, Modifier.fillMaxSize()
                                )
                            } else {
                            val geometry = StairFlightGeometry.from(res.span, res.riser, res.tread)
                            val codeAwareCover = when (res.code) {
                                DesignCode.ACI -> 38.0
                                DesignCode.SBC -> 40.0
                                else -> 25.0
                            }
                            val landingLen = res.landingLengthMm ?: 0.0
                            if (res.type != CalculatorEngine.StairType.CANTILEVER && res.type != CalculatorEngine.StairType.SPIRAL) ProfessionalStairDrawing(
                                stairWidth = res.stairWidthMm,
                                totalHeight = geometry.riseMm,
                                totalLength = geometry.runMm,
                                riserHeight = res.riser,
                                treadWidth = res.tread,
                                slabThickness = res.thickness,
                                landingLength = landingLen,
                                landingThickness = res.landingThicknessMm ?: 0.0,
                                mainRebarDia = res.reinforcement.diameter.toDouble(),
                                mainRebarSpacing = res.reinforcement.spacing,
                                topRebarDia = stairBarOf(res.flightTopRebar).first,
                                topRebarSpacing = stairBarOf(res.flightTopRebar).second,
                        distributionDia = res.distributionReinforcement.diameter.toDouble(),
                                distributionSpacing = res.distributionReinforcement.spacing,
                                cover = codeAwareCover,
                                stairType = res.type.displayName,
                                viewMode = selectedViewMode,
                                quantityReview = res.quantityReview,
                                documentaryBasisLabel = res.documentaryBasisLabel,
                                designCode = res.code,
                                resultSummary = stairDrawingSummary(res),
                                modifier = Modifier.fillMaxWidth()
                            )
                            }
                        }
                    )
                }
                // The schedule comes after the drawing: plan, then section, then the bar shapes the drawing
                // carries, then the table those shapes are scheduled in. It sat above the drawing, so a reader
                // met the numbers before the sheet they are read against. Same rows, same table, same guard.
                if (stairScheduleRows.isNotEmpty() &&
                    res.analysisStatus != com.civileg.app.domain.calculations.base.StairAnalysisStatus.UNSUPPORTED_CASE) {
                    item { BbsTableCard(stairScheduleRows, title = stringResource(R.string.st_bbs_title)) }
                }
                }
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0). Never composed for a case with no design:
        // a cantilever result has slab thickness 0 and ProfessionalStairDrawing rejects it, which crashed the app.
        result?.takeIf { com.civileg.app.utils.StairResultGate.isDesignUsable(it) }?.let { res ->
            val geometry = StairFlightGeometry.from(res.span, res.riser, res.tread)
            val codeAwareCover = when (res.code) {
                DesignCode.ACI -> 38.0
                DesignCode.SBC -> 40.0
                else -> 25.0
            }
            val landingLen = res.landingLengthMm ?: 0.0
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = drawingSheetHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    if (res.type != CalculatorEngine.StairType.CANTILEVER && res.type != CalculatorEngine.StairType.SPIRAL) ProfessionalStairDrawing(
                        stairWidth = res.stairWidthMm,
                        totalHeight = geometry.riseMm,
                        totalLength = geometry.runMm,
                        riserHeight = res.riser,
                        treadWidth = res.tread,
                        slabThickness = res.thickness,
                        landingLength = landingLen,
                        landingThickness = res.landingThicknessMm ?: 0.0,
                        mainRebarDia = res.reinforcement.diameter.toDouble(),
                        mainRebarSpacing = res.reinforcement.spacing,
                        topRebarDia = stairBarOf(res.flightTopRebar).first,
                        topRebarSpacing = stairBarOf(res.flightTopRebar).second,
                        distributionDia = res.distributionReinforcement.diameter.toDouble(),
                        distributionSpacing = res.distributionReinforcement.spacing,
                        cover = codeAwareCover,
                        stairType = res.type.displayName,
                        viewMode = 0,
                        quantityReview = res.quantityReview,
                                documentaryBasisLabel = res.documentaryBasisLabel,
                                designCode = res.code,
                                resultSummary = stairDrawingSummary(res),
                        modifier = Modifier.fillMaxWidth()
                    )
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
                        label = { AppText(stringResource(R.string.stair_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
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
                    // The only way to keep the saved stair and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second stair is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveStairAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveStair(pId, designName, it) }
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
private fun StairReinforcementDrawing(res: CalculatorEngine.StairResult, modifier: Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(12.dp)
        ) {
            // ===== DATA EXTRACTION FROM RESULT =====
            val totalSpanMM = res.span.toFloat() * 1000f
            val riserMM = res.riser.toFloat()
            val treadMM = res.tread.toFloat()
            val thicknessMM = res.thickness.toFloat()
            val numSteps = (totalSpanMM / treadMM).toInt().coerceIn(1, 30)
            val totalHeightMM = numSteps * riserMM
            val coverMM = 25f

            // ===== LAYOUT & SCALING =====
            val border = 2.5f
            val marginL = 55f
            val marginR = 50f
            val marginT = 45f
            val marginB = 55f
            val drawW = size.width - marginL - marginR - border * 2
            val drawH = size.height - marginT - marginB - border * 2
            if (drawW <= 0f || drawH <= 0f) return@Canvas

            val fitSpan = totalSpanMM
            val fitHeight = totalHeightMM + thicknessMM + 30f
            val scX = drawW / fitSpan
            val scY = drawH / fitHeight
            val sc = minOf(scX.toFloat(), scY) * 0.88f

            // Origin: bottom-left corner of stair (floor level, start of first riser)
            val ox = marginL + border + (drawW - totalSpanMM * sc) / 2f
            val oy = size.height - marginB - border - (drawH - (totalHeightMM + thicknessMM) * sc) / 2f
            // End point: top of last riser
            val ex = ox + numSteps * treadMM * sc
            val ey = oy - numSteps * riserMM * sc

            // ===== COLORS =====
            val concreteFill = Color(0xFFE6E6E6)
            val concreteStroke = Color(0xFF2C2C2C)
            val mainSteel = Color(0xFFC62828)
            val distSteel = Color(0xFF0D47A1)
            val dimClr = Color(0xFF4A4A4A)
            val borderClr = Color(0xFF1A1A1A)
            val supportClr = Color(0xFF444444)

            // ===== GEOMETRY HELPERS =====
            val slopeAngle = atan2(riserMM.toDouble(), treadMM.toDouble())
            val cosA = cos(slopeAngle).toFloat()
            val sinA = sin(slopeAngle).toFloat()
            // Perpendicular offset for slab thickness (below slope line, into the slab)
            val perpX = thicknessMM * sinA * sc
            val perpY = thicknessMM * cosA * sc
            // Cover offset (from slab soffit toward top surface, perpendicular to slope)
            val covX = coverMM * sinA * sc
            val covY = coverMM * cosA * sc

            // ===== 1. PROFESSIONAL BORDER =====
            drawRect(
                color = borderClr,
                topLeft = Offset(border / 2f, border / 2f),
                size = Size(size.width - border, size.height - border),
                style = Stroke(width = border)
            )
            // Inner border for double-line effect
            drawRect(
                color = borderClr.copy(alpha = 0.3f),
                topLeft = Offset(border + 2f, border + 2f),
                size = Size(size.width - border * 2 - 4f, size.height - border * 2 - 4f),
                style = Stroke(width = 0.5f)
            )

            // ===== 2. STAIR PROFILE (CONCRETE SECTION) =====
            val soffitStartX = ox + perpX
            val soffitStartY = oy + perpY
            val soffitEndX = ex + perpX
            val soffitEndY = ey + perpY

            val profilePath = Path()
            // Start at soffit bottom-left
            profilePath.moveTo(soffitStartX, soffitStartY)
            // Up to floor level at stair start
            profilePath.lineTo(ox, oy)
            // Draw each step: riser up, then tread across
            for (i in 0 until numSteps) {
                val stepX = ox + i * treadMM * sc
                val stepTopY = oy - (i + 1) * riserMM * sc
                val nextX = ox + (i + 1) * treadMM * sc
                // Riser (vertical up)
                profilePath.lineTo(stepX, stepTopY)
                // Tread (horizontal across)
                profilePath.lineTo(nextX, stepTopY)
            }
            // Down to soffit at top end
            profilePath.lineTo(soffitEndX, soffitEndY)
            // Soffit straight back to start
            profilePath.lineTo(soffitStartX, soffitStartY)
            profilePath.close()

            // Fill concrete section
            drawPath(profilePath, concreteFill)
            // Outline concrete section
            drawPath(profilePath, concreteStroke, style = Stroke(width = 2.2f))

            // ===== 3. STEP DIVISION LINES (risers for clarity) =====
            for (i in 0 until numSteps) {
                val x = ox + i * treadMM * sc
                val yBot = oy - i * riserMM * sc
                val yTop = oy - (i + 1) * riserMM * sc
                drawLine(concreteStroke, Offset(x, yBot), Offset(x, yTop), strokeWidth = 1.2f)
            }
            // Last vertical line at the top riser
            if (numSteps > 0) {
                val lastX = ox + numSteps * treadMM * sc
                val lastYTop = ey
                val lastYBot = oy - (numSteps - 1) * riserMM * sc
                drawLine(concreteStroke, Offset(lastX, lastYBot), Offset(lastX, lastYTop), strokeWidth = 1.2f)
            }

            // ===== 4. SOFFIT LINE EMPHASIS (waist slab bottom) =====
            drawLine(
                concreteStroke,
                Offset(soffitStartX, soffitStartY),
                Offset(soffitEndX, soffitEndY),
                strokeWidth = 2.5f
            )

            // ===== 5. SUPPORT CONDITIONS =====
            val supSize = 14f

            // --- Bottom support: pinned (triangle + hatching) ---
            val bsCx = ox
            val bsCy = oy
            drawLine(supportClr, Offset(bsCx, bsCy), Offset(bsCx - supSize, bsCy + supSize), 2f)
            drawLine(supportClr, Offset(bsCx - supSize, bsCy + supSize), Offset(bsCx + supSize, bsCy + supSize), 2f)
            drawLine(supportClr, Offset(bsCx + supSize, bsCy + supSize), Offset(bsCx, bsCy), 2f)
            // Hatching below bottom support
            for (h in 0..5) {
                val hx = bsCx - supSize + h * (supSize * 2f / 5f)
                drawLine(supportClr, Offset(hx, bsCy + supSize), Offset(hx - 5f, bsCy + supSize + 7f), 1f)
            }
            // Ground line
            drawLine(supportClr, Offset(bsCx - supSize - 5f, bsCy + supSize), Offset(bsCx + supSize + 5f, bsCy + supSize), 1.5f)

            // --- Top support: roller (triangle + circle + hatching) ---
            val tsCx = ex
            val tsCy = ey
            drawLine(supportClr, Offset(tsCx, tsCy), Offset(tsCx, tsCy - supSize), 2f)
            drawLine(supportClr, Offset(tsCx - supSize, tsCy - supSize), Offset(tsCx + supSize, tsCy - supSize), 2f)
            // Roller circle
            drawCircle(supportClr, radius = 5f, center = Offset(tsCx, tsCy - supSize - 5f), style = Stroke(1.8f))
            drawCircle(supportClr, radius = 1.5f, center = Offset(tsCx, tsCy - supSize - 5f))
            // Hatching above top support
            for (h in 0..5) {
                val hx = tsCx - supSize + h * (supSize * 2f / 5f)
                drawLine(supportClr, Offset(hx, tsCy - supSize), Offset(hx - 5f, tsCy - supSize - 7f), 1f)
            }
            drawLine(supportClr, Offset(tsCx - supSize - 5f, tsCy - supSize), Offset(tsCx + supSize + 5f, tsCy - supSize), 1.5f)

            // ===== 6. MAIN REINFORCEMENT (diagonal line following slope) =====
            val mbStartX = soffitStartX - covX
            val mbStartY = soffitStartY - covY
            val mbEndX = soffitEndX - covX
            val mbEndY = soffitEndY - covY

            // Extend bars into supports (anchorage)
            val anchLen = 25f
            val mbFullStartX = mbStartX - anchLen * cosA
            val mbFullStartY = mbStartY + anchLen * sinA
            val mbFullEndX = mbEndX + anchLen * cosA
            val mbFullEndY = mbEndY - anchLen * sinA

            // Main bar line
            drawLine(mainSteel, Offset(mbFullStartX, mbFullStartY), Offset(mbFullEndX, mbFullEndY), strokeWidth = 3.5f)

            // 90-degree hooks at both ends
            val hookLen = 14f
            drawLine(mainSteel, Offset(mbFullStartX, mbFullStartY),
                Offset(mbFullStartX - hookLen * sinA, mbFullStartY - hookLen * cosA), 3.5f)
            drawLine(mainSteel, Offset(mbFullEndX, mbFullEndY),
                Offset(mbFullEndX - hookLen * sinA, mbFullEndY - hookLen * cosA), 3.5f)

            // ===== 7. DISTRIBUTION REINFORCEMENT (small circles along span) =====
            val numDistBars = maxOf(4, numSteps)
            for (i in 1..numDistBars) {
                val t = i.toFloat() / (numDistBars + 1f)
                val cx = mbStartX + t * (mbEndX - mbStartX)
                val cy = mbStartY + t * (mbEndY - mbStartY)
                // Open circle (typical rebar cross-section symbol)
                drawCircle(distSteel, radius = 4.5f, center = Offset(cx, cy), style = Stroke(1.8f))
                drawCircle(Color.White, radius = 2.5f, center = Offset(cx, cy))
            }

            // ===== 8. TOP COVER INDICATION =====
            val cvFrac = 0.35f
            val cvTopX = ox + cvFrac * (ex - ox)
            val cvTopY = oy + cvFrac * (ey - oy)
            val cvSoffX = cvTopX + perpX
            val cvSoffY = cvTopY + perpY
            val cvBarX = cvSoffX - covX
            val cvBarY = cvSoffY - covY
            val cvOff = 18f
            val cvD1X = cvSoffX + cvOff * cosA
            val cvD1Y = cvSoffY + cvOff * sinA
            val cvD2X = cvBarX + cvOff * cosA
            val cvD2Y = cvBarY + cvOff * sinA
            drawLine(dimClr, Offset(cvD1X, cvD1Y), Offset(cvD2X, cvD2Y), strokeWidth = 0.8f)
            // Tick marks at soffit and bar
            drawLine(dimClr,
                Offset(cvSoffX - 2f * sinA, cvSoffY - 2f * cosA),
                Offset(cvSoffX + 4f * sinA, cvSoffY + 4f * cosA), 0.8f)
            drawLine(dimClr,
                Offset(cvBarX - 2f * sinA, cvBarY - 2f * cosA),
                Offset(cvBarX + 4f * sinA, cvBarY + 4f * cosA), 0.8f)

            // ===== 9. DIMENSION LINES =====
            val dimPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#4A4A4A")
                textSize = 17f
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            val dimSmPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#4A4A4A")
                textSize = 13f
                textAlign = android.graphics.Paint.Align.CENTER
            }

            fun extLine(x1: Float, y1: Float, x2: Float, y2: Float) {
                drawLine(dimClr, Offset(x1, y1), Offset(x2, y2), strokeWidth = 0.7f)
            }

            fun drawArrow(x: Float, y: Float, angle: Float, sz: Float = 5f) {
                val a1 = angle + 2.6f
                val a2 = angle - 2.6f
                drawLine(dimClr, Offset(x, y),
                    Offset(x + sz * cos(a1.toDouble()).toFloat(), y + sz * sin(a1.toDouble()).toFloat()), 1f)
                drawLine(dimClr, Offset(x, y),
                    Offset(x + sz * cos(a2.toDouble()).toFloat(), y + sz * sin(a2.toDouble()).toFloat()), 1f)
            }

            // --- (a) Total Horizontal Span ---
            val spanDimY = oy + 35f
            extLine(ox, oy + 6f, ox, spanDimY + 4f)
            extLine(ex, oy + 6f, ex, spanDimY + 4f)
            drawLine(dimClr, Offset(ox, spanDimY), Offset(ex, spanDimY), strokeWidth = 1f)
            drawArrow(ox, spanDimY, 0f)
            drawArrow(ex, spanDimY, PI.toFloat())
            drawContext.canvas.nativeCanvas.drawText(
                "L = ${res.span} m", (ox + ex) / 2f, spanDimY + 15f, dimPaint
            )

            // --- (b) Total Vertical Height ---
            val hDimX = ox - 38f
            extLine(ox - 5f, oy, hDimX - 4f, oy)
            extLine(ox - 5f, ey, hDimX - 4f, ey)
            drawLine(dimClr, Offset(hDimX, oy), Offset(hDimX, ey), strokeWidth = 1f)
            drawArrow(hDimX, oy, -(PI.toFloat() / 2f))
            drawArrow(hDimX, ey, PI.toFloat() / 2f)
            drawContext.canvas.nativeCanvas.save()
            drawContext.canvas.nativeCanvas.rotate(-90f, hDimX - 14f, (oy + ey) / 2f)
            drawContext.canvas.nativeCanvas.drawText(
                "H = ${totalHeightMM.toInt()} mm", hDimX - 14f, (oy + ey) / 2f + 5f, dimPaint
            )
            drawContext.canvas.nativeCanvas.restore()

            // --- (c) Riser Dimension (first step) ---
            if (numSteps >= 1) {
                val rDimX = ox - 14f
                val rTop = oy - riserMM * sc
                extLine(ox - 2f, oy, rDimX - 2f, oy)
                extLine(ox - 2f, rTop, rDimX - 2f, rTop)
                drawLine(dimClr, Offset(rDimX, oy), Offset(rDimX, rTop), strokeWidth = 0.8f)
                drawContext.canvas.nativeCanvas.save()
                drawContext.canvas.nativeCanvas.rotate(-90f, rDimX - 8f, (oy + rTop) / 2f)
                drawContext.canvas.nativeCanvas.drawText(
                    "R=${riserMM.toInt()}", rDimX - 8f, (oy + rTop) / 2f + 4f, dimSmPaint
                )
                drawContext.canvas.nativeCanvas.restore()
            }

            // --- (d) Tread Dimension (first step) ---
            if (numSteps >= 1) {
                val tDimY = oy + 17f
                val tEndX = ox + treadMM * sc
                extLine(ox, oy + 2f, ox, tDimY + 2f)
                extLine(tEndX, oy + 2f, tEndX, tDimY + 2f)
                drawLine(dimClr, Offset(ox, tDimY), Offset(tEndX, tDimY), strokeWidth = 0.8f)
                drawArrow(ox, tDimY, 0f, 4f)
                drawArrow(tEndX, tDimY, PI.toFloat(), 4f)
                drawContext.canvas.nativeCanvas.drawText(
                    "T=${treadMM.toInt()}", (ox + tEndX) / 2f, tDimY + 11f, dimSmPaint
                )
            }

            // --- (e) Waist Slab Thickness (rotated along slope) ---
            val wtFrac = 0.65f
            val wtPx = ox + wtFrac * (ex - ox)
            val wtPy = oy + wtFrac * (ey - oy)
            val wtSx = wtPx + perpX
            val wtSy = wtPy + perpY
            val wtOff = 22f
            val wtD1x = wtPx + wtOff * cosA
            val wtD1y = wtPy + wtOff * sinA
            val wtD2x = wtSx + wtOff * cosA
            val wtD2y = wtSy + wtOff * sinA
            drawLine(dimClr, Offset(wtD1x, wtD1y), Offset(wtD2x, wtD2y), strokeWidth = 0.8f)
            drawLine(dimClr,
                Offset(wtPx - 3f * sinA, wtPy - 3f * cosA),
                Offset(wtPx + 5f * sinA, wtPy + 5f * cosA), 0.8f)
            drawLine(dimClr,
                Offset(wtSx - 3f * sinA, wtSy - 3f * cosA),
                Offset(wtSx + 5f * sinA, wtSy + 5f * cosA), 0.8f)
            drawContext.canvas.nativeCanvas.save()
            val wtMidX = (wtD1x + wtD2x) / 2f
            val wtMidY = (wtD1y + wtD2y) / 2f
            val wtAngleDeg = -Math.toDegrees(slopeAngle).toFloat()
            drawContext.canvas.nativeCanvas.rotate(wtAngleDeg, wtMidX, wtMidY)
            drawContext.canvas.nativeCanvas.drawText(
                "ts=${thicknessMM.toInt()}", wtMidX, wtMidY - 6f, dimSmPaint
            )
            drawContext.canvas.nativeCanvas.restore()

            // ===== 10. TITLE & SCALE TEXT =====
            val titlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#1A1A1A")
                textSize = 15f
                textAlign = android.graphics.Paint.Align.RIGHT
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(
                "STAIR REINFORCEMENT DETAIL - S1", size.width - 10f, marginT - 5f, titlePaint
            )

            val stepsPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#333333")
                textSize = 13f
                textAlign = android.graphics.Paint.Align.LEFT
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(
                "Steps: $numSteps  |  R x T = ${riserMM.toInt()} x ${treadMM.toInt()} mm",
                marginL + 5f, marginT - 5f, stepsPaint
            )

            val scalePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#888888")
                textSize = 12f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            drawContext.canvas.nativeCanvas.drawText(
                "Scale: Not to Scale", size.width / 2f, size.height - 3f, scalePaint
            )

            // Safety status indicator
            val safePaint = android.graphics.Paint().apply {
                textSize = 12f
                textAlign = android.graphics.Paint.Align.RIGHT
                isFakeBoldText = true
            }
            if (res.isSafe && !res.codeAcceptanceComplete) {
                // One verdict: a failing check (UNSAFE branch below) always outranks the incomplete label.
                safePaint.color = android.graphics.Color.parseColor("#B26A00")
                drawContext.canvas.nativeCanvas.drawText("INCOMPLETE", size.width - 10f, size.height - 3f, safePaint)
            } else if (res.isSafe) {
                safePaint.color = android.graphics.Color.parseColor("#2E7D32")
                drawContext.canvas.nativeCanvas.drawText(
                    "SAFE", size.width - 10f, size.height - 3f, safePaint
                )
            } else {
                safePaint.color = android.graphics.Color.parseColor("#C62828")
                drawContext.canvas.nativeCanvas.drawText(
                    "UNSAFE", size.width - 10f, size.height - 3f, safePaint
                )
            }
        }
    }
}

@Composable
private fun StairFormulasCard(result:CalculatorEngine.StairResult) {
    Card(modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.3f))) {
        Column(modifier=Modifier.padding(12.dp)) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                result.calculationSteps.forEach { step ->
                    FormulaItem("${step.stepNumber}. ${step.formula}")
                    AppTextBlock(step.formulaWithValues,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, modifier = Modifier.weight(1f).padding(end = 8.dp))
        // LTR isolate keeps bar notation and numbers intact inside RTL rows; value wraps only at spaces.
        AppText(
            "\u2066$value\u2069",
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f, fill = false),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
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

@Composable
private fun SectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(id = iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
    }
}


/** Arabic, right-aligned steps card built from the result values (engine keeps its English keys). */
@Composable
private fun StairStepsArabic(res: CalculatorEngine.StairResult) {
    val failed = res.safetyChecks.count { !it.isSafe && !it.notAssessed }
    val passed = res.safetyChecks.count { it.isSafe }
    // A check that did not run is neither a pass nor a failure. Leaving it out of the tally made a stair case with no
    // implemented model read "Passed 0, failed 0" over a card of DID NOT RUN rows.
    val notRun = res.safetyChecks.count { it.notAssessed }
    val lines = listOfNotNull(
        stringResource(R.string.sta_s1_title) to stringResource(R.string.sta_s1_body, res.riser.toInt(), res.tread.toInt(), res.thickness.toInt()),
        stringResource(R.string.sta_s2_title) to stringResource(R.string.sta_s2_body, "%.2f".format(java.util.Locale.US, res.wu)),
        stringResource(R.string.sta_s3_title) to stringResource(R.string.sta_s3_body, "%.1f".format(java.util.Locale.US, res.mu)),
        stringResource(R.string.sta_s4_title) to stringResource(R.string.sta_s4_body, res.reinforcement.barString),
        if (res.flightTopRebar.isNotBlank()) stringResource(R.string.sta_s5_title) to stringResource(R.string.sta_s5_body, res.flightTopRebar) else null,
        stringResource(R.string.sta_s6_title) to stringResource(R.string.sta_s6_body, res.distributionReinforcement.barString),
        if (res.landingRebar.isNotBlank()) stringResource(R.string.sta_s7_title) to stringResource(R.string.sta_s7_body, res.landingRebar) else null,
        stringResource(R.string.sta_s8_title) to String.format(
            java.util.Locale.ENGLISH, stringResource(R.string.sta_s8_body),
            passed, failed, stringResource(R.string.check_did_not_run), notRun
        )  // ASCII digits like the rest of the page
    )
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppText(stringResource(R.string.st_calc_steps), fontWeight = FontWeight.Bold)
                lines.forEachIndexed { i, (title, body) ->
                    AppText("${i + 1}. $title", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Start)
                    AppText(body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Start)
                }
            }
        }
    }
}

/** Parses "Ø12 @ 150 mm c/c" into (diameter, spacing); (0, 0) when the text holds no bar. */
private fun stairBarOf(text: String): Pair<Double, Double> {
    val m = Regex("Ø\\s*(\\d+(?:\\.\\d+)?)\\s*@\\s*(\\d+(?:\\.\\d+)?)").find(text) ?: return 0.0 to 0.0
    return m.groupValues[1].toDouble() to m.groupValues[2].toDouble()
}
