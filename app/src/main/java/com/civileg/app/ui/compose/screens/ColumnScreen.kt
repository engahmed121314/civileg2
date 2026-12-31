package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.compose.components.localizedEngineNote
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.compose.validation.FormErrorSummary
import com.civileg.app.ui.compose.validation.ValidatedNumberField
import com.civileg.app.ui.compose.validation.rememberFormValidationState
import com.civileg.app.ui.compose.validation.scrollItemToCenter
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect

import kotlin.math.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import com.civileg.app.viewmodel.ProjectViewModel
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.civileg.app.db.Project
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.ValidationNotes
import com.civileg.app.domain.calculations.column.ColumnBarPlacement
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.column.ColumnShape
import com.civileg.app.viewmodel.ColumnViewModel
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.ColumnSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.ui.compose.components.drawings.columnDrawingSummary
import com.civileg.app.ui.compose.components.drawings.ProfessionalColumnDrawing
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.BarInfo
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.compose.components.ValidationWarningsCard
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import com.civileg.app.domain.entities.StirrupZone
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnScreen(
    viewModel: ColumnViewModel = hiltViewModel(),
    projectViewModel: ProjectViewModel = hiltViewModel(),
    projectId: Long = -1L,
    /** The plan element this page was opened from, or -1 when it was opened on its own. */
    elementId: Int = -1,
    /**
     * Land the page on the biaxial moment inputs. The hub's "Biaxial Column Design" card opens this page through
     * [AppScreen.ColumnDesignBiaxial] and sets this, because the biaxial interaction card only exists once a design
     * with moments has run: on a fresh page the four moment fields are the only part of it that is about biaxial, and
     * a card that promised the biaxial design has to land on the thing that makes one.
     */
    startAtMoments: Boolean = false,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val boqRows by viewModel.boqRows.collectAsState()
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    // Opened from the plan: the element's type fills the size, the materials and the code before the engineer touches
    // anything. The load is not filled, and the page says so rather than carrying a number that does not mean here
    // what it means on the plan.
    LaunchedEffect(elementId) {
        if (elementId >= 0) {
            viewModel.prefillFromPlan(projectId, elementId)
            snackbarHostState.showSnackbar(
                context.getString(R.string.column_prefilled_from_plan_note),
                duration = SnackbarDuration.Long
            )
        }
    }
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

    val form = rememberFormValidationState()
    val listState = rememberLazyListState()
    // Resolve validation targets by stable LazyColumn keys. Conditional code/result cards can
    // change positions without changing which row owns each field.
    val fieldItemKey = mapOf(
        "width" to "column_dimensions", "depth" to "column_dimensions",
        "fcu" to "column_materials", "fy" to "column_materials",
        "deadLoad" to "column_applied_loads", "liveLoad" to "column_applied_loads",
        "height" to "column_height",
        "mxD" to "column_moments_x", "mxL" to "column_moments_x",
        "myD" to "column_moments_y", "myL" to "column_moments_y",
        "manualNumBars" to "column_rebar", "preferredDiameter" to "column_rebar"
    )
    // Every failed Design attempt (button, economy/safe, code, load combination, rebar update)
    // arrives here: show the reasons, scroll the first bad field to the middle and focus it.
    LaunchedEffect(uiState.validationTick) {
        val v = uiState.validation
        if (v != null) {
            form.apply(v)
            form.focusFirstInvalid(v) { id ->
                fieldItemKey[id]?.let { listState.scrollItemToCenter(it) }
            }
        } else form.clearAll()
    }
    // One scroll, on the first composition, and only when the page was opened for it. scrollItemToCenter walks the
    // lazy list by its stable keys, so it does not depend on the moments item being composed yet - which is the way a
    // plain animateScrollToItem(index) would have failed silently on a list whose items above it are conditional.
    LaunchedEffect(startAtMoments) {
        if (startAtMoments) listState.scrollItemToCenter("column_moments_x")
    }
    var showSaveDialog by remember { mutableStateOf(false) }
    var selectedProjectId by remember { mutableLongStateOf(projectId) }
    val columnDefaultName = stringResource(R.string.column_default_name)
    var designName by remember { mutableStateOf(columnDefaultName) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.screen_column_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.reset() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset")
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
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(2.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        DesignCodeSelector(
                            selectedCode = uiState.designCode,
                            onCodeSelected = { viewModel.updateDesignCode(it) }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        LoadCombinationSelector(
                            selected = uiState.loadCombination,
                            code = uiState.designCode,
                            onSelected = { viewModel.updateLoadCombination(it) }
                        )
                        
                        AppText(
                            text = loadComboLabel(uiState.loadCombination),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
            
            item { SectionHeader(stringResource(R.string.column_section_props), R.drawable.ic_column) }
            
            item(key = "column_shape") {
                // The shape the section is designed as. A circular column has one dimension, and every branch behind this
                // page - the engine's area, its radius of gyration, the bar layout, the section drawing and the quantities
                // - already takes it: until this control existed none of them could be reached.
                AppText(stringResource(R.string.column_section_shape), style = MaterialTheme.typography.labelMedium)
                ChipRow {
                    // Every chip here is a section the page can enter and hand to a design. There is no chip for a shape
                    // whose dimensions the page cannot take, because a control that cannot be used is a row that says
                    // nothing true. The shape is written by name and the old boolean with it, so a project saved before
                    // the name existed keeps the section it was saved with.
                    FilterChip(
                        selected = uiState.shape == ColumnShape.RECTANGULAR,
                        onClick = { viewModel.updateInputs(columnShape = ColumnShape.RECTANGULAR.storedName) },
                        label = { Text(stringResource(R.string.rectangular), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = uiState.shape == ColumnShape.CIRCULAR,
                        onClick = { viewModel.updateInputs(columnShape = ColumnShape.CIRCULAR.storedName) },
                        label = { Text(stringResource(R.string.circular), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = uiState.shape == ColumnShape.TEE,
                        onClick = { viewModel.updateInputs(columnShape = ColumnShape.TEE.storedName) },
                        label = { Text(stringResource(R.string.tee_section), style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = uiState.shape == ColumnShape.ELL,
                        onClick = { viewModel.updateInputs(columnShape = ColumnShape.ELL.storedName) },
                        label = { Text(stringResource(R.string.ell_section), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            // A T and an L have their own fields below, so the two-side row belongs to the shapes that have two sides.
            // A record whose stored name this app does not know shows no dimension row at all: nothing is entered for a
            // section the app cannot name.
            if (uiState.shape == ColumnShape.RECTANGULAR || uiState.shape == ColumnShape.CIRCULAR) {
                item(key = "column_dimensions") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // One side for a circle: the field is the diameter and the depth field is not shown, because a
                        // second side the design ignores is an input the user cannot see the effect of.
                        ValidatedNumberField(form, "width", uiState.width,
                            stringResource(if (uiState.shape == ColumnShape.CIRCULAR) R.string.column_diameter_hint else R.string.section_width_b_mm),
                            { form.clear("width"); viewModel.updateInputs(width = it) }, Modifier.weight(1f))
                        if (uiState.shape == ColumnShape.RECTANGULAR) {
                            ValidatedNumberField(form, "depth", uiState.depth, stringResource(R.string.column_depth_t_mm), { form.clear("depth"); viewModel.updateInputs(depth = it) }, Modifier.weight(1f))
                        }
                    }
                }
            }

            if (uiState.shape == ColumnShape.TEE) {
                // A T is a flange over a web: four numbers, and all four are needed - a flange width with no web depth is
                // not a T, and there is no default that would make it one.
                item(key = "column_tee_dimensions") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "flangeWidth", uiState.flangeWidth, stringResource(R.string.column_flange_width_mm), { form.clear("flangeWidth"); viewModel.updateInputs(flangeWidth = it) }, Modifier.weight(1f))
                        ValidatedNumberField(form, "flangeThickness", uiState.flangeThickness, stringResource(R.string.column_flange_thickness_mm), { form.clear("flangeThickness"); viewModel.updateInputs(flangeThickness = it) }, Modifier.weight(1f))
                    }
                }
                item(key = "column_tee_web_dimensions") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "webWidth", uiState.webWidth, stringResource(R.string.column_web_width_mm), { form.clear("webWidth"); viewModel.updateInputs(webWidth = it) }, Modifier.weight(1f))
                        ValidatedNumberField(form, "webDepth", uiState.webDepth, stringResource(R.string.column_web_depth_mm), { form.clear("webDepth"); viewModel.updateInputs(webDepth = it) }, Modifier.weight(1f))
                    }
                }
            }

            if (uiState.shape == ColumnShape.ELL) {
                // An L is two legs of one thickness: the overall leg width and leg depth plus that thickness.
                item(key = "column_ell_dimensions") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "legWidth", uiState.legWidth, stringResource(R.string.column_leg_width_mm), { form.clear("legWidth"); viewModel.updateInputs(legWidth = it) }, Modifier.weight(1f))
                        ValidatedNumberField(form, "legDepth", uiState.legDepth, stringResource(R.string.column_leg_depth_mm), { form.clear("legDepth"); viewModel.updateInputs(legDepth = it) }, Modifier.weight(1f))
                    }
                }
                item(key = "column_ell_thickness") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValidatedNumberField(form, "legThickness", uiState.legThickness, stringResource(R.string.column_leg_thickness_mm), { form.clear("legThickness"); viewModel.updateInputs(legThickness = it) }, Modifier.weight(1f))
                    }
                }
            }

            item(key = "column_materials") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("row_column_materials")) {
                    ValidatedNumberField(form, "fcu", uiState.fcu, stringResource(R.string.column_fcu_label), { form.clear("fcu"); viewModel.updateInputs(fcu = it) }, Modifier.weight(1f))
                    ValidatedNumberField(form, "fy", uiState.fy, stringResource(R.string.column_fy_label), { form.clear("fy"); viewModel.updateInputs(fy = it) }, Modifier.weight(1f))
                }
            }

            item { SectionHeader(stringResource(R.string.column_applied_loads), R.drawable.ic_design) }
            
            item(key = "column_applied_loads") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "deadLoad", uiState.deadLoad, stringResource(R.string.column_dead_load_d), { form.clear("deadLoad"); viewModel.updateInputs(deadLoad = it) }, Modifier.weight(1f))
                    ValidatedNumberField(form, "liveLoad", uiState.liveLoad, stringResource(R.string.column_live_load_l), { form.clear("liveLoad"); viewModel.updateInputs(liveLoad = it) }, Modifier.weight(1f))
                }
            }

            item(key = "column_height") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "height", uiState.height, stringResource(R.string.column_height_label), { form.clear("height"); viewModel.updateInputs(height = it) }, Modifier.weight(1f))
                }
            }

            item {
                // Inclination from vertical. 0 is a vertical column, and the engine then computes exactly what it computed
                // before this input existed. For an inclined member the axial load entered here is the VERTICAL load and the
                // height is the VERTICAL clear height: the engine resolves both onto the axis and prints what it did.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        ValidatedNumberField(form, "inclinationDeg", uiState.inclinationDeg, stringResource(R.string.column_inclination_label), { form.clear("inclinationDeg"); viewModel.updateInputs(inclinationDeg = it) })
                        ValidatedNumberField(form, "horizontalKn", uiState.horizontalKn, stringResource(R.string.column_horizontal_load_label), { form.clear("horizontalKn"); viewModel.updateInputs(horizontalKn = it) })
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .toggleable(value = uiState.leanAgainstH, role = Role.Switch, onValueChange = { viewModel.updateInputs(leanAgainstH = it) })
                                .padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                AppText(stringResource(R.string.column_lean_label), style = MaterialTheme.typography.labelLarge)
                                AppText(stringResource(R.string.column_lean_sub), style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(checked = uiState.leanAgainstH, onCheckedChange = null)
                        }
                    }
                }
            }

            // The inclined column is not in the code: chapter 6 is written for the vertical column, so every reading this
            // page makes to design an inclined member is stated here, under the inclination input and above the results, and
            // only when the member is inclined. At 0 degrees the block is never composed and the vertical page is unchanged.
            if ((uiState.inclinationDeg.toDoubleOrNull() ?: 0.0) > 0.0) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(
                                stringResource(R.string.column_assumptions_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            AssumptionLine(1, R.string.column_assumption_1)
                            AssumptionLine(2, R.string.column_assumption_2)
                            AssumptionLine(3, R.string.column_assumption_3)
                            AssumptionLine(4, R.string.column_assumption_4)
                            AssumptionLine(5, R.string.column_assumption_5)
                            AssumptionLine(6, R.string.column_assumption_6)
                            AssumptionLine(7, R.string.column_assumption_7)
                        }
                    }
                }
            }

            item(key = "column_moments_x") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "mxD", uiState.mxD, stringResource(R.string.column_moment_mx_dead), { form.clear("mxD"); viewModel.updateInputs(mxD = it) }, Modifier.weight(1f))
                    ValidatedNumberField(form, "mxL", uiState.mxL, stringResource(R.string.column_moment_mx_live), { form.clear("mxL"); viewModel.updateInputs(mxL = it) }, Modifier.weight(1f))
                }
            }

            item(key = "column_moments_y") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ValidatedNumberField(form, "myD", uiState.myD, stringResource(R.string.column_moment_my_dead), { form.clear("myD"); viewModel.updateInputs(myD = it) }, Modifier.weight(1f))
                    ValidatedNumberField(form, "myL", uiState.myL, stringResource(R.string.column_moment_my_live), { form.clear("myL"); viewModel.updateInputs(myL = it) }, Modifier.weight(1f))
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize().toggleable(value = uiState.isSeismic, role = Role.Switch, onValueChange = { viewModel.updateInputs(isSeismic = it) })
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AppText(stringResource(R.string.column_seismic_confinement_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            AppText(stringResource(R.string.column_seismic_confinement_sub), style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = uiState.isSeismic,
                            onCheckedChange = null
                        )
                    }
                }
            }

            item {
                // The bracing condition is an input on every code, not only on ECP. ACI 318 and SBC 304 form their
                // effective length as k = 1.0 for a nonsway frame with Cm = 1.0, and both of those are answers to this
                // question, so the engine refuses the column without it instead of taking the favourable answer for the
                // engineer. The end conditions and the out-of-plane length are ECP 6-4-5 inputs, so they stay on the ECP
                // side of the branch. No default on purpose: a default bracing condition is a design decision, and a
                // blank one means the column is not designed until it is entered.
                run {
                    val ecpSlenderness = uiState.designCode == DesignCode.ECP
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(
                                stringResource(if (ecpSlenderness) R.string.column_slenderness_title else R.string.column_bracing_title),
                                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
                            )
                            AppText(
                                stringResource(if (ecpSlenderness) R.string.column_slenderness_required else R.string.column_bracing_required),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(Modifier.height(8.dp))
                            AppText(stringResource(R.string.column_bracing), style = MaterialTheme.typography.labelMedium)
                            ChipRow {
                                FilterChip(
                                    selected = uiState.bracing == "BRACED",
                                    onClick = { viewModel.updateBracing(if (uiState.bracing == "BRACED") "" else "BRACED") },
                                    label = { AppText(stringResource(R.string.column_bracing_braced), fontSize = AppFontSize.Caption) }
                                )
                                FilterChip(
                                    selected = uiState.bracing == "UNBRACED",
                                    onClick = { viewModel.updateBracing(if (uiState.bracing == "UNBRACED") "" else "UNBRACED") },
                                    label = { AppText(stringResource(R.string.column_bracing_unbraced), fontSize = AppFontSize.Caption) }
                                )
                            }
                            // SBC 304 / ACI 318 6.2.5: the braced limit is 34 + 12(M1/M2) capped at 40, so the
                            // end-moment ratio is what tells a double-curvature column apart from a single-curvature
                            // one. Keyboard type is Text and not Decimal because the value is signed: single
                            // curvature is negative, and a Decimal keyboard has no minus key on Android.
                            if (!ecpSlenderness && uiState.bracing == "BRACED") {
                                Spacer(Modifier.height(8.dp))
                                AppText(stringResource(R.string.column_end_moment_ratio_label), style = MaterialTheme.typography.labelMedium)
                                OutlinedTextField(
                                    value = uiState.endMomentRatio,
                                    onValueChange = { viewModel.updateEndMomentRatio(it) },
                                    label = { AppText(stringResource(R.string.column_end_moment_ratio_hint)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (ecpSlenderness) {
                                Spacer(Modifier.height(8.dp))
                                AppText(stringResource(R.string.column_end_condition), style = MaterialTheme.typography.labelMedium)
                                ChipRow {
                                    listOf(
                                        "FIXED_FIXED" to R.string.column_end_fixed_fixed,
                                        "FIXED_PINNED" to R.string.column_end_fixed_pinned,
                                        "PINNED_PINNED" to R.string.column_end_pinned_pinned
                                    ).forEach { (key, labelRes) ->
                                        FilterChip(
                                            selected = uiState.endCondition == key,
                                            onClick = { viewModel.updateEndCondition(if (uiState.endCondition == key) "" else key) },
                                            label = { AppText(stringResource(labelRes), fontSize = AppFontSize.Caption) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                AppText(stringResource(R.string.column_slenderness_alpha_note), style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.height(8.dp))
                                // The out-of-plane direction is COMPUTED, not asked for: with nothing declared there the
                                // member's own length is what it has, and the result row says so in words. This field
                                // exists for the engineer who knows the direction is braced at some other height; it is
                                // not a required input.
                                AppText(stringResource(R.string.column_he_out_of_plane_label), style = MaterialTheme.typography.labelMedium)
                                OutlinedTextField(
                                    value = uiState.heOutOfPlane,
                                    onValueChange = { viewModel.updateHeOutOfPlane(it) },
                                    label = { AppText(stringResource(R.string.column_he_out_of_plane_hint)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                // beta_dns, 6.6.4.4.4: the sustained share of the factored axial load. It divides (EI)eff,
                                // so it changes the second-order moment on every slender column. 1.0 is the conservative
                                // end and the value the engine used before this field existed; a designer who knows the
                                // sustained share can lower it, and the result prints which value it used.
                                AppText(stringResource(R.string.column_beta_dns_label), style = MaterialTheme.typography.labelMedium)
                                OutlinedTextField(
                                    value = uiState.betaDns,
                                    onValueChange = { viewModel.updateBetaDns(it) },
                                    label = { AppText(stringResource(R.string.column_beta_dns_hint)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item {
                // ECP cover: the class of the tension surface and the environment row, both from the print. Each chip
                // carries the condition the table states, because that is what the engineer is choosing between, and
                // the answer prints the table and the row it read. No default is preselected: a class nobody chose is a
                // fabricated input, and on a cover it stays silent because 40 mm looks plausible.
                if (uiState.designCode == DesignCode.ECP) {
                    val exposureClasses = com.civileg.app.domain.calculations.exposure.EcpExposureClass.entries
                    val durabilityTables = com.civileg.app.domain.calculations.exposure.EcpDurabilityTable.entries
                    val durabilityRows = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.entries
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(stringResource(R.string.column_cover_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            AppText(stringResource(R.string.column_cover_sub), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(8.dp))
                            AppText(stringResource(R.string.column_cover_class), style = MaterialTheme.typography.labelMedium)
                            ChipRow {
                                exposureClasses.forEach { cls ->
                                    val key = cls.number.toString()
                                    FilterChip(
                                        selected = uiState.ecpExposureClass == key,
                                        onClick = { viewModel.updateEcpExposureClass(if (uiState.ecpExposureClass == key) "" else key) },
                                        label = { AppText("${cls.number} - ${cls.labelEn} / ${cls.labelAr}", fontSize = AppFontSize.Caption) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            AppText(stringResource(R.string.column_cover_environment), style = MaterialTheme.typography.labelMedium)
                            durabilityTables.forEach { table ->
                                AppText("Table ${table.number}: ${table.titleEn} / ${table.titleAr}", style = MaterialTheme.typography.labelSmall)
                                ChipRow {
                                    durabilityRows.filter { it.table == table }.forEach { row ->
                                        FilterChip(
                                            selected = uiState.ecpDurabilityRow == row.name,
                                            onClick = { viewModel.updateEcpDurabilityRow(if (uiState.ecpDurabilityRow == row.name) "" else row.name) },
                                            label = { AppText("${row.labelEn} - ${row.coverMm.toInt()} mm / ${row.labelAr}", fontSize = AppFontSize.Caption) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            uiState.result?.let { result ->
                                val row = result.coverRow
                                val coverMm = result.coverMm
                                // Row and number are written together: the column result sets coverMm,
                                // coverTable and coverRow from one cover read (CalculatorEngine:2827-2834),
                                // so a row with no number is a record saved before those fields existed.
                                // It prints nothing rather than "0 mm": no table gives a zero cover.
                                if (row != null && coverMm != null) {
                                    Spacer(Modifier.height(6.dp))
                                    AppText(
                                        stringResource(R.string.column_cover_answer) + " " +
                                            "${coverMm.toInt()} mm - ${result.coverTable}: $row",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                // Where the column sits. This is the one input on the page that sets the maximum longitudinal steel of
                // ECP 203-2025 6-4-7 (أ): 4 per cent of Ag at an interior column, 5 at an edge and 6 at a corner. No
                // position is preselected, because the limit is the number this choice changes and a limit taken from a
                // position nobody entered is the one number on the page the engineer cannot see. Left blank the interior
                // limit applies, which is the strictest of the three, and the notes on the result say that is what
                // happened. ACI 318 and SBC 304 carry no such table, so the card is not shown for them.
                if (uiState.designCode == DesignCode.ECP) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            AppText(stringResource(R.string.column_position_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            AppText(stringResource(R.string.column_position_sub), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(8.dp))
                            ChipRow {
                                listOf(
                                    "INTERIOR" to R.string.column_position_interior,
                                    "EDGE" to R.string.column_position_edge,
                                    "CORNER" to R.string.column_position_corner
                                ).forEach { (key, labelRes) ->
                                    FilterChip(
                                        selected = uiState.columnPosition == key,
                                        onClick = { viewModel.updateColumnPosition(if (uiState.columnPosition == key) "" else key) },
                                        label = { AppText(stringResource(labelRes), fontSize = AppFontSize.Caption) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            AppText(stringResource(R.string.column_position_hint), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // The design did not run because the page has not been told one of the two slenderness choices. Built from
            // string resources, so it reads in the user's language, and it names the choice that is missing rather than
            // saying the design failed.
            if (uiState.missingSlendernessInputs.isNotEmpty()) {
                item {
                    val inputs = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
                    val bracingLabel = stringResource(R.string.column_slenderness_missing_bracing)
                    val endConditionLabel = stringResource(R.string.column_slenderness_missing_end_condition)
                    AppText(
                        text = inputs.describe(
                            keys = uiState.missingSlendernessInputs,
                            label = { if (it == inputs.KEY_BRACING) bracingLabel else endConditionLabel },
                            joiner = stringResource(R.string.column_slenderness_missing_join),
                            prefix = stringResource(R.string.column_slenderness_required_prefix),
                            suffix = stringResource(R.string.column_slenderness_required_suffix)
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().testTag("column_slenderness_required")
                    )
                }
            }

            item {
                FormErrorSummary(form)
                AppButton(
                    label = stringResource(R.string.column_design_now),
                    onClick = { viewModel.calculateManual() },
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.Bold,
                    icon = Icons.Default.Calculate
                )
            }

            // Calculation failures that produce no result (e.g. no valid bar layout fits the
            // section) land in uiState.errors; without this block the tap looked dead.
            if (uiState.errors.isNotEmpty()) {
                item {
                    AppText(
                        text = uiState.errors.joinToString("\n"),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().testTag("column_calc_errors")
                    )
                }
            }

            uiState.result?.let { result ->
                val solvedHeightM = uiState.solvedHeightM ?: return@let
                // The member the design was made for. An inclined column is longer than the storey it spans by
                // 1/cos(theta), and the quantities are priced on that length: the elevation draws the storey height
                // otherwise, a shorter member than the one the design is for.
                val drawnMemberHeightMm = if (result.axisLengthMm > 0.0) result.axisLengthMm else solvedHeightM * 1000.0
                item { SectionHeader(stringResource(R.string.column_results_economy), R.drawable.ic_calculator) }
                
                item {
                    // The ratio the page prints, which is not always the engine's field: when the engine marked the
                    // value as a stand-in - no capacity to divide by - there is no ratio and this is null. The row then
                    // says n/a and names the check, and the ring stays empty, instead of a green 0% or a red 200% that
                    // nobody measured.
                    val shownRatio = UtilizationDisplay.displayRatio(result)
                    val notMeasured = shownRatio == null
                    // The comparisons below read a plain Double; the null case is carried by notMeasured, not by a
                    // sentinel value, so no branch can be reached by a number nobody measured.
                    val ratio = shownRatio ?: 0.0
                    val ecoColor = when {
                        notMeasured -> MaterialTheme.colorScheme.onSurfaceVariant
                        ratio > 1.0 -> MaterialTheme.colorScheme.error
                        ratio > 0.9 -> MaterialTheme.colorScheme.tertiary
                        ratio > 0.4 -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.secondary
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
                                            if (notMeasured) Icons.Default.Info
                                            else if (ratio <= 1.0) Icons.Default.Verified 
                                            else Icons.Default.Dangerous, 
                                            contentDescription = null, 
                                            tint = ecoColor
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        AppText(
                                            if (notMeasured) stringResource(R.string.utilization_not_measured)
                                            else if (ratio > 1.0) stringResource(R.string.column_section_unsafe)
                                            else if (ratio > 0.9) stringResource(R.string.section_high_utilization)
                                            else if (ratio > 0.4) stringResource(R.string.column_section_ideal)
                                            else stringResource(R.string.column_section_large),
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
                                        targetValue = UtilizationDisplay.ringProgress(result),
                                        animationSpec = tween(1000), label = ""
                                    )
                                    CircularProgressIndicator(
                                        progress = { animatedRatio },
                                        modifier = Modifier.size(60.dp),
                                        strokeWidth = 6.dp,
                                        color = if (result.isSafe && !result.assessmentComplete) Color(0xFF757575) else ecoColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    AppText(
                                        shownRatio?.let { "${(it * 100).toInt()}%" } ?: "n/a",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = AppFontSize.Small
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    val columnNotes = ValidationNotes.of(uiState.validationReport)
                    if (!columnNotes.isEmpty) ValidationWarningsCard(columnNotes)
                }

                // The sway case is a property of the inputs the reader chose, not of the numbers, so it is read here
                // where the page still holds them: on ACI and SBC an unbraced column is the sway case, and the engine
                // forms the nonsway magnifier only. Passing it in keeps the card's own signature honest - it is still
                // a function of the result plus one fact about the question that produced it.
                item {
                    ColumnResultCard(
                        result,
                        swayNotDesigned = uiState.designCode != DesignCode.ECP && uiState.bracing == "UNBRACED"
                    )
                }

                item {
                    AppText(
                        com.civileg.app.domain.calculations.column.ColumnOutputModel.bbsStatus(result),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (boqRows.isNotEmpty()) {
                    item { BoqTableCard(boqRows, title = stringResource(R.string.column_boq_title)) }
                }

                if ((result.mx != 0.0 || result.my != 0.0) && !result.pmCurves.isEmpty) {
                    item {
                        AppText(stringResource(R.string.column_biaxial_interaction_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        com.civileg.app.ui.compose.components.charts.BiaxialInteractionChart(
                            // The curves come from the result, built by the code's own diagram generator. The page has
                            // no lists of its own to hand over: an emptyList here is what left this card blank.
                            curves = result.pmCurves,
                            appliedMx = result.mx,
                            appliedMy = result.my,
                            appliedP = result.appliedAxial,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                item(key = "column_design_options") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppButton(
                            label = stringResource(R.string.column_economy_option),
                            onClick = { viewModel.applyEconomicalDesign() },
                            modifier = Modifier.weight(1f),
                            fontSize = AppFontSize.Small
                        )
                        AppButton(
                            label = stringResource(R.string.column_safest_option),
                            onClick = { viewModel.applySafetyDesign() },
                            modifier = Modifier.weight(1f),
                            style = AppButtonStyle.Secondary,
                            fontSize = AppFontSize.Small
                        )
                    }
                }

                item(key = "column_rebar") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().toggleable(value = uiState.autoOptimize, role = Role.Switch, onValueChange = { viewModel.updateAutoOptimize(it) })
                            ) {
                                AppText(stringResource(R.string.column_custom_rebar), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = uiState.autoOptimize,
                                    onCheckedChange = null,
                                    thumbContent = { if (uiState.autoOptimize) Icon(Icons.Default.Check, null, modifier = Modifier.size(12.dp)) }
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ValidatedNumberField(
                                    form, "manualNumBars",
                                    if (uiState.autoOptimize && uiState.manualNumBars.isEmpty()) result.reinforcement.numBars.toString() else uiState.manualNumBars,
                                    stringResource(R.string.column_num_bars_label),
                                    { form.clear("manualNumBars"); viewModel.updateInputs(manualNumBars = it) },
                                    Modifier.weight(1f)
                                )
                                ValidatedNumberField(form, "preferredDiameter", uiState.preferredDiameter, stringResource(R.string.column_bar_diameter_label), { form.clear("preferredDiameter"); viewModel.updateInputs(preferredDiameter = it) }, Modifier.weight(1f))
                            }
                            uiState.rebarFit?.let { f ->
                                Spacer(Modifier.height(8.dp))
                                f.diameterError?.let { AppText(it, color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Small) }
                                f.countError?.let { AppText(it, color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Small) }
                                AppText(
                                    "Dia ${f.diameter} mm: ${f.countForArea} bars (even) give ${"%.0f".format(f.countForArea * Math.PI * f.diameter * f.diameter / 4.0)} mm2 for the required steel; " +
                                        "at most ${f.maxCountThatFits} fit on the perimeter at ${"%.0f".format(f.minClearMm)} mm clear. " +
                                        "Checked bars: ${f.count} dia ${f.diameter}, ${"%.2f".format(f.ratioPercent)}% of Ag.",
                                    fontSize = AppFontSize.Small
                                )
                                f.notes.forEach { AppText(it, fontSize = AppFontSize.Caption) }
                            }
                            if (uiState.rebarChoiceNote.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                AppText(uiState.rebarChoiceNote, fontSize = AppFontSize.Small, fontWeight = FontWeight.Bold)
                            }
                            if (!uiState.autoOptimize) {
                                Spacer(Modifier.height(8.dp))
                                AppButton(
                                    label = stringResource(R.string.column_update_rebar),
                                    onClick = { viewModel.calculateManual() },
                                    modifier = Modifier.fillMaxWidth(),
                                    style = AppButtonStyle.Secondary
                                )
                            }
                        }
                    }
                }

                item {
                    Column {
                    if (uiState.resultIsStale) {
                        AppText(stringResource(R.string.column_rebar_edits_not_applied), color = MaterialTheme.colorScheme.error, fontSize = AppFontSize.Small)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.pdf_report),
                            // The result's own node: this button is composed inside result?.let, so its
                            // tag says a design ran where a refusal leaves the page with no tag at all.
                            testTag = "column_export_pdf",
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
                            enabled = !uiState.isExporting && !uiState.resultIsStale,
                            loading = uiState.isExporting,
                            icon = Icons.Default.PictureAsPdf
                        )

                        AppButton(
                            label = stringResource(R.string.save),
                            onClick = { showSaveDialog = true },
                            enabled = !uiState.resultIsStale,
                            modifier = Modifier.weight(1f),
                            icon = Icons.Default.Save,
                            containerOverride = MaterialTheme.colorScheme.secondary,
                            contentOverride = onColorFor(MaterialTheme.colorScheme.secondary)
                        )
                    }
                    }
                }

                // Equations are shown only where each line is page-cited from its code edition (ECP 203-2025 scan). SBC/ACI lines are left out until their pages are cited.
                if (uiState.designCode == DesignCode.ECP) {
                    item {
                        AppText(stringResource(R.string.column_equations_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        EngineeringFormulasCard(axialInDomain = result.axialAssessed)
                    }
                }

                item {
                    var selectedViewMode by remember { mutableStateOf(0) }
                    val configuration = LocalConfiguration.current
                    val screenW = configuration.screenWidthDp.dp
                    val wRatio = screenW.value / 360f
                    val drawingHeight = when (selectedViewMode) {
                        1 -> (450 * wRatio).toInt().coerceIn(300, 600)
                        2 -> (450 * wRatio).toInt().coerceIn(300, 600)
                        3 -> (400 * wRatio).toInt().coerceIn(250, 550)
                        else -> (700 * wRatio).toInt().coerceIn(450, 1000)
                    }
                    // View chips on a DXF sheet: الكل = the full sheet, منظور = the elevation with starter hook and lap, قطاع = the cross-section with its mark legend,
                    // حديد = bar shapes and schedule. Each part is the same drawing code as the full sheet, so every chip equals the calculation.
                    val views = remember(uiState.result, uiState.resultIsStale) { viewModel.drawingViews() }
                    // What a chip cannot draw from the data is said in words, not guessed.
                    val notDrawn: String? = when {
                        views == null -> null
                        // A circular column's elevation and bar-shapes parts are both drawn from the same sheet code as a
                        // rectangle's, with the tie drawn as the closed ring it is, so no part of a circular column's
                        // drawing is named as absent any more.
                        views.isCircular && selectedViewMode == 1 -> null
                        !views.fullSheet && selectedViewMode == 1 -> stringResource(R.string.column_view_side_not_drawn)
                        !views.fullSheet && selectedViewMode == 3 -> stringResource(R.string.column_view_rebar_not_drawn)
                        else -> null
                    }
                    // Size the card to the fitted part (or the fitted sheet) so no empty dark area is left below it.
                    val fittedHeight = remember(uiState.result, screenW, selectedViewMode, notDrawn) {
                        if (notDrawn != null) 260
                        else viewModel.buildDxfDrawing(context, selectedViewMode)?.let { com.civileg.app.ui.compose.components.drawings.dxfSheetCardHeightDp(it, screenW.value - 32f, 1000) }
                    }
                    Column {
                    InteractiveDrawingScreen(
                        designCode = result.code,
                        onExportDxf = { viewModel.exportToDxf(context) },
                        title = stringResource(R.string.column_drawing_title),
                        subtitle = stringResource(R.string.column_drawing_subtitle),
                        drawingHeightDp = fittedHeight ?: drawingHeight,
                        viewModes = listOf(stringResource(R.string.column_view_all), stringResource(R.string.column_view_side), stringResource(R.string.column_view_section), stringResource(R.string.column_view_rebar)),
                        selectedViewMode = selectedViewMode,
                        onViewModeChanged = { selectedViewMode = it },
                        drawingContent = {
                            run {
                val sheet = androidx.compose.runtime.remember(result, selectedViewMode) { viewModel.buildDxfDrawing(context, selectedViewMode) }
                if (notDrawn != null) Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                    AppText(notDrawn, color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodyMedium)
                }
                else if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else ProfessionalColumnDrawing(
                                designCode = result.code,
                                columnWidth = result.width.toDouble(),
                                columnDepth = result.depth.toDouble(),
                                columnHeight = drawnMemberHeightMm,
                                longitudinalBars = columnBarInfos(
                                    result.width.toDouble(), result.depth.toDouble(),
                                    result.reinforcement.numBars,
                                    result.reinforcement.diameter.toDouble(),
                                    result.columnType.contains("CIRCULAR", ignoreCase = true),
                                    com.civileg.app.domain.calculations.column.ColumnCover.of(result),
                                    // The tie diameter is part of the inset: passed, not defaulted, so the screen and
                                    // the sheet use the designed tie and the same bar centres.
                                    result.stirrups.diameter.toDouble()
                                ),
                                tieDia = result.stirrups.diameter.toDouble(),
                                tieSpacing = result.stirrups.spacing.toDouble(),
                                cover = com.civileg.app.domain.calculations.column.ColumnCover.of(result),
                                isSpiral = false,
                                sectionType = if (result.columnType.contains("CIRCULAR", ignoreCase = true)) "Circular" else "Rectangular",
                                zones = result.stirrups.zones.map { com.civileg.app.domain.entities.StirrupZone(it.name, it.startLocation, it.endLocation, it.spacing, it.numLegs, it.diameter, it.description) },
                                viewMode = selectedViewMode,
                                resultSummary = columnDrawingSummary(result),
                                modifier = Modifier.fillMaxWidth()
                            )
            }
                        }
                    )
                    // A part view hides the review notes of the sheet, so say where they are.
                    if (views != null && selectedViewMode != 0 && notDrawn == null) {
                        AppText(stringResource(R.string.column_view_part_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                    }
                }
            }
        }
        // PDF drawing capture area (invisible, renders at viewMode=0)
        uiState.result?.let { result ->
            val solvedHeightM = uiState.solvedHeightM ?: return@let
            // The member the design was made for. An inclined column is longer than the storey it spans by
            // 1/cos(theta), and the quantities are priced on that length: the elevation draws the storey height
            // otherwise, a shorter member than the one the design is for.
            val drawnMemberHeightMm = if (result.axisLengthMm > 0.0) result.axisLengthMm else solvedHeightM * 1000.0
            ComposeDrawingCaptureUtil.DrawingCaptureArea(
                captureLayer = pdfCaptureLayer,
                widthPx = screenWidthPx,
                heightPx = screenHeightPx
            ) {
                Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                    run {
                val sheet = androidx.compose.runtime.remember(result) { viewModel.buildDxfDrawing(context) }
                if (sheet != null) com.civileg.app.ui.compose.components.drawings.DxfSheetView(sheet, Modifier.fillMaxSize())
                else ProfessionalColumnDrawing(
                        designCode = result.code,
                        columnWidth = result.width.toDouble(),
                        columnDepth = result.depth.toDouble(),
                        columnHeight = drawnMemberHeightMm,
                        longitudinalBars = columnBarInfos(
                            result.width.toDouble(), result.depth.toDouble(),
                            result.reinforcement.numBars,
                            result.reinforcement.diameter.toDouble(),
                            result.columnType.contains("CIRCULAR", ignoreCase = true),
                            com.civileg.app.domain.calculations.column.ColumnCover.of(result),
                            // The tie diameter is part of the inset, so it is passed rather than defaulted: the sheet
                            // uses the designed tie, and a default here would put the screen's bars 1 or 2 mm out.
                            result.stirrups.diameter.toDouble()
                        ),
                        tieDia = result.stirrups.diameter.toDouble(),
                        tieSpacing = result.stirrups.spacing.toDouble(),
                        cover = com.civileg.app.domain.calculations.column.ColumnCover.of(result),
                        isSpiral = false,
                        sectionType = if (result.columnType.contains("CIRCULAR", ignoreCase = true)) "Circular" else "Rectangular",
                        zones = result.stirrups.zones.map { StirrupZone(it.name, it.startLocation, it.endLocation, it.spacing, it.numLegs, it.diameter, it.description) },
                        viewMode = 0,
                        resultSummary = columnDrawingSummary(result),
                        modifier = Modifier.fillMaxWidth()
                    )
            }
                }
            }
        }
        }
    }

    if (uiState.isLoading) {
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
                        label = { AppText(stringResource(R.string.column_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = AppFontSize.Small)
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
                    // The only way to keep the saved column and add a second one: a plain Save replaces the row this
                    // page wrote last, so without this button a second column is unreachable. Same label as the slab
                    // dialog's, so one action has one text across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            uiState.result?.let { viewModel.saveColumnAsNew(pId, designName, it) }
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            val pId = selectedProjectId
                            uiState.result?.let { viewModel.saveColumn(pId, designName, it) }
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
private fun ColumnResultCard(
    result: CalculatorEngine.ColumnResult,
    /**
     * True when the page asked for a case this app refuses to design: an unbraced column on ACI 318 or SBC 304, where
     * the engine forms the nonsway second-order moment only and the sway magnifier is not implemented. The refusal is
     * the engine's and is not softened here; what this adds is the sentence that says so where the reader is looking.
     */
    swayNotDesigned: Boolean = false
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (result.confirmedSafe)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (result.confirmedSafe) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (result.confirmedSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    when (com.civileg.app.domain.calculations.column.ColumnStatus.of(result)) {
                        // A preliminary result used to print nothing here: an icon and no words, so the page
                        // showed a design and made no claim about it. The notice is one short sentence and the
                        // rows that did not run are named in the safety-check list below, where the cause lives.
                        com.civileg.app.domain.calculations.column.ColumnStatus.PRELIMINARY ->
                            stringResource(R.string.column_status_preliminary)
                        com.civileg.app.domain.calculations.column.ColumnStatus.SAFE -> stringResource(R.string.column_section_safe)
                        com.civileg.app.domain.calculations.column.ColumnStatus.FAIL -> stringResource(R.string.column_section_unsafe_label)
                    },
                    fontWeight = FontWeight.Bold,
                    color = if (result.confirmedSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            // Before the rows, because it explains them: the Slenderness row below reads DID NOT RUN, and on its own
            // that does not tell a reader whether the app refused his column or the check passed quietly. The reason is
            // here, in one line, above everything the refusal makes provisional.
            if (swayNotDesigned) {
                // One line on the card and the reasoning one tap away behind the info mark: the page stays short,
                // and the sentence that explains the refusal is still on it for the reader who asks for it.
                Spacer(Modifier.height(8.dp))
                var swayDetailOpen by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText(
                        stringResource(R.string.column_sway_not_designed),
                        modifier = Modifier.weight(1f),
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.error
                    )
                    IconButton(
                        onClick = { swayDetailOpen = !swayDetailOpen },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = stringResource(R.string.column_sway_not_designed_open),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (swayDetailOpen) {
                    AppTextBlock(
                        stringResource(R.string.column_sway_not_designed_detail),
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
            
            ResultDataRow(stringResource(R.string.column_applied_pu), "${String.format("%.1f", result.appliedAxial)} kN")
            // The not-assessed state comes from a resource, in the user's language: a domain string carrying English on an
            // Arabic page reads as a bug, and as a different state from the Arabic row above it that says the same thing.
            ResultDataRow(
                stringResource(R.string.column_axial_capacity),
                if (result.axialAssessed) result.axialCapacityLabel
                else stringResource(R.string.common_not_assessed)
            )
            if (!result.slendernessAssessed) {
                // Not assessed is a state of its own: printing a lambda and a "short" tag from a result that was never
                // checked is the failure this row exists to prevent. The sentence is built from string resources, so it
                // reads in the user's language: the result carries KEYS, never an English sentence.
                val inputs = com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
                val keys = inputs.decode(result.slendernessNotAssessedInputs)
                // Every stringResource is read here, in the composable body: `label` is a plain (String) -> String, not a
                // composable lambda, so a stringResource inside it would not compile.
                val bracingLabel = stringResource(R.string.column_slenderness_missing_bracing)
                val endConditionLabel = stringResource(R.string.column_slenderness_missing_end_condition)
                val text = inputs.describe(
                    keys = keys,
                    label = { if (it == inputs.KEY_BRACING) bracingLabel else endConditionLabel },
                    joiner = stringResource(R.string.column_slenderness_missing_join),
                    prefix = stringResource(R.string.column_slenderness_missing_prefix),
                    suffix = stringResource(R.string.column_slenderness_missing_suffix)
                ).ifBlank { stringResource(R.string.column_slenderness_not_assessed) }
                ResultDataRow(stringResource(R.string.column_slenderness), text)
            } else {
                // The band is the classifier's own word - Short, Slender or NotPermitted - resolved through a string, not a
                // phrase composed here. A row that was never assessed does not reach this branch: it is the one above, and
                // it prints the missing input instead of a band.
                // 6-4-1 (ج): the member is outside Tables 6-7 and 6-8, so there is no band. The row prints the clause and
                // the two numbers that prove the exemption, and never a band word for tables that were not applied.
                val exempt = result.slendernessExempt
                val band = if (exempt != null) {
                    stringResource(
                        R.string.column_slenderness_exempt_fmt,
                        String.format("%.0f", exempt.puKn),
                        String.format("%.0f", exempt.limitKn)
                    )
                } else when (result.slendernessClass) {
                    com.civileg.app.domain.entities.SlendernessClass.NotPermitted -> stringResource(R.string.column_not_permitted_tag)
                    com.civileg.app.domain.entities.SlendernessClass.Slender -> stringResource(R.string.column_slender_tag)
                    com.civileg.app.domain.entities.SlendernessClass.Short -> stringResource(R.string.column_short_tag)
                    // A result saved before the band existed: it was not recorded, so the old two-way flag is all there is.
                    null -> if (result.isSlender) stringResource(R.string.column_slender_tag) else stringResource(R.string.column_short_tag)
                }
                // The branch above covers a refused row. This one can still hold a result whose section or clear height
                // formed no ratio at all, so the number is printed only when there is one.
                val lambda = result.slenderness
                if (lambda != null) {
                    ResultDataRow(stringResource(R.string.column_slenderness), "${String.format("%.1f", lambda)} ($band)")
                    // Which direction that ratio belongs to. The two axes have their own effective lengths, so the same
                    // number can be the in-plane one or the out-of-plane one, and the column can be slender in the
                    // direction it was not drawn in.
                    val lx = result.slendernessAboutX
                    val ly = result.slendernessAboutY
                    if (lx != null && ly != null) {
                        val axisWord = when (result.slendernessGoverningAxis) {
                            "X" -> stringResource(R.string.column_slenderness_axis_x)
                            "Y" -> stringResource(R.string.column_slenderness_axis_y)
                            "BOTH" -> stringResource(R.string.column_slenderness_axis_both)
                            else -> ""
                        }
                        ResultDataRow(
                            stringResource(R.string.column_slenderness_axes_row),
                            stringResource(
                                R.string.column_slenderness_axes_fmt,
                                String.format("%.1f", lx), String.format("%.1f", ly), axisWord
                            )
                        )
                    }
                    result.slendernessOutOfPlaneHeMm?.let { he ->
                        ResultDataRow(
                            stringResource(R.string.column_he_out_of_plane_row),
                            if (result.slendernessOutOfPlaneHeDeclared)
                                stringResource(R.string.column_he_out_of_plane_entered_fmt, String.format("%.0f", he))
                            else stringResource(R.string.column_he_out_of_plane_default_fmt, String.format("%.0f", he))
                        )
                    }
                } else {
                    ResultDataRow(
                        stringResource(R.string.column_slenderness),
                        stringResource(R.string.column_slenderness_not_assessed)
                    )
                }
            }
            if (result.inclinationDeg > 0.0) {
                ResultDataRow(stringResource(R.string.column_inclination_row), "${String.format("%.2f", result.inclinationDeg)}\u00B0")
                ResultDataRow(stringResource(R.string.column_axis_length_row), "${String.format("%.1f", result.axisLengthMm)} mm")
            }
            if (result.shearOnAxisKn > 0.0) {
                ResultDataRow(stringResource(R.string.column_shear_on_axis_row), "${String.format("%.1f", result.shearOnAxisKn)} kN")
                // The shear above is designed only when the engine could run the clause; when it could not, the row is
                // reported and plainly marked as not designed, and the note names the clause that would govern.
                val shearDesign = result.shearDesign
                if (shearDesign != null) {
                    ResultDataRow(stringResource(R.string.column_shear_q_u), "${String.format(java.util.Locale.US, "%.2f", shearDesign.qU)} N/mm\u00B2")
                    ResultDataRow(stringResource(R.string.column_shear_q_cu), "${String.format(java.util.Locale.US, "%.2f", shearDesign.qCu)} N/mm\u00B2")
                    if (shearDesign.qSu > 0.0) {
                        ResultDataRow(stringResource(R.string.column_shear_q_su), "${String.format(java.util.Locale.US, "%.2f", shearDesign.qSu)} N/mm\u00B2")
                    }
                    ResultDataRow(stringResource(R.string.column_shear_ast_s), "${String.format(java.util.Locale.US, "%.3f", shearDesign.requiredSteelPerSpacingMm2PerMm)} mm\u00B2/mm")
                    ResultDataRow(
                        stringResource(R.string.column_shear_verdict),
                        when (shearDesign.verdict) {
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.CONCRETE_ALONE -> stringResource(R.string.column_shear_verdict_concrete)
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED -> stringResource(R.string.column_shear_verdict_reinforcement)
                            com.civileg.app.domain.calculations.column.EcpColumnShear.Verdict.SECTION_INADEQUATE -> stringResource(R.string.column_shear_verdict_inadequate)
                        }
                    )
                    // What was applied, and the reading: the clause is a beam clause and the code is silent on the inclined
                    // case, so a reader can judge the number instead of taking it on trust.
                    AppText(
                        stringResource(R.string.column_shear_design_basis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                } else {
                    AppText(
                        stringResource(R.string.column_shear_not_designed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                    )
                }
            }
            // Detailing of the ends: L0, the tie zones and the no-lap rule. Which of the three terms governs L0 is printed
            // on its own row, so a reader checking the number does not have to reverse-engineer it, and the assumption about
            // Ho along an inclined axis sits in the same note as the number it changes.
            val detailing = result.detailing
            if (detailing != null) {
                ResultDataRow(
                    stringResource(R.string.column_detailing_l0),
                    "${String.format(java.util.Locale.US, "%.1f", detailing.criticalLengthMm)} mm"
                )
                ResultDataRow(
                    stringResource(R.string.column_detailing_l0_basis),
                    when (detailing.criticalBasis) {
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.HO_OVER_SIX ->
                            stringResource(R.string.column_detailing_basis_ho_six, String.format(java.util.Locale.US, "%.1f", detailing.criticalLengthMm))
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.SECTION_SIDE ->
                            stringResource(R.string.column_detailing_basis_section, String.format(java.util.Locale.US, "%.1f", detailing.criticalLengthMm))
                        com.civileg.app.domain.calculations.column.InclinedColumnDetailing.CriticalBasis.FIVE_HUNDRED_MM ->
                            stringResource(R.string.column_detailing_basis_500)
                    }
                )
                ResultDataRow(
                    stringResource(R.string.column_detailing_tie_critical),
                    "${String.format(java.util.Locale.US, "%.1f", detailing.tieSpacingCriticalMm)} mm"
                )
                ResultDataRow(
                    stringResource(R.string.column_detailing_first_tie),
                    "${String.format(java.util.Locale.US, "%.1f", detailing.firstTieFromFaceMm)} mm"
                )
                ResultDataRow(
                    stringResource(R.string.column_detailing_tie_elsewhere),
                    "${String.format(java.util.Locale.US, "%.1f", detailing.tieSpacingElsewhereMm)} mm"
                )
                // The seismic confinement, when the design has one: the two spacings, each with the length it covers.
                // A spacing without its length reads as a rate. Absent entirely when there is no seismic case, and the
                // between-zones row is omitted when the zones meet, with a sentence saying so rather than a missing row.
                detailing.seismicConfinement?.let { zone ->
                    val fmt = java.util.Locale.US
                    ResultDataRow(
                        stringResource(R.string.column_detailing_tie_in_zone),
                        stringResource(
                            R.string.column_detailing_tie_in_zone_span,
                            String.format(fmt, "%.1f", zone.tieSpacingInZoneMm),
                            String.format(fmt, "%.0f", zone.confinementZoneLengthMm)
                        )
                    )
                    val between = detailing.memberLengthMm - 2.0 * zone.confinementZoneLengthMm
                    if (detailing.memberLengthMm > 0.0) {
                        ResultDataRow(
                            stringResource(R.string.column_detailing_tie_between_zones),
                            if (between > 0.0) stringResource(
                                R.string.column_detailing_tie_between_zones_span,
                                String.format(fmt, "%.1f", zone.spacingOutsideZoneMm),
                                String.format(fmt, "%.0f", between)
                            ) else stringResource(R.string.column_detailing_fully_confined)
                        )
                    }
                }
                if (!detailing.lapSplicesPermitted) {
                    ResultDataRow(
                        stringResource(R.string.column_detailing_splice),
                        stringResource(R.string.column_detailing_splice_none)
                    )
                }
                AppText(
                    stringResource(R.string.column_detailing_note, String.format(java.util.Locale.US, "%.1f", result.axisLengthMm)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
                )
            }
            // The lap splice of the longitudinal bar, for every column: the length the code gives with the clause that
            // gives it, or the reason no length is reported. It replaces a 60 db constant that no clause gives.
            result.columnLap?.let { lap ->
                ResultDataRow(
                    stringResource(R.string.column_lap_splice),
                    if (lap.assessed)
                        stringResource(
                            R.string.column_lap_splice_value,
                            String.format(java.util.Locale.US, "%.1f", lap.lengthMm),
                            lap.clause
                        )
                    else lap.notAssessedReason
                )
                if (lap.note.isNotBlank()) {
                    AppTextBlock(
                        "• ${localizedEngineNote(lap.note)}",
                        fontSize = AppFontSize.Small,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // A slanted column's stirrups are the column rules' own; they are not the answer to the shear above them.
            val stirrupCaption = if (result.shearOnAxisKn > 0.0) {
                stringResource(R.string.column_stirrups_not_shear_designed)
            } else {
                stringResource(R.string.stirrups_distribution)
            }
            val stirrupRowLabel = if (result.shearOnAxisKn > 0.0) {
                stringResource(R.string.column_stirrups_not_shear_designed)
            } else {
                stringResource(R.string.stirrups)
            }
            if (result.mx != 0.0 || result.my != 0.0) {
                ResultDataRow(stringResource(R.string.column_applied_mxmy), "${result.mx} / ${result.my} kN.m")
            }
            ResultDataRow(stringResource(R.string.column_provided_reinforcement), result.reinforcement.barString)
            
            if (result.stirrups.zones.isNotEmpty()) {
                 AppText(stirrupCaption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                 result.stirrups.zones.forEach { zone ->
                     ResultDataRow("${zoneLabel(zone.name)} (${String.format(java.util.Locale.US, "%.1f", (zone.endLocation - zone.startLocation)/1000.0)}m)", zone.description)
                 }
            } else {
                ResultDataRow(stirrupRowLabel, result.stirrups.description)
            }
            ResultDataRow(stringResource(R.string.column_reinforcement_ratio), String.format("%.2f %%", result.reinforcementRatio))
            
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
            
            AppText(stringResource(R.string.column_quantities), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ResultDataRow(stringResource(R.string.column_concrete_vol), String.format("%.3f m³", result.concreteVolume))
            ResultDataRow(stringResource(R.string.column_steel_weight), String.format("%.2f kg", result.steelWeight))
            SteelBasisNote(ColumnSteelBasis.NOTE, R.string.column_steel_basis)
            ResultDataRow(stringResource(R.string.column_estimated_cost), stringResource(R.string.column_cost_unavailable))

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
            
            AppText(stringResource(R.string.safety_checks), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            result.safetyChecks.forEach { check ->
                ResultCheckRow(check)
            }

            if (result.warnings.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
                AppText(stringResource(R.string.column_warnings_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                result.warnings.forEach { warning ->
                    AppTextBlock("• ${localizedEngineNote(warning)}", fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.error)
                }
            }

            if (result.codeNotes.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
                AppText(stringResource(R.string.column_code_notes_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                result.codeNotes.forEach { note ->
                    AppTextBlock("• ${localizedEngineNote(note)}", fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * One row of the safety-check list. A check that did not run states its reason and prints no numbers: a zero against a
 * limit reads as a computed value, which is the failure this row exists to prevent.
 */
@Composable
private fun ResultCheckRow(check: CalculatorEngine.DesignSafetyCheck) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            when {
                check.notAssessed -> stringResource(R.string.check_did_not_run)
                check.isSafe -> stringResource(R.string.safe_check)
                else -> stringResource(R.string.unsafe_check)
            },
            color = when {
                check.notAssessed -> MaterialTheme.colorScheme.onSurfaceVariant
                check.isSafe -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.error
            },
            fontWeight = FontWeight.Bold,
            fontSize = AppFontSize.Body
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            AppText(
                // The biaxial label names the method that produced the verdict. Only the ECP lane has one today, so an
                // assessed biaxial row is the ECP 6-4-6 contour, and a row that did not run names no method.
                when (check.name) {
                    "Axial Capacity" -> stringResource(R.string.column_axial_capacity)
                    "Biaxial Moment" -> if (check.notAssessed) stringResource(R.string.column_check_biaxial)
                        else stringResource(R.string.column_check_biaxial_ecp)
                    "Reinforcement Ratio" -> stringResource(R.string.column_check_reinf_ratio)
                    "Slenderness" -> stringResource(R.string.column_slenderness)
                    // Everything else goes through the shared table, which is where the app's Arabic for an engine's
                    // check name lives. A name it does not know prints as the engine wrote it.
                    else -> com.civileg.app.ui.compose.components.localizedCheckName(check.name)
                },
                fontSize = AppFontSize.Body, fontWeight = FontWeight.Medium
            )
            // The sentence behind a short name, under the row it explains. It is printed whether the row ran or not:
            // the reasoning belongs to the row, not to the case where it did not run.
            check.detail?.let {
                AppText(
                    it,
                    fontSize = AppFontSize.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (check.notAssessed) {
                AppText(
                    check.reason.orEmpty(),
                    fontSize = AppFontSize.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                AppText(
                    "\u2066${String.format("%.2f", check.value)} / ${String.format("%.2f", check.limit)} ${check.unit}\u2069",
                    fontSize = AppFontSize.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EngineeringFormulasCard(axialInDomain: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Eq 4-12-a is valid only for e <= max(0.05 t, 20 mm); outside it the formula is not listed or cited.
            if (axialInDomain) {
                FormulaLtr("1.", "Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc \u2265 Pu applied")
                AppText(stringResource(R.string.col_eq_1n), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                AppText(stringResource(R.string.col_eq_1_na), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FormulaLtr("2.", "e = max(Mu / Pu, 0.05 t, 20 mm)")
            AppText(stringResource(R.string.col_eq_2n), fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FormulaItem(stringResource(R.string.col_eq_3))
            FormulaItem(stringResource(R.string.col_eq_4))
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
private fun AssumptionLine(number: Int, textRes: Int) {
    AppText(
        "$number. ${stringResource(textRes)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun ResultDataRow(label: String, value: String) {
    com.civileg.app.ui.components.ContentDirection(label) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium)
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
    }
}
}

/** Number and formula as two separate pieces, so the formula is always laid out left to right and the list number cannot land inside it on an RTL screen. */
@Composable
private fun FormulaLtr(number: String, formula: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AppText(text = number, fontFamily = FontFamily.Monospace, fontSize = AppFontSize.Medium, color = MaterialTheme.colorScheme.secondary)
        AppText(
            text = formula,
            fontFamily = FontFamily.Monospace,
            fontSize = AppFontSize.Medium,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
            color = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
private fun FormulaItem(formula: String) {
    AppText(
        text = formula,
        fontFamily = FontFamily.Monospace,
        fontSize = AppFontSize.Medium,
        modifier = Modifier.padding(vertical = 2.dp),
        color = MaterialTheme.colorScheme.secondary
    )
}

@Composable
private fun DesignCodeSelector(selectedCode: DesignCode, onCodeSelected: (DesignCode) -> Unit) {
    AppText(stringResource(R.string.column_select_code), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    Row(
        // A selectable group, so the three buttons are one control to a reader rather than three buttons whose only
        // difference is a colour.
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        DesignCode.values().forEach { code ->
            val isSelected = code == selectedCode
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(45.dp)
                    // selectable, not clickable: the chosen code was carried by the fill colour alone, so nothing -
                    // not a screen reader, not a test - could read which code the page is designing on. This publishes
                    // the selection as semantics; the colours stay as they were.
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onCodeSelected(code) }),
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AppText(
                        text = when (code) {
                            DesignCode.SBC -> stringResource(R.string.column_code_sbc)
                            DesignCode.ECP -> stringResource(R.string.column_code_ecp)
                            DesignCode.ACI -> stringResource(R.string.column_code_aci)
                        },
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppFontSize.Caption,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun loadComboLabel(combo: LoadCombination): String {
    val name = when (combo) {
        LoadCombination.DEAD_ONLY -> stringResource(R.string.column_load_combo_dead_only)
        LoadCombination.DEAD_LIVE -> stringResource(R.string.column_load_combo_dead_live)
        LoadCombination.DEAD_LIVE_WIND -> stringResource(R.string.column_load_combo_dead_live_wind)
        LoadCombination.DEAD_LIVE_EARTHQUAKE -> stringResource(R.string.column_load_combo_dead_live_eq)
        LoadCombination.DEAD_EARTHQUAKE -> stringResource(R.string.column_load_combo_dead_eq)
    }
    // the factor text in brackets is a formula and stays Latin
    val formula = combo.description.substringAfter("(", "").substringBeforeLast(")", "")
    return if (formula.isEmpty()) name else "$name ($formula)"
}

@Composable
private fun LoadCombinationSelector(selected: LoadCombination, code: com.civileg.app.domain.entities.DesignCode, onSelected: (LoadCombination) -> Unit) {
    AppText(stringResource(R.string.column_load_combo), style = MaterialTheme.typography.labelMedium)
    ChipRow {
        LoadCombination.getByCode(code).forEach { combo ->
            FilterChip(
                selected = combo == selected,
                onClick = { onSelected(combo) },
                label = {
                    AppText(loadComboLabel(combo), fontSize = AppFontSize.Caption)
                }
            )
        }
    }
}

/**
 * A row of chips that WRAPS instead of scrolling. The three chip rows on this page used to sit in a horizontally
 * scrollable Row, so a chip that did not fit stayed past the visible edge and the reader saw a label cut in the middle
 * of its text - a broken string at the top of the page, with the full text repeated underneath it. A wrapping row puts
 * the chip on the next line instead, and a label wider than the card wraps inside its own chip, so nothing is cut.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) { content() }
}

/**
 * The bars the section drawing shows, from the one placement rule the app has.
 *
 * This used to be a second rule of its own - four corners, then the remainder split by an aspect heuristic,
 * `barsY = round(remaining / (2 (aspect + 1)))` - while the DXF sheet and the moment capacity read
 * `ColumnBarPlacement.rectangular`. Two rules for one section meant the same design could show bars on different faces
 * on screen and on the sheet, and neither would be wrong by itself. There is now one: this function maps the shared
 * rule's points to the drawing's BarInfo and adds nothing of its own.
 *
 * A circular section takes the shared circular placement for the same reason: the sheet drew its bars at
 * D/2 - cover - tie - db/2 and this screen drew them at D/2 - cover, one tie diameter and half a bar wider.
 */
internal fun columnBarInfos(
    width: Double,
    depth: Double,
    numBars: Int,
    diameter: Double,
    isCircular: Boolean = false,
    cover: Double = 40.0,
    tieDiaMm: Double = 10.0
): List<BarInfo> {
    val count = maxOf(4, numBars)
    if (isCircular) {
        val p = ColumnBarPlacement.circular(width, cover, tieDiaMm, diameter, count)
        // A circular section has no corners: every bar sits on the same ring, and the drawing marks them alike.
        return p.points.orEmpty().map { (x, y) -> BarInfo(x, y, diameter, isCorner = true) }
    }
    val p = ColumnBarPlacement.rectangular(
        widthMm = width, depthMm = depth, coverMm = cover,
        tieDiaMm = tieDiaMm, barDiaMm = diameter, count = count
    )
    val pts = p.points.orEmpty()
    // The four corner bars are the first four points the rule emits, in its own order (x0,y0), (x1,y0), (x0,y1), (x1,y1).
    return pts.mapIndexed { i, (x, y) -> BarInfo(x, y, diameter, isCorner = i < 4) }
}

/**
 * The name of a stirrup zone as the card prints it.
 *
 * The engine names its zones in English because the sheet, the DXF and the PDF are English (ADR-005/009). The card is
 * prose in the reader's language, so the page words the four names the engine produces rather than printing the engine's
 * own words in an Arabic card, where a row label in English sits beside a row label in Arabic and the card reads as two
 * apps.
 *
 * An engine name this map does not know is printed as it came rather than guessed at: a zone the page has not been
 * taught is better named in English than named wrongly in Arabic, and the count of names is small enough that a new one
 * is a decision, not an accident. The clause references and the lengths beside the label stay Latin and left to right -
 * only the prose becomes Arabic.
 */
@androidx.compose.runtime.Composable
private fun zoneLabel(engineName: String): String = when (engineName.trim().lowercase()) {
    "confined zone, bottom" -> androidx.compose.ui.res.stringResource(R.string.column_zone_confined_bottom)
    "confined zone, top" -> androidx.compose.ui.res.stringResource(R.string.column_zone_confined_top)
    "between the zones" -> androidx.compose.ui.res.stringResource(R.string.column_zone_between)
    "stair stirrups" -> androidx.compose.ui.res.stringResource(R.string.column_zone_stair_stirrups)
    else -> engineName
}
