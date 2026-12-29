package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.entities.DesignCode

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.plan2d.planFieldNumber
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.ui.compose.components.*
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.HordiSlabViewModel
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.AppFontSize
import com.civileg.app.ui.theme.onColorFor

/**
 * The size of the three buttons in the design page's export row, named once.
 *
 * The row is Export PDF, Export DXF and Save, each a third of the width: three copies of 13 sp is three places to
 * drift and a fourth to forget. One name, so the row moves together.
 */
private val ExportRowButtonFontSize = 13.sp

/**
 * شاشة تصميم بلاطة الهوردي — Hordi (Ribbed/Hollow-Block) Slab Design Screen
 * One-way ribbed slab with hollow blocks between ribs.
 * Supports ECP 203 / ACI 318 / SBC 304 design codes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HordiSlabScreen(
    viewModel: HordiSlabViewModel = hiltViewModel(),
    /** The project whose plan this page was opened from, or -1 when it was opened on its own. */
    projectId: Long = -1L,
    /** The hordi type on that plan this page was opened on, or blank when it was opened on its own. */
    planTypeId: String = "",
    /** The placed hordi panel on that plan this page was opened on, or -1. */
    planElementId: Int = -1,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current

    // ── Input state ────────────────────────────────────────────────
    var designCode by remember { mutableStateOf(defaultDesignCode().name) }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var ribWidth by remember { mutableStateOf("150") }
    var ribSpacing by remember { mutableStateOf("500") }
    var totalThickness by remember { mutableStateOf("250") }
    var toppingThickness by remember { mutableStateOf("50") }
    var span by remember { mutableStateOf("4000") }
    var designMoment by remember { mutableStateOf("10") }
    var designShear by remember { mutableStateOf("10") }
    var deadLoad by remember { mutableStateOf("") }
    var liveLoad by remember { mutableStateOf("") }
    var useEnteredForces by rememberSaveable { mutableStateOf(false) }
    var loadCombination by remember { mutableStateOf(LoadCombination.DEAD_LIVE) }
    var loadCombinationExpanded by remember { mutableStateOf(false) }
    var cover by remember { mutableStateOf("") }
    var barBondClass by remember { mutableStateOf(com.civileg.app.domain.entities.BarBondClass.UNKNOWN) }
    var bondClassExpanded by remember { mutableStateOf(false) }
    // UNSPECIFIED: no support system presumed (simply-supported would be
    // UNconservative against a cantilever); the deemed deflection check does
    // not run until the user selects the actual condition.
    var supportCondition by rememberSaveable { mutableStateOf(com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED) }
    var supportExpanded by remember { mutableStateOf(false) }
    // UNDECLARED: the deemed check also requires the user's declaration that
    // loading is ordinary and no deflection-sensitive elements are supported.
    var loadingApplicability by rememberSaveable { mutableStateOf(com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED) }
    var loadingExpanded by remember { mutableStateOf(false) }
    var detailDraft by remember { mutableStateOf(com.civileg.app.domain.calculations.utils.JoistDetailDraft()) }

    // Opened from the plan: the hordi type's rib, two thicknesses, span, moment, shear, strengths and code fill this
    // page before the engineer touches anything. The support condition, the loading declaration, the cover and the bond
    // class are not on the plan, so the page still asks for them and designs nothing until they are declared.
    LaunchedEffect(planTypeId) {
        if (planTypeId.isBlank() && planElementId < 0) return@LaunchedEffect
        val f = viewModel.planTypeFields(projectId, planTypeId, planElementId) ?: return@LaunchedEffect
        designCode = f.code.name
        fcu = planFieldNumber(f.fcuMpa)
        fy = planFieldNumber(f.fyMpa)
        ribWidth = planFieldNumber(f.ribWidthMm)
        ribSpacing = planFieldNumber(f.ribSpacingMm)
        totalThickness = planFieldNumber(f.totalThicknessMm)
        toppingThickness = planFieldNumber(f.toppingThicknessMm)
        span = planFieldNumber(f.spanMm)
        designMoment = planFieldNumber(f.designMomentKnM)
        designShear = planFieldNumber(f.designShearKn)
    }

    val result by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val errorMsg by viewModel.error.observeAsState()

    // Show errors via Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMsg) {
        errorMsg?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.hordi_slab_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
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
                ),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.cardSpacing)
            ) {
                // ── Configuration Section ─────────────────────────────
                item {
                    PremiumSectionHeader(
                        title = stringResource(R.string.hordi_slab_config),
                        icon = Icons.Default.ViewModule
                    )
                }

                // Design Code Selector
                item {
                    CodeSelectorChips(
                        selectedCode = designCode,
                        codes = com.civileg.app.domain.calculations.utils.RcReferenceBasis.entries.map { it.code to it.edition },
                        onCodeSelected = { newCode ->
                            viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
                            designCode = newCode
                            val combos = LoadCombination.getByCode(
                                runCatching { DesignCode.valueOf(newCode) }.getOrDefault(DesignCode.ECP)
                            )
                            if (loadCombination !in combos) loadCombination = combos.first()
                        }
                    )
                }

                // ── Material Properties ───────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.hordi_slab_material_properties), icon = Icons.Default.Science) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(fcu, stringResource(R.string.hordi_in_fcu), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); fcu = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(fy, stringResource(R.string.hordi_in_fy), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); fy = it }, modifier = Modifier.weight(1f))
                    }
                }

                // ── Geometry ──────────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.hordi_slab_geometry), icon = Icons.Default.SquareFoot) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            ribWidth, stringResource(R.string.hordi_in_rib_width), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); ribWidth = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            ribSpacing, stringResource(R.string.hordi_in_rib_spacing), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); ribSpacing = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            totalThickness, stringResource(R.string.hordi_in_total_thickness), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); totalThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            toppingThickness, stringResource(R.string.hordi_in_topping), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); toppingThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    PremiumInputField(
                        span, "البحر الصافي mm / Clear span between support faces", { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); span = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── Design Forces ─────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.hordi_slab_design_forces), icon = Icons.Default.MoneyOff) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            designMoment, stringResource(R.string.hordi_in_moment), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); designMoment = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            designShear, stringResource(R.string.hordi_in_shear), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); designShear = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            deadLoad, stringResource(R.string.hordi_in_dead), { viewModel.clearResult(); deadLoad = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            liveLoad, stringResource(R.string.hordi_in_live), { viewModel.clearResult(); liveLoad = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    // The pair the bars are designed from. Computed from the entered loads unless the engineer says
                    // otherwise; when he does, the page says so, and a disagreement with the computed pair is
                    // printed rather than resolved quietly.
                    val computed = hordiComputedDemand(deadLoad, liveLoad, ribSpacing, span, designCode, loadCombination)
                    val enteredMoment = designMoment.toDoubleOrNull()
                    val enteredShear = designShear.toDoubleOrNull()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (computed != null) {
                            AppText(
                                stringResource(R.string.hordi_computed_demand) + ": " +
                                    String.format(java.util.Locale.US, "M = %.2f kN.m, V = %.2f kN", computed.momentKnMPerRib, computed.shearKnPerRib),
                                fontSize = AppFontSize.Small
                            )
                            AppText(computed.basisLine(), fontSize = AppFontSize.Caption)
                        } else {
                            AppText(stringResource(R.string.hordi_computed_unavailable), fontSize = AppFontSize.Small)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = useEnteredForces || computed == null,
                                onCheckedChange = { viewModel.clearResult(); useEnteredForces = it }
                            )
                            AppText(stringResource(R.string.hordi_use_entered), fontSize = AppFontSize.Small)
                        }
                        if (computed != null && !useEnteredForces && enteredMoment != null && enteredShear != null &&
                            (kotlin.math.abs(enteredMoment - computed.momentKnMPerRib) > 0.05 ||
                                kotlin.math.abs(enteredShear - computed.shearKnPerRib) > 0.05)) {
                            AppText(
                                stringResource(R.string.hordi_demand_disagrees) + ": " +
                                    String.format(java.util.Locale.US, "entered %.2f / %.2f, computed %.2f / %.2f",
                                        enteredMoment, enteredShear, computed.momentKnMPerRib, computed.shearKnPerRib),
                                fontSize = AppFontSize.Caption
                            )
                        }
                    }
                }

                item {
                    PremiumInputField(
                        cover, stringResource(R.string.hordi_in_cover), { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); cover = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Bar surface/bond classification. UNKNOWN keeps the result a
                // conservative estimate (isSafe=false); a declared surface is
                // required for case-qualified acceptance.
                item {
                    ExposedDropdownMenuBox(
                        expanded = bondClassExpanded,
                        onExpandedChange = { bondClassExpanded = !bondClassExpanded }
                    ) {
                        OutlinedTextField(
                            value = when (barBondClass) {
                                com.civileg.app.domain.entities.BarBondClass.DEFORMED -> stringResource(R.string.hordi_bond_deformed)
                                com.civileg.app.domain.entities.BarBondClass.PLAIN -> stringResource(R.string.hordi_bond_plain)
                                com.civileg.app.domain.entities.BarBondClass.UNKNOWN -> stringResource(R.string.hordi_bond_unknown)
                            },
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.hordi_bond_label), fontSize = 12.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = bondClassExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                            shape = PremiumDesignSystem.InputShape,
                            singleLine = true
                        )
                        ExposedDropdownMenu(
                            expanded = bondClassExpanded,
                            onDismissRequest = { bondClassExpanded = false }
                        ) {
                            com.civileg.app.domain.entities.BarBondClass.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        AppText(when (option) {
                                            com.civileg.app.domain.entities.BarBondClass.DEFORMED -> stringResource(R.string.hordi_bond_deformed)
                                            com.civileg.app.domain.entities.BarBondClass.PLAIN -> stringResource(R.string.hordi_bond_plain)
                                            com.civileg.app.domain.entities.BarBondClass.UNKNOWN -> stringResource(R.string.hordi_bond_unknown)
                                        }, fontSize = 13.sp)
                                    },
                                    onClick = {
                                        viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
                                        barBondClass = option
                                        bondClassExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Support/continuity condition — drives the deemed-to-satisfy
                // deflection check (ECP Table 4-10 / SBC Table 9.3.1.1).
                item {
                    ExposedDropdownMenuBox(
                        expanded = supportExpanded,
                        onExpandedChange = { supportExpanded = !supportExpanded }
                    ) {
                        OutlinedTextField(
                            value = when (supportCondition) {
                                com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED -> stringResource(R.string.hordi_support_unspecified)
                                com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED -> stringResource(R.string.hordi_support_simple)
                                com.civileg.app.domain.calculations.base.SlabSupportCondition.ONE_END_CONTINUOUS -> stringResource(R.string.hordi_support_one_end)
                                com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> stringResource(R.string.hordi_support_both_ends)
                                com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER -> stringResource(R.string.hordi_support_cantilever)
                            },
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.hordi_support_label), fontSize = 12.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supportExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                            shape = PremiumDesignSystem.InputShape,
                            singleLine = false,
                            maxLines = 2
                        )
                        ExposedDropdownMenu(
                            expanded = supportExpanded,
                            onDismissRequest = { supportExpanded = false }
                        ) {
                            com.civileg.app.domain.calculations.base.SlabSupportCondition.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        AppText(when (option) {
                                            com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED -> stringResource(R.string.hordi_support_unspecified)
                                            com.civileg.app.domain.calculations.base.SlabSupportCondition.SIMPLY_SUPPORTED -> stringResource(R.string.hordi_support_simple)
                                            com.civileg.app.domain.calculations.base.SlabSupportCondition.ONE_END_CONTINUOUS -> stringResource(R.string.hordi_support_one_end)
                                            com.civileg.app.domain.calculations.base.SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> stringResource(R.string.hordi_support_both_ends)
                                            com.civileg.app.domain.calculations.base.SlabSupportCondition.CANTILEVER -> stringResource(R.string.hordi_support_cantilever)
                                        }, fontSize = 13.sp)
                                    },
                                    onClick = {
                                        viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
                                        supportCondition = option
                                        supportExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Loading/deflection-sensitivity declaration — Table 4-10 notes
                // (ج/د) / SBC 9.3.1.1 scope gate the deemed deflection check.
                item {
                    ExposedDropdownMenuBox(
                        expanded = loadingExpanded,
                        onExpandedChange = { loadingExpanded = !loadingExpanded }
                    ) {
                        OutlinedTextField(
                            value = when (loadingApplicability) {
                                com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED -> stringResource(R.string.hordi_loading_undeclared)
                                com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS -> stringResource(R.string.hordi_loading_ordinary)
                                com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR -> stringResource(R.string.hordi_loading_sensitive)
                            },
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.hordi_loading_label), fontSize = 12.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = loadingExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                            shape = PremiumDesignSystem.InputShape,
                            singleLine = false,
                            maxLines = 2
                        )
                        ExposedDropdownMenu(
                            expanded = loadingExpanded,
                            onDismissRequest = { loadingExpanded = false }
                        ) {
                            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        AppText(when (option) {
                                            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.UNDECLARED -> stringResource(R.string.hordi_loading_undeclared)
                                            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS -> stringResource(R.string.hordi_loading_ordinary)
                                            com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR -> stringResource(R.string.hordi_loading_sensitive)
                                        }, fontSize = 13.sp)
                                    },
                                    onClick = {
                                        viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
                                        loadingApplicability = option
                                        loadingExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Load Combination Dropdown
                item {
                    ExposedDropdownMenuBox(
                        expanded = loadCombinationExpanded,
                        onExpandedChange = { loadCombinationExpanded = !loadCombinationExpanded }
                    ) {
                        OutlinedTextField(
                            value = loadCombination.description,
                            onValueChange = {},
                            readOnly = true,
                            label = { AppText(stringResource(R.string.hordi_load_combination_label), fontSize = 12.sp) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = loadCombinationExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(),
                            shape = PremiumDesignSystem.InputShape,
                            singleLine = true
                        )
                        ExposedDropdownMenu(
                            expanded = loadCombinationExpanded,
                            onDismissRequest = { loadCombinationExpanded = false }
                        ) {
                            LoadCombination.getByCode(
                                runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP)
                            ).forEach { combo ->
                                DropdownMenuItem(
                                    text = { AppText(combo.description, fontSize = 13.sp) },
                                    onClick = {
                                        viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT)
                                        loadCombination = combo
                                        loadCombinationExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (designCode == "ECP") {
                    item { JoistDetailInputCard(detailDraft) { viewModel.clearResult(HordiSlabViewModel.CancelReason.FIELD_EDIT); detailDraft = it } }
                }

                // ── Calculate Button ──────────────────────────────────
                item {
                    AppButton(
                        label = stringResource(R.string.hordi_slab_design_button),
                        onClick = {
                            // A newer press owns the result: the older one is discarded, silently, because the user
                            // has just asked for this one instead.
                            viewModel.clearResult(HordiSlabViewModel.CancelReason.NEW_DESIGN)
                            val computed = hordiComputedDemand(deadLoad, liveLoad, ribSpacing, span, designCode, loadCombination)
                            val fromComputed = if (useEnteredForces) null else computed
                            val demandMoment = fromComputed?.momentKnMPerRib ?: (designMoment.toDoubleOrNull() ?: Double.NaN)
                            val demandShear = fromComputed?.shearKnPerRib ?: (designShear.toDoubleOrNull() ?: Double.NaN)
                            val demandBasis = when {
                                fromComputed != null ->
                                    "Designed from: the computed moment and shear per rib (" +
                                        String.format(java.util.Locale.US, "%.2f kN.m, %.2f kN", fromComputed.momentKnMPerRib, fromComputed.shearKnPerRib) +
                                        "). " + fromComputed.basisLine() +
                                        ". The dead load is taken as entered, including any self weight: the app adds none " +
                                        "(افتراض تطبيقي وليس اشتراطاً من الكود)"
                                useEnteredForces ->
                                    "Designed from: the moment and shear entered on this page, by the engineer's choice, not from the entered loads"
                                else ->
                                    "Designed from: the moment and shear entered on this page; the computed pair is not available because the dead and live loads are not entered for a dead plus live combination"
                            }
                            viewModel.calculateHordiSlab(
                                fcu = fcu.toDoubleOrNull() ?: Double.NaN,
                                fy = fy.toDoubleOrNull() ?: Double.NaN,
                                ribWidth = ribWidth.toDoubleOrNull() ?: Double.NaN,
                                ribSpacing = ribSpacing.toDoubleOrNull() ?: Double.NaN,
                                totalThickness = totalThickness.toDoubleOrNull() ?: Double.NaN,
                                toppingThickness = toppingThickness.toDoubleOrNull() ?: Double.NaN,
                                span = span.toDoubleOrNull() ?: Double.NaN,
                                designMoment = demandMoment,
                                designShear = demandShear,
                                loadCombination = loadCombination,
                                designCode = designCode,
                                coverMm = cover.toDoubleOrNull() ?: Double.NaN,
                                barBondClass = barBondClass,
                                supportCondition = supportCondition,
                                loadingApplicability = loadingApplicability,
                                detailCase = detailDraft.toCase(
                                    span.toDoubleOrNull() ?: Double.NaN,
                                    demandMoment,
                                    demandShear,
                                    cover.toDoubleOrNull() ?: Double.NaN
                                ),
                                demandBasis = demandBasis
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        enabled = !isLoading,
                        loading = isLoading,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        icon = Icons.Default.Engineering
                    )
                }

                // ── Error Message ─────────────────────────────────────
                errorMsg?.let { err ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0x1AE53935)),
                            shape = PremiumDesignSystem.CardShape
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Error, "Error", tint = Color(0xFFE53935))
                                Spacer(modifier = Modifier.width(10.dp))
                                AppText(err, fontSize = 13.sp, color = Color(0xFFE53935))
                            }
                        }
                    }
                }

                // ── Results ───────────────────────────────────────────
                result?.let { res ->
                    val params = viewModel.calculatedInput ?: return@let
                    val bbsEntries = viewModel.reviewBbsEntries()
                    item {
                        val failReasons = viewModel.verdictFailReasons()
                        if (failReasons.isNotEmpty()) {
                            ResultDataCard(
                                "غير آمن / FAIL",
                                failReasons.map { stringResource(R.string.hordi_row_failed_check) to it },
                                icon = Icons.Default.Error, accentColor = Color(0xFFE53935)
                            )
                        } else {
                            ResultDataCard(
                                "غير مكتمل للتنفيذ / INCOMPLETE FOR CONSTRUCTION",
                                listOf(stringResource(R.string.hordi_row_status) to "${params.referenceBasis.edition}: computed checks pass; adopted detailing not issued",
                                    *viewModel.missingForAcceptance().map { stringResource(R.string.hordi_row_input_needed) to it }.toTypedArray(),
                                    stringResource(R.string.hordi_row_takeoff_basis) to com.civileg.app.domain.calculations.utils.HordiReviewTakeoff.LIMITATION),
                                icon = Icons.Default.Warning, accentColor = Color(0xFFE53935)
                            )
                        }
                    }
                    // Which pair the bars were designed from, as the calculation recorded it, not as the form
                    // happens to read now: the switch may have been moved since the result was formed.
                    params.demandBasis.takeIf { it.isNotBlank() }?.let { basis ->
                        item {
                            ResultDataCard(
                                stringResource(R.string.hordi_card_demand_basis),
                                listOf(stringResource(R.string.hordi_row_demand_basis) to basis),
                                icon = Icons.Default.Info, accentColor = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    val codeReview = viewModel.codeSpecificReview()
                    codeReview?.let { review ->
                        item {
                            val rows = buildList {
                                add("Engineering status" to "NOT ISSUED. Bounded section review only")
                                add("Unverified requirements" to review.limitations)
                                if (review.missingInputs.isNotEmpty()) add("Missing inputs" to com.civileg.app.domain.calculations.utils.HordiMissingInputClauses.annotateAll(review.missingInputs))
                                if (review.unsupported.isNotEmpty()) add("Unsupported" to review.unsupported.joinToString("; "))
                                review.section?.let { check ->
                                    add("Effective depth" to "${check.effectiveDepthMm} mm")
                                    add("Required area incl minimum" to (check.requiredAreaWithMinimumMm2?.let { "$it mm2" } ?: "No singly reinforced solution"))
                                    add("Provided area" to "${check.providedAreaMm2} mm2")
                                    add("Section check only" to if (check.sectionPasses) "PASS, not full design" else "FAIL")
                                }
                                review.concreteOnlyShearKn?.let { add("Concrete-only shear threshold" to "$it kN") }
                                review.shearDemandWithinConcreteThreshold?.let { add("Shear threshold check" to if (it) "Within threshold, detailing still unchecked" else "Exceeds threshold") }
                                review.bottomStraightDevelopmentMm?.let { add("Straight bottom development" to "$it mm") }
                                review.leftAnchorageFits?.let { add("Left straight anchorage fits" to it.toString()) }
                                review.rightAnchorageFits?.let { add("Right straight anchorage fits" to it.toString()) }
                                review.effectiveSpanMm?.let { add("Effective span, demand NOT reanalysed" to "${String.format(java.util.Locale.US, "%.2f", it)} mm, 6-2-1-1-1 via 6-2-2-4") }
                                review.crossRibsRequired?.let { add("Cross ribs required, not designed" to it.toString()) }
                                review.crossRibMinimums?.let { minimum ->
                                    add("Cross-rib minima ONLY, 6-2-2-2" to "Width >= ${minimum.minimumWebWidthMm} mm; total depth >= ${minimum.minimumTotalDepthMm} mm; bottom As >= ${minimum.minimumBottomAreaMm2} mm2")
                                    add("Cross-rib top steel rule" to "As top >= 0.5 x ACTUAL cross-rib bottom As. Cross-rib demand, bars and anchorage NOT designed or counted")
                                }
                            }
                            ResultDataCard(stringResource(R.string.hordi_review_card_title), rows,
                                icon = Icons.Default.Warning, accentColor = Color(0xFFE53935))
                        }
                    }
                    val panelBottom = viewModel.panelBottomTakeoff()
                    val panelEntries = viewModel.panelBottomEntries()
                    if (panelEntries.isNotEmpty()) {
                        item { ResultDataCard("Partial panel bottom steel only",
                            listOf(stringResource(R.string.hordi_row_limitations) to com.civileg.app.domain.calculations.ecp.ECP2020JoistBottomTakeoff.LIMITATION),
                            icon = Icons.Default.Warning, accentColor = Color(0xFFE53935)) }
                        item { BbsTableCard(panelEntries, title = stringResource(R.string.hordi_partial_bbs_title)) }
                    } else if (panelBottom != null && panelBottom.reasons.isNotEmpty()) {
                        item { ResultDataCard(stringResource(R.string.hordi_card_panel_takeoff_na), listOf(stringResource(R.string.hordi_row_reason) to panelBottom.reasons.joinToString("; ")),
                            icon = Icons.Default.Warning, accentColor = Color(0xFFE53935)) }
                    }
                    if (bbsEntries.isNotEmpty() && panelEntries.isEmpty()) {
                        item { BbsTableCard(bbsEntries, title = stringResource(R.string.hordi_rib_bbs_title)) }
                    }
                    val boqRows = runCatching { viewModel.reviewBoqRows() }.getOrDefault(emptyList())
                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = stringResource(R.string.hordi_partial_boq_title)) }
                    }

                    // Reinforcement Result
                    // The inputs this result was computed for, printed with the result rather than left to the form:
                    // a design published after a field edit is the design of the press, and a reader who cannot see
                    // its inputs will read it as the design of the form in front of him.
                    item {
                        ResultDataCard(
                            "بيانات التصميم / Design inputs",
                            listOf(
                                "البحر الصافي / Clear span" to String.format("%.0f mm", params.span),
                                "عرض الجبهة / Rib width" to String.format("%.0f mm", params.ribWidth),
                                "تباعد الجبهات / Rib spacing" to String.format("%.0f mm", params.ribSpacing),
                                "السماكة الكلية / Total thickness" to String.format("%.0f mm", params.totalThickness),
                                "سماكة البلاطة / Topping thickness" to String.format("%.0f mm", params.toppingThickness),
                                "الغطاء / Cover" to String.format("%.0f mm", params.coverMm),
                                "fcu / fy" to String.format("%.0f / %.0f MPa", params.fcu, params.fy)
                            ),
                            icon = Icons.Default.Info,
                            accentColor = Color(0xFF546E7A)
                        )
                    }

                    item {
                        ResultDataCard(
                            stringResource(R.string.hordi_card_rib_reinforcement),
                            listOf(
                                stringResource(R.string.hordi_slab_required_as) to com.civileg.app.utils.DesignNumberFormat.areaMm2(res.requiredReinforcement),
                                stringResource(R.string.hordi_slab_provided_as) to String.format("%.1f mm²", res.providedReinforcement),
                                stringResource(R.string.hordi_row_bar_diameter) to String.format("φ%.0f mm", res.barDiameter),
                                stringResource(R.string.hordi_row_bars_per_rib) to (com.civileg.app.domain.calculations.utils.HordiBarAdoption.adoptedCount(res.providedReinforcement, res.barDiameter)?.toString() ?: stringResource(R.string.hordi_val_not_resolved)),
                                stringResource(R.string.hordi_row_rib_pitch) to String.format("%.0f mm", params.ribSpacing)
                            ),
                            icon = Icons.Default.Build,
                            accentColor = Color(0xFF1565C0)
                        )
                    }

                    // Shear Check
                    item {
                        ResultDataCard(
                            stringResource(R.string.hordi_card_shear),
                            // A row is listed only when its quantity exists: no row stands in for a check that has not run.
                            listOfNotNull(
                                if (res.shearCapacity.isFinite()) (stringResource(R.string.hordi_row_shear_capacity) to String.format("%.1f kN", res.shearCapacity)) else null,
                                stringResource(R.string.hordi_row_min_thickness) to String.format("%.0f mm", res.minThickness),
                                if (res.shearCapacity.isFinite()) (stringResource(R.string.hordi_row_utilization) to (com.civileg.app.domain.calculations.utils.UtilizationDisplay.displayRatio(res)?.let { com.civileg.app.utils.DesignNumberFormat.percent(it, 1) } ?: (stringResource(R.string.hordi_val_util_check_failed) + (com.civileg.app.domain.calculations.utils.UtilizationDisplay.markerCheckName(res)?.let { ": \u2066" + it + "\u2069" } ?: "")))) else null,
                                if (res.serviceabilityAssessed) (stringResource(R.string.hordi_row_serviceability) to stringResource(if (res.serviceabilityCodeAcceptance == false) R.string.hordi_val_approximate else R.string.hordi_val_assessed)) else null
                            ),
                            icon = Icons.Default.Shield,
                            accentColor = Color(0xFFE53935)
                        )
                    }

                    // Warnings
                    if (res.warnings.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0x1AFF9800)),
                                shape = PremiumDesignSystem.CardShape
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, "", tint = Color(0xFFFF9800))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        AppText(stringResource(R.string.hordi_slab_warnings), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFFF9800))
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    res.warnings.forEach { w ->
                                        AppTextBlock("• $w", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    // The card said "Reinforcement drawing not issued", which was false: the page's own DXF sheet
                    // (HordiSlabViewModel.buildDxfDrawing -> ElementDxfDrawings.ribSheet) draws the panel, the rib
                    // elevation and the T-section with the adopted main bars, and schedules them. What it does not
                    // draw is the list below, and that is what the card says now: a user told "not issued" never
                    // opens a drawing that exists, and a user told what is missing can read the one that does.
                    item {
                        ResultDataCard(stringResource(R.string.hordi_card_drawing_scope),
                            listOf(
                                stringResource(R.string.hordi_row_drawn) to stringResource(R.string.hordi_drawing_drawn_detail),
                                stringResource(R.string.hordi_row_not_drawn) to stringResource(R.string.hordi_drawing_not_drawn_detail),
                                stringResource(R.string.hordi_row_across_ribs) to stringResource(R.string.hordi_drawing_across_ribs_detail)
                            ),
                            icon = Icons.Default.Info, accentColor = Color(0xFF546E7A))
                    }

                    // Code Notes
                    if (res.codeNotes.isNotEmpty()) {
                        item { FormulaCard(res.codeNotes, title = stringResource(R.string.hordi_slab_design_calculations)) }
                    }

                    // Export & Save
                    item {
                        // Read before the row, so the sentence under it and the button's enabled state are the same
                        // answer to the same question.
                        val dxfRefusal = viewModel.dxfUnavailableReason()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                label = stringResource(R.string.hordi_btn_export_pdf),
                                onClick = { viewModel.exportToPdf(context) { } },
                                modifier = Modifier.weight(1f),
                                enabled = !isExporting,
                                loading = isExporting,
                                fontWeight = FontWeight.Bold,
                                fontSize = ExportRowButtonFontSize,
                                icon = Icons.Default.PictureAsPdf
                            )
                            // The page's DXF sheet has existed in the view model all along (buildDxfDrawing ->
                            // ElementDxfDrawings.ribSheet) and nothing on the page called it, so the drawing could be
                            // exported only inside the PDF and never on its own. Same control every other design
                            // screen carries, on the one page that was missing it.
                            // The DXF is disabled when the page has no sheet to give, and the sentence under the row
                            // says which of the four reasons it is. A live button that produces no file reads as a
                            // failed export rather than as a page that has nothing to hand over.
                            AppButton(
                                label = stringResource(R.string.hordi_btn_export_dxf),
                                onClick = { viewModel.exportToDxf(context) { } },
                                modifier = Modifier.weight(1f),
                                enabled = !isExporting && dxfRefusal == null,
                                style = AppButtonStyle.Outline,
                                fontWeight = FontWeight.Bold,
                                fontSize = ExportRowButtonFontSize,
                                icon = Icons.Default.Share,
                                testTag = "hordi_export_dxf"
                            )
                            AppButton(
                                label = stringResource(R.string.hordi_btn_save),
                                onClick = { /* save */ },
                                modifier = Modifier.weight(1f),
                                enabled = false,
                                style = AppButtonStyle.Outline,
                                fontWeight = FontWeight.Bold,
                                fontSize = ExportRowButtonFontSize,
                                icon = Icons.Default.Save
                            )
                        }
                        if (dxfRefusal != null) {
                            AppText(
                                dxfRefusal,
                                fontSize = AppFontSize.Small,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(32.dp)) }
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
                            AppText(stringResource(R.string.hordi_slab_calculating), fontSize = 14.sp, color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The computed per-rib demand from the fields as typed, or null when they cannot form one. The page and the button
 * both read it, and the button passes the same pair to the engine and to the detail case, so the page, the
 * calculation and the report cannot disagree about which pair the bars came from.
 */
private fun hordiComputedDemand(
    deadLoad: String, liveLoad: String, ribSpacing: String, span: String,
    designCode: String, loadCombination: LoadCombination
): com.civileg.app.domain.calculations.utils.HordiRibDemand.Result? {
    val dead = deadLoad.toDoubleOrNull() ?: return null
    val live = liveLoad.toDoubleOrNull() ?: return null
    val spacing = ribSpacing.toDoubleOrNull() ?: return null
    val spanMm = span.toDoubleOrNull() ?: return null
    val code = runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP)
    return com.civileg.app.domain.calculations.utils.HordiRibDemand.derive(dead, live, spacing, spanMm, code, loadCombination)
}
