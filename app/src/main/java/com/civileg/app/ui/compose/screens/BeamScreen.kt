package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.theme.AppFontSize

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import com.civileg.app.viewmodel.ProjectViewModel
import com.civileg.app.db.Project
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.calculations.base.BeamSteelBasis
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import com.civileg.app.domain.plan2d.planFieldNumber
import com.civileg.app.domain.calculations.beam.BeamNoteArabic
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.BeamViewModel
import com.civileg.app.ui.compose.components.AppCollapsedNotes
import com.civileg.app.ui.compose.components.WrappingChipRow
import com.civileg.app.ui.compose.components.SteelGradeSelectorRow
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.drawings.beamDrawingSummary
import androidx.compose.foundation.layout.fillMaxSize
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.MomentShearForceDiagram
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.domain.validation.BeamCodeBounds
import com.civileg.app.domain.validation.FieldSpec
import com.civileg.app.domain.validation.FieldKind
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.validation.*
import androidx.compose.foundation.lazy.rememberLazyListState

private data class BeamDiagramInputSnapshot(
    val span: Double,
    val deadLoad: Double,
    val liveLoad: Double,
    val code: DesignCode,
    val support: CalculatorEngine.SupportType
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeamScreen(
    viewModel: BeamViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    /** The beam type on this project's plan this page was opened on, or blank when it was opened on its own. */
    planTypeId: String = "",
    /** The placed beam on that plan this page was opened on, or -1: its segment is where the span comes from. */
    planElementId: Int = -1,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val boqRows by viewModel.boqRows.collectAsState()
    // The report's findings, in the same words the report prints.
    val validationReport by viewModel.validationReport.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val error by viewModel.error.observeAsState()
    val projects by projectViewModel.allProjects.observeAsState(emptyList())

    // Show errors via Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    var pdfError by remember { mutableStateOf<String?>(null) }
    // ... existing state vars ...
    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val beamDefaultName = stringResource(R.string.beam_default_name)
    var designName by remember { mutableStateOf(beamDefaultName) }
    
    var width by remember { mutableStateOf("250") }
    var height by remember { mutableStateOf("600") }
    var span by remember { mutableStateOf("5.0") }
    var deadLoad by remember { mutableStateOf("15.0") }
    var liveLoad by remember { mutableStateOf("10.0") }
    var fcu by remember { mutableStateOf("25") }
    // The steel grade is one of the seven grades Table 4-1 prints, and nothing starts selected: a grade the
    // engineer did not choose must never reach the calculation, so the page opens with none and the Design
    // button refuses until one is picked.
    var fyGrade by remember { mutableStateOf<Double?>(null) }
    var fyNotChosen by remember { mutableStateOf(false) }
    // The exposure class of the tension surface. No chip starts selected: it is an input the engineer enters, and a
    // default here would be the fabricated-default defect this row exists to remove.
    var exposureClass by remember { mutableStateOf<com.civileg.app.domain.calculations.exposure.EcpExposureClass?>(null) }
    // The link steel type of ECP 4-2-2-1-6 item a. Nothing is declared until a chip is tapped: a control that opens
    // on "plain steel" is a declaration the engineer never made, and it would move the design toward more steel
    // silently. Null is the page's "not entered", which the engine reads as NOT_ENTERED.
    var linkSteelType by remember { mutableStateOf<com.civileg.app.domain.calculations.beam.LinkSteelType?>(null) }
    var barDiameter by remember { mutableStateOf("16") }
    var selectedSupport by remember { mutableStateOf(CalculatorEngine.SupportType.HINGED_HINGED) }
    var expandedSupport by remember { mutableStateOf(false) }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    var calculatedDiagramInputs by remember { mutableStateOf<BeamDiagramInputSnapshot?>(null) }

    // Opened from the plan: the type's section, span, loads, materials and code fill the page before the engineer
    // touches anything. Nothing is designed here and no result is produced - he presses Design, and the number that
    // reaches the engine is the one the page is showing. A steel grade outside the code's printed grades is not
    // written, because no chip would show it and the page would then design at a strength he cannot see: he is asked
    // for the grade instead.
    LaunchedEffect(planTypeId) {
        if (planTypeId.isBlank() && planElementId < 0) return@LaunchedEffect
        val f = viewModel.planTypeFields(projectId, planTypeId, planElementId) ?: return@LaunchedEffect
        width = planFieldNumber(f.widthMm)
        height = planFieldNumber(f.depthMm)
        // The span is written only when the beam sits on a segment: a type with no segment has none, and the page's
        // own field then stays his to fill rather than showing a length the plan does not hold.
        f.spanM?.let { span = planFieldNumber(it) }
        deadLoad = planFieldNumber(f.deadLoadKnPerM)
        liveLoad = planFieldNumber(f.liveLoadKnPerM)
        fcu = planFieldNumber(f.fcuMpa)
        selectedCode = f.code
        fyGrade = f.fyMpa.takeIf { grade -> grade in ECP2025FlexureLimits.PRINTED_GRADES }
        fyNotChosen = fyGrade == null
        calculatedDiagramInputs = null
        viewModel.clearResult()
    }

    val form = rememberFormValidationState()
    val listState = rememberLazyListState()
    // The row that owns each field, by the row's own key. This was a map of item positions, and it had already
    // drifted: "barDiameter" to 8 pointed at the exposure-class row, because a row was added above it and the map was
    // not moved with it. A key cannot drift, because the row it names is the row it finds.
    val fieldRowKey = mapOf(
        "width" to "beam_dimensions", "height" to "beam_dimensions",
        "span" to "beam_span",
        "deadLoad" to "beam_loads", "liveLoad" to "beam_loads",
        "fcu" to "beam_materials",
        "fy" to "beam_steel_grade",
        "barDiameter" to "beam_rebar"
    )
    fun touch(id: String) {
        form.clear(id)
        calculatedDiagramInputs = null
        viewModel.clearResult()
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_beam_title), fontWeight = FontWeight.Bold) },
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
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { SectionHeader(stringResource(R.string.beam_section_support), R.drawable.ic_beam) }

            item(key = "beam_support") {
                ExposedDropdownMenuBox(
                    expanded = expandedSupport,
                    onExpandedChange = { expandedSupport = !expandedSupport },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = selectedSupport.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { AppText(stringResource(R.string.beam_support_type)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedSupport) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, true).fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(expanded = expandedSupport, onDismissRequest = { expandedSupport = false }) {
                        // One name per model: the roller and the hinged support are the same statics, so offering both
                        // would ask the user to choose between two labels for one answer. The enum keeps the value for
                        // saved beams, and SupportType.canonical maps a stored roller to this same model.
                        CalculatorEngine.SupportType.offered.forEach { type ->
                            DropdownMenuItem(
                                text = { AppText(type.displayName) },
                                onClick = {
                                    selectedSupport = type
                                    touch("support")
                                    expandedSupport = false
                                }
                            )
                        }
                    }
                }
            }

            item(key = "beam_dimensions") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "width", width, stringResource(R.string.section_width_b_mm), { width = it; touch("width") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "height", height, stringResource(R.string.beam_depth_h_mm), { height = it; touch("height") }, Modifier.weight(1f))
                }
            }

            item(key = "beam_span") {
                ValidatedNumberField(form, "span", span, stringResource(R.string.beam_effective_length), { span = it; touch("span") }, Modifier.fillMaxWidth())
            }

            item(key = "beam_loads") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "deadLoad", deadLoad, stringResource(R.string.beam_dead_load_kn_m), { deadLoad = it; touch("deadLoad") }, Modifier.weight(1f))
                    ValidatedNumberField(form, "liveLoad", liveLoad, stringResource(R.string.beam_live_load_kn_m), { liveLoad = it; touch("liveLoad") }, Modifier.weight(1f))
                }
            }

            item(key = "beam_code") {
                DesignCodeSelectorRow(
                    selectedCode = selectedCode,
                    onCodeSelected = { selectedCode = it; touch("code") }
                )
            }

            item(key = "beam_materials") {
                AppText(stringResource(R.string.beam_material_props), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                // The concrete grade is the page's bounded input: 20 to 60 MPa for reinforced concrete by clause
                // 2-3-2-1-2, with the bound printed on the field and the clause beside it. Under a code whose
                // concrete-grade clause has not been read, no bound is passed in and the field stays free and says
                // so, rather than borrowing the Egyptian number.
                CodeBoundedNumberField(
                    form = form,
                    id = "fcu",
                    value = fcu,
                    label = stringResource(R.string.beam_fcu_mpa),
                    bound = if (selectedCode == DesignCode.ECP) BeamCodeBounds.FCU else null,
                    onValueChange = { fcu = it; touch("fcu") },
                    modifier = Modifier.fillMaxWidth(),
                    step = 5.0,
                    unboundedReason = if (selectedCode == DesignCode.ECP) null else stringResource(R.string.code_bound_no_source)
                )
            }

            item(key = "beam_steel_grade") {
                SteelGradeSelectorRow(
                    grades = ECP2025FlexureLimits.PRINTED_GRADES,
                    selectedGrade = fyGrade,
                    onGradeSelected = {
                        fyGrade = it
                        fyNotChosen = false
                        calculatedDiagramInputs = null
                        viewModel.clearResult()
                    },
                    errorText = if (fyNotChosen) stringResource(R.string.beam_fy_choose_grade) else null,
                    // The grades are a code set, so the sentence they come from is printed under them: the page
                    // must not offer seven numbers with no way to see where they came from.
                    boundCaption = if (selectedCode == DesignCode.ECP) stringResource(
                        R.string.code_bound_clause,
                        BeamCodeBounds.FY.code,
                        BeamCodeBounds.FY.clause
                    ) else null,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item(key = "beam_exposure") {
                // The exposure class is ECP 203's (Table 4-11), and on this page it does one thing: pick the
                // Wkmax (Table 4-12) the ECP crack row measures against. ACI 318-14 and SBC 304-CR-18 24.3.2 limit
                // a bar spacing from fs and cc and never read a class, so the chips are shown only where they mean
                // something: a control that changes nothing on two codes reads as an input that was applied.
                if (selectedCode == DesignCode.ECP) {
                AppText(stringResource(R.string.beam_exposure_class), fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                // Tagged by the enum, not by position and not by the label: the label is one word ("first") and is
                // not unique across the app's strings, so a spec that names this chip by its text can land on another
                // page's string instead. The tag survives a relabel and a reorder, and reaches no reader.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries.forEach { cls ->
                        FilterChip(
                            selected = cls == exposureClass,
                            onClick = {
                                exposureClass = if (exposureClass == cls) null else cls
                                calculatedDiagramInputs = null
                                viewModel.clearResult()
                            },
                            label = {
                                AppText(
                                    if (com.civileg.app.utils.LocaleHelper.isArabic()) cls.labelAr else cls.labelEn,
                                    fontSize = 13.sp,
                                    fontWeight = if (cls == exposureClass) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.weight(1f).testTag("beam_exposure_" + cls.name)
                        )
                    }
                }
                }
                Spacer(modifier = Modifier.height(10.dp))
                AppText(stringResource(R.string.beam_link_steel_type), fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        com.civileg.app.domain.calculations.beam.LinkSteelType.MILD_PLAIN,
                        com.civileg.app.domain.calculations.beam.LinkSteelType.HIGH_GRADE_DEFORMED
                    ).forEach { type ->
                        FilterChip(
                            selected = type == linkSteelType,
                            onClick = {
                                linkSteelType = if (linkSteelType == type) null else type
                                calculatedDiagramInputs = null
                                viewModel.clearResult()
                            },
                            label = {
                                AppText(
                                    if (com.civileg.app.utils.LocaleHelper.isArabic()) type.labelAr else type.labelEn,
                                    fontSize = AppFontSize.Medium,
                                    fontWeight = if (type == linkSteelType) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.weight(1f).testTag("beam_link_steel_" + type.name)
                        )
                    }
                }
            }

            item(key = "beam_rebar") {
                AppText(stringResource(R.string.beam_rebar_selection), fontWeight = FontWeight.Bold)
                ValidatedNumberField(form, "barDiameter", barDiameter, stringResource(R.string.column_bar_diameter_label), { barDiameter = it; touch("barDiameter") }, Modifier.fillMaxWidth())
            }

            item(key = "beam_summary") { FormErrorSummary(form) }
            item {
                AppButton(
                    label = stringResource(R.string.beam_design_now),
                    onClick = {
                        viewModel.clearResult()
                        calculatedDiagramInputs = null
                        // The record belongs to this press: cleared here, before the branch, so an empty record after
                        // the press means the field path ran and did not throw - not that nothing was attempted.
                        FormScrollFailures.clear()
                        val checked = FormValidator.validate(listOf(
                            FieldSpec("width",width,FieldKind.POSITIVE),FieldSpec("height",height,FieldKind.POSITIVE),
                            FieldSpec("span",span,FieldKind.POSITIVE),FieldSpec("deadLoad",deadLoad,FieldKind.NON_NEGATIVE),
                            FieldSpec("liveLoad",liveLoad,FieldKind.NON_NEGATIVE),FieldSpec("fcu",fcu,FieldKind.POSITIVE),
                            FieldSpec("barDiameter",barDiameter,FieldKind.POSITIVE_INT)
                        ))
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
                        // No grade chosen: refuse by name instead of designing with a grade nobody entered.
                        val chosenFy = fyGrade
                        if (chosenFy == null) {
                            fyNotChosen = true
                            scope.launch { listState.scrollItemToCenter("beam_steel_grade") }
                            return@AppButton
                        }
                        val spanValue = checked.value("span")
                        val deadLoadValue = checked.value("deadLoad")
                        val liveLoadValue = checked.value("liveLoad")
                        calculatedDiagramInputs = BeamDiagramInputSnapshot(
                            spanValue,
                            deadLoadValue,
                            liveLoadValue,
                            selectedCode,
                            selectedSupport
                        )
                        viewModel.calculateBeamPro(
                            checked.value("width"),
                            checked.value("height"),
                            spanValue,
                            deadLoadValue,
                            liveLoadValue,
                            checked.value("fcu"),
                            chosenFy,
                            checked.value("barDiameter").toInt(),
                            selectedCode,
                            selectedSupport,
                            exposureClass,
                            linkSteelType
                                ?: com.civileg.app.domain.calculations.beam.LinkSteelType.NOT_ENTERED
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    loading = isLoading,
                    icon = Icons.Default.Calculate
                )
            }

            result?.let { res ->
                item { SectionHeader(stringResource(R.string.beam_results_economy), R.drawable.ic_calculator) }
                item {
                    val beamNotes = ValidationNotes.of(validationReport)
                    if (!beamNotes.isEmpty) ValidationWarningsCard(beamNotes)
                }


                if (res.codeAcceptanceComplete && boqRows.isNotEmpty()) {
                    item { BoqTableCard(boqRows, title = stringResource(R.string.beam_boq_title)) }
                }
                
                item {
                    val ecoColor = when {
                        // A verdict colour belongs to a check that failed. The values come from the palette 1934
                        // settled: a failed design takes the theme's unsafe, and a design whose review is not complete
                        // takes the theme's neutral, because no verdict was reached and an amber third state is
                        // exactly what that change removed (it replaced every DID_NOT_RUN amber with this neutral, in
                        // ProfessionalComponents, SafetyChecksCard and four pages).
                        res.verdict == CalculatorEngine.BeamVerdict.NOT_SAFE ->
                            com.civileg.app.ui.theme.PremiumColorsLight.unsafe
                        res.verdict == CalculatorEngine.BeamVerdict.NOT_ESTABLISHED ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        !res.codeAcceptanceComplete -> MaterialTheme.colorScheme.onSurfaceVariant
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
                                            // The glyph is read before the label, so it carries the same three states:
                                            // a danger sign on a result that is not dangerous is a verdict in a picture.
                                            when (res.verdict) {
                                                CalculatorEngine.BeamVerdict.SAFE -> Icons.Default.Verified
                                                CalculatorEngine.BeamVerdict.NOT_ESTABLISHED -> Icons.Default.Info
                                                else -> Icons.Default.Dangerous
                                            },
                                            contentDescription = null, 
                                            tint = ecoColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            if (res.verdict == CalculatorEngine.BeamVerdict.NOT_SAFE) stringResource(R.string.beam_section_unsafe)
                                            else if (res.verdict == CalculatorEngine.BeamVerdict.NOT_ESTABLISHED) stringResource(R.string.beam_section_not_established)
                                            else if (!res.codeAcceptanceComplete) "نتيجة أولية: مراجعة اشتراطات الكود غير مكتملة"
                                            else if (res.utilizationRatio > 0.9) stringResource(R.string.section_high_utilization)
                                            else if (res.utilizationRatio > 0.4) stringResource(R.string.beam_section_ideal)
                                            else stringResource(R.string.beam_section_large),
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
                                        color = if (res.isSafe && !res.codeAcceptanceComplete) Color(0xFF757575) else ecoColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        "${(res.utilizationRatio * 100).toInt()}%",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = AppFontSize.Small
                                    )
                                }
                            }
                        }
                    }
                }

                // The design's own numbers. BeamResultCard was declared and never called, so this page showed a
                // verdict, a utilisation and its equations, and no steel at all: an engineer designed on the phone and
                // read the bars off the PDF. A dead composable is worse than a dead function, because the compiler has
                // nothing to say and no test can fail. Called here, and the page's own spec asserts its rows.
                item { BeamResultCard(res) }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val beamPdfErrorMsg = stringResource(R.string.beam_pdf_error)
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "beam_export_pdf",
                            onClick = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) { file ->
                                        if (file == null) {
                                            pdfError = beamPdfErrorMsg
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
                    AppText(stringResource(R.string.column_equations_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    BeamFormulasCard()
                }

                item {
                    var selectedViewMode by remember { mutableStateOf(0) }
                    val baseHeightDp = when (selectedViewMode) {
                        1 -> 400
                        2 -> 350
                        3 -> 300
                        else -> 780
                    }
                    // The sheet is the same in every view mode; size the card to the fitted sheet so no empty dark area is left below it.
                    val cardWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 32f
                    // View modes: all = full sheet, elevation = side view, section = cross-section (stepped through the distinct
                    // sections of the beam), reinforcement = bar shapes and schedule. Only the full sheet is the export sheet.
                    val sheetPart = when (selectedViewMode) {
                        1 -> com.civileg.app.utils.BeamSheetPart.ELEVATION
                        2 -> com.civileg.app.utils.BeamSheetPart.SECTION
                        3 -> com.civileg.app.utils.BeamSheetPart.REBAR
                        else -> com.civileg.app.utils.BeamSheetPart.ALL
                    }
                    val sectionCuts = remember(res) { viewModel.drawingSectionCuts() }
                    var selectedCutIndex by remember(res) { mutableStateOf(0) }
                    val sectionCut = sectionCuts.getOrElse(selectedCutIndex) { com.civileg.app.utils.BeamSectionCut.A }
                    val viewSheet = remember(res, sheetPart, sectionCut) { viewModel.buildDxfDrawing(true, sheetPart, sectionCut) }
                    val showCutChips = sheetPart == com.civileg.app.utils.BeamSheetPart.SECTION && sectionCuts.size > 1 && viewSheet != null
                    val chipBarDp = if (showCutChips) 76 else 0
                    val drawingHeightDp = remember(viewSheet, cardWidthDp) {
                        (viewSheet?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, cardWidthDp, 780) } ?: baseHeightDp)
                    } + chipBarDp
                    InteractiveDrawingScreen(
                        designCode = res.code,
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.column_drawing_title),
                        subtitle = stringResource(R.string.beam_drawing_subtitle),
                        viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.view_elevation), stringResource(R.string.view_section), stringResource(R.string.view_reinforcement)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingHeightDp = drawingHeightDp,
                        drawingContent = {
                            run {
                val sheet = viewSheet
                if (sheet != null) Column(Modifier.fillMaxSize()) {
                    if (showCutChips) {
                        WrappingChipRow(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            sectionCuts.forEachIndexed { i, cut ->
                                FilterChip(
                                    selected = i == selectedCutIndex,
                                    onClick = { selectedCutIndex = i },
                                    label = {
                                        AppText(
                                            when (cut) {
                                                com.civileg.app.utils.BeamSectionCut.SUPPORT -> stringResource(R.string.beam_cut_support)
                                                com.civileg.app.utils.BeamSectionCut.MID -> stringResource(R.string.beam_cut_mid)
                                                com.civileg.app.utils.BeamSectionCut.A -> stringResource(R.string.beam_cut_single)
                                            },
                                            fontSize = AppFontSize.Small
                                        )
                                    }
                                )
                            }
                        }
                        AppText(
                            stringResource(
                                if (res.bentUp?.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED) R.string.beam_cut_bent_bars
                                else R.string.beam_cut_same_bars
                            ),
                            fontSize = AppFontSize.Tiny,
                            color = androidx.compose.ui.graphics.Color(0xAAFFFFFF),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    androidx.compose.runtime.key(sheetPart, sectionCut) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                        }
                    }
                }
                else NoBeamSheetNote(viewModel.sheetUnavailableReason())
            }
                        }
                    )
                }

                item {
                    val currentInputs = BeamDiagramInputSnapshot(
                        span = FormValidator.parseNumber(span) ?: Double.NaN,
                        deadLoad = FormValidator.parseNumber(deadLoad) ?: Double.NaN,
                        liveLoad = FormValidator.parseNumber(liveLoad) ?: Double.NaN,
                        code = selectedCode,
                        support = selectedSupport
                    )
                    if (!isLoading &&
                        calculatedDiagramInputs == currentInputs &&
                        res.span == currentInputs.span &&
                        res.code == currentInputs.code &&
                        res.supportType == currentInputs.support
                    ) {
                        val diagram = com.civileg.app.domain.calculations.utils.BeamUdlDiagram.samples(res.span,res.appliedShear,res.supportType)
                        MomentShearForceDiagram(
                            span = currentInputs.span,
                            supportType = res.supportType,
                            deadLoad = currentInputs.deadLoad,
                            liveLoad = currentInputs.liveLoad,
                            momentValues = diagram.map { (it.xM/res.span).toFloat() to it.momentKnM.toFloat() },
                            shearValues = diagram.map { (it.xM/res.span).toFloat() to it.shearKn.toFloat() },
                            appliedMoment = res.appliedMoment,
                            appliedShear = res.appliedShear,
                            designCode = currentInputs.code,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        result?.let { res ->
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                // Paper, not the dark card: this capture becomes the drawing on the PDF page, and a PDF is a sheet.
                // The view is told so, and draws white paper with the print palette (DxfSheetView.paperLayerColor).
                Box(modifier = Modifier.background(Color.White)) {
                    run {
                val sheet = androidx.compose.runtime.remember(res) { viewModel.buildDxfDrawing(true) }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize(), onPaper = true)
                else NoBeamSheetNote(viewModel.sheetUnavailableReason())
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
                        AppText(stringResource(R.string.calculating), fontSize = AppFontSize.Body, color = Color.Gray)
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
                        label = { AppText(stringResource(R.string.beam_name_hint)) },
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
                    // The only way to keep the saved beam and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second beam is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveBeamAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            result?.let { viewModel.saveBeam(pId, designName, it) }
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
private fun BeamResultCard(result: CalculatorEngine.BeamResult) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            AppText(stringResource(R.string.beam_final_results), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(8.dp))
            ResultRow(stringResource(R.string.beam_bottom_reinforcement), result.reinforcementBottom.barString)
            ResultRow(stringResource(R.string.beam_top_reinforcement), result.reinforcementTop.barString)
            BentUpRows(result.bentUp)
            
            if (result.stirrups.zones.isNotEmpty()) {
                AppText(stringResource(R.string.stirrups_distribution), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                result.stirrups.zones.forEach { zone ->
                    ResultRow("${zone.name} (${String.format(Locale.US, "%.1f", (zone.endLocation - zone.startLocation)/1000.0)}m)", zone.description)
                }
                // [NEW] Display Multi-leg info
                ResultRow(stringResource(R.string.beam_stirrup_legs), stringResource(R.string.beam_stirrup_branches, result.stirrups.numLegs))
            } else {
                ResultRow(stringResource(R.string.stirrups), result.stirrups.description)
            }
            // The applied moment and shear are not repeated here: the analysis card above prints them beside the
            // diagram that produced them, and a number that appears twice on one page reads as two numbers.
            ResultRow(stringResource(R.string.beam_moment_capacity), "${"%.1f".format(result.momentCapacity)} kN.m")
            ResultRow(stringResource(R.string.beam_shear_capacity), "${"%.1f".format(result.shearCapacity)} kN")
            // The deflection check on this page is the code's span/depth table, not a computed deflection: the card
            // prints the ratio that was compared and never a millimetre number the engine did not produce. Where the
            // table does not apply to the member, the row says so instead of printing a ratio nothing judged.
            result.deflectionCheck?.let { defl ->
                ResultRow(
                    stringResource(R.string.beam_deflection_ratio),
                    if (defl.tableApplies) "%.1f / %.1f".format(defl.ratioActual, defl.ratioLimit)
                    else stringResource(R.string.beam_deflection_not_run)
                )
                // The engine's own sentence about the comparison it made. Every lane checks the code's span/depth
                // limit, which permits omitting the calculation, so the result is an exemption and says so - ACI and
                // SBC 9.3.1.1, ECP Table 4-10. Hiding the row on a zero would leave the card silent about a check that
                // ran, which is the opposite failure; the millimetre fields are what never reach this page, because on
                // this path they are zeros the engine deliberately did not fill.
                if (defl.message.isNotBlank()) {
                    AppText(
                        stringResource(R.string.beam_deflection_basis) + ": " + defl.message,
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            ResultRow(stringResource(R.string.lbl_concrete_volume), "${"%.3f".format(result.concreteVolume)} m³")
            ResultRow(stringResource(R.string.beam_steel_weight), "${"%.1f".format(result.steelWeight)} kg")
            SteelBasisNote(BeamSteelBasis.NOTE, R.string.beam_steel_basis)
            
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
            result.safetyChecks.forEach { check ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    AppText(BeamNoteArabic.checkName(check.name), fontSize = AppFontSize.Small)
                    // A row that did not run says so: it wears neither the pass word nor the fail word, and neither
                    // the green nor the red.
                    AppText(
                        when {
                            check.notAssessed -> stringResource(R.string.common_not_assessed)
                            check.isSafe -> stringResource(R.string.safe_check)
                            else -> stringResource(R.string.unsafe_check)
                        },
                        color = when {
                            check.notAssessed -> MaterialTheme.colorScheme.onSurfaceVariant
                            check.isSafe -> Color(0xFF2E7D32)
                            else -> Color.Red
                        },
                        fontWeight = FontWeight.Bold, fontSize = AppFontSize.Small
                    )
                }
            }

            // A check that did not run is not a check that passed, and the row now carries the engine's own answer:
            // the width it computed against the exposure class's limit, or the named reason it produced no width.
            // Torsion is different and stays absent: with no torsional moment there is nothing to check.
            result.crackWidthCheck?.let { cw ->
                val width = cw.calculatedWidth
                val text = if (cw.hasSpacing) {
                    // SBC 304-CR-18 / ACI 318-14 Table 24.3.2 limit a spacing, not a width: the row prints the
                    // spacing the section provides against the table's limit, and no width row appears.
                    "%.0f mm / %.0f mm".format(cw.spacingProvidedMm, cw.spacingMaxMm)
                } else if (width != null) {
                    "%.2f mm / %.2f mm".format(width, cw.allowableWidth)
                } else {
                    val reason = cw.notComputed
                    if (reason == null) stringResource(R.string.beam_crack_width_not_run)
                    else if (com.civileg.app.utils.LocaleHelper.isArabic()) reason.labelAr else reason.labelEn
                }
                AppText(
                    stringResource(R.string.beam_crack_width) + ": " + text,
                    fontSize = AppFontSize.Small,
                    color = if (cw.isSafe) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // Side (skin) reinforcement in the four states the design layer distinguishes. NOT_COMPUTED prints
            // nothing: a result that never asked the code says nothing about side bars, and an absence is not an
            // answer. Both the bars row and the none row carry the clause, because a verdict without its clause is one
            // a reader can only trust or doubt.
            when (result.sideReinforcement.state) {
                com.civileg.app.domain.calculations.utils.CalculatorEngine.SideReinforcementState.NOT_COMPUTED -> Unit
                com.civileg.app.domain.calculations.utils.CalculatorEngine.SideReinforcementState.NONE_REQUIRED -> {
                    ResultRow(
                        stringResource(R.string.beam_side_reinforcement),
                        stringResource(R.string.beam_side_reinforcement_none, result.sideReinforcement.clause)
                    )
                    if (result.sideReinforcement.basisNote.isNotBlank()) {
                        AppText(
                            BeamNoteArabic.sideReinforcementBasis(result.sideReinforcement.basisNote),
                            fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                com.civileg.app.domain.calculations.utils.CalculatorEngine.SideReinforcementState.NOT_ISSUED ->
                    ResultRow(
                        stringResource(R.string.beam_side_reinforcement),
                        stringResource(
                            R.string.beam_side_reinforcement_not_issued,
                            result.sideReinforcement.notIssuedReason
                        )
                    )
                com.civileg.app.domain.calculations.utils.CalculatorEngine.SideReinforcementState.ISSUED -> {
                    ResultRow(
                        stringResource(R.string.beam_side_reinforcement),
                        stringResource(
                            R.string.beam_side_reinforcement_bars,
                            result.sideReinforcement.barsPerFace,
                            result.sideReinforcement.diameterMm,
                            result.sideReinforcement.spacingMm,
                            result.sideReinforcement.extentMm,
                            result.sideReinforcement.clause
                        )
                    )
                    if (result.sideReinforcement.basisNote.isNotBlank()) {
                        AppText(
                            BeamNoteArabic.sideReinforcementBasis(result.sideReinforcement.basisNote),
                            fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            result.shearCodeReview?.let { review ->
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                AppText(stringResource(R.string.beam_shear_checks_format, BeamNoteArabic.basis(review.basis)), fontWeight = FontWeight.Bold)
                review.checks.forEach { check ->
                    // A statement row says where the section is and carries no verdict, so it prints no PASS or FAIL:
                    // the demand it reports is compared by the rows above it.
                    if (check.informational) {
                        AppText(stringResource(R.string.beam_shear_statement_row_format, BeamNoteArabic.checkName(check.name), check.numbers, check.clause), fontSize = AppFontSize.Small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (check.redesign.isNotBlank()) AppText(BeamNoteArabic.redesign(check.redesign), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        AppText(stringResource(R.string.beam_shear_check_row_format, stringResource(if (check.passed) R.string.pass else R.string.fail), BeamNoteArabic.checkName(check.name), check.numbers, check.clause), fontSize = AppFontSize.Small,
                            color = if(check.passed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                        if (!check.passed) AppText(BeamNoteArabic.redesign(check.redesign), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (!result.codeAcceptanceComplete) AppText(stringResource(R.string.beam_result_not_acceptance), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.error)
            }

            BeamNotesCard(
                warnings = result.warnings,
                notes = result.codeNotes,
                preliminary = !result.codeAcceptanceComplete
            )
        }
    }
}

/**
 * The beam page's notes, collapsed.
 *
 * The engine's notes are English and belong to the exports; [BeamNoteArabic] turns each one into the
 * Arabic the page shows and drops the lines that carry nothing but a clause number. Closed, the card
 * carries the count of unresolved items and whether the result is preliminary, so the page says what is
 * outstanding without spending half a screen on it. Open, every note is there, in the same order, with
 * nothing merged and nothing softened.
 */
@Composable
private fun BeamNotesCard(warnings: List<String>, notes: List<String>, preliminary: Boolean) {
    val warningsAr = remember(warnings) { BeamNoteArabic.notes(warnings) }
    val notesAr = remember(notes) { BeamNoteArabic.notes(notes) }
    if (warningsAr.isEmpty() && notesAr.isEmpty() && !preliminary) return
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
    // This card IS the app's collapsed-note control, lifted to SharedComponents so the other pages use the same one
    // instead of growing a second affordance beside it. Its own behaviour is unchanged: nothing to say, nothing drawn;
    // closed it shows the count and the preliminary flag; open it lists every note.
    AppCollapsedNotes(
        title = stringResource(R.string.beam_notes_title),
        summary = if (warningsAr.isEmpty()) stringResource(R.string.beam_notes_none)
        else stringResource(R.string.beam_notes_unresolved, warningsAr.size),
        flag = if (preliminary) stringResource(R.string.beam_notes_preliminary) else null,
        notes = warningsAr.map { "\u2022 $it" } + notesAr.map { "\u2022 $it" }
    )
}

@Composable
private fun BeamFormulasCard() {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))) {
        Column(modifier = Modifier.padding(12.dp)) {
            FormulaItem(stringResource(R.string.beam_eq_1))
            FormulaItem(stringResource(R.string.beam_eq_2))
            FormulaItem(stringResource(R.string.beam_eq_3))
            FormulaItem(stringResource(R.string.beam_eq_4))
            FormulaItem(stringResource(R.string.beam_eq_5))
        }
    }
}

@Composable
private fun SectionHeader(title: String, iconRes: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(id = iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(8.dp))
        AppText(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BeamInputField(value: String, label: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun BentUpRows(bent: com.civileg.app.domain.calculations.beam.BeamBentUpBars.Result?) {
    if (bent == null) return
    AppText(stringResource(R.string.beam_bent_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
    when (bent.status) {
        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED -> {
            ResultRow(stringResource(R.string.beam_bent_title), stringResource(R.string.beam_bent_bars_format, bent.bentBars.size, bent.barDiaMm.toInt(), bent.angleDeg.toInt()))
            bent.bentBars.forEach { bar ->
                AppText(stringResource(R.string.beam_bent_crossing_format, "%.0f".format(Locale.US, bar.midDepthMm)), fontSize = AppFontSize.Small)
            }
            // The bars sit at one end of a propped cantilever and at both ends of the other cases, so the label follows the result.
            ResultRow(
                stringResource(
                    if (bent.ends == com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY) R.string.beam_bent_shear_label_fixed
                    else R.string.beam_bent_shear_label
                ),
                stringResource(R.string.beam_bent_shear_format, bent.shearKn)
            )
            if (bent.capGoverned) AppText(stringResource(R.string.beam_bent_cap_note), fontSize = AppFontSize.Tiny)
            ResultRow(stringResource(R.string.beam_bent_anchorage_label), stringResource(R.string.beam_bent_anchorage_format, Math.ceil(bent.anchorageBeyondAxisMm).toInt()))
            AppText(BeamNoteArabic.bentBasis(bent), fontSize = AppFontSize.Tiny)
            AppText(stringResource(R.string.beam_bent_stirrups_note), fontSize = AppFontSize.Tiny)
        }
        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.NONE_POSSIBLE ->
            // The engine's own cause (bar count, bars the moment needs, section depth) says what to change; the
            // generic rule line is the fallback for a cause nobody has worded yet.
            AppText(BeamNoteArabic.note(bent.reason) ?: stringResource(R.string.beam_bent_none), fontSize = AppFontSize.Small)
        com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.NOT_APPLICABLE ->
            // The refusal is the engine's and per case: a cantilever and a hand-entered moment are refused for different reasons.
            AppText(BeamNoteArabic.note(bent.reason) ?: bent.reason, fontSize = AppFontSize.Small)
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, fontSize = AppFontSize.Body)
        AppText(value, fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body)
    }
}
}

@Composable
private fun FormulaItem(formula: String) {
    com.civileg.app.ui.components.AppTextBlock(
        text = formula,
        fontFamily = FontFamily.Monospace,
        fontSize = AppFontSize.Small,
        modifier = Modifier.padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.secondary
    )
}

/**
 * What the page shows when there is no sheet. It is a sentence, not a second drawing: the Compose drawing that used
 * to sit here was a sheet the export never had, it was laid out in proportions of whatever canvas it got, and nothing
 * checked it - so the page could show a beam sheet that overlapped itself while the DXF beside it was clean.
 */
@androidx.compose.runtime.Composable
private fun NoBeamSheetNote(reason: com.civileg.app.viewmodel.BeamViewModel.SheetUnavailable?) {
    AppText(
        androidx.compose.ui.res.stringResource(
            when (reason) {
                com.civileg.app.viewmodel.BeamViewModel.SheetUnavailable.NO_BOTTOM_BARS -> com.civileg.app.R.string.beam_sheet_no_bottom_bars
                com.civileg.app.viewmodel.BeamViewModel.SheetUnavailable.NO_SPAN -> com.civileg.app.R.string.beam_sheet_no_span
                com.civileg.app.viewmodel.BeamViewModel.SheetUnavailable.NO_COVER -> com.civileg.app.R.string.beam_sheet_no_cover
                else -> com.civileg.app.R.string.beam_sheet_no_result
            }
        ),
        fontSize = AppFontSize.Small,
        color = androidx.compose.ui.graphics.Color(0xAAFFFFFF),
        modifier = androidx.compose.ui.Modifier.padding(16.dp)
    )
}
