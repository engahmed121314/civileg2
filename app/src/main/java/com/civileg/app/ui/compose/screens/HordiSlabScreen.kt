package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.validation.parseUserDouble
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.ui.compose.components.*
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.HordiRibLoads
import com.civileg.app.domain.calculations.utils.hordiRibLoads
import com.civileg.app.ui.compose.validation.AdvancedAffordance
import com.civileg.app.ui.compose.validation.AdvancedPanel
import com.civileg.app.ui.compose.validation.ComputedLine
import com.civileg.app.ui.compose.validation.InputBlockHeader
import com.civileg.app.ui.compose.validation.ProofPanel
import com.civileg.app.viewmodel.HordiSlabViewModel
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

/**
 * شاشة تصميم بلاطة الهوردي — Hordi (Ribbed/Hollow-Block) Slab Design Screen
 * One-way ribbed slab with hollow blocks between ribs.
 * Supports ECP 203 / ACI 318 / SBC 304 design codes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HordiSlabScreen(
    viewModel: HordiSlabViewModel = hiltViewModel(),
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
    // The moment and the shear per rib are derived from the geometry and the loads. The typed pair is an
    // override for an engineer who has his own analysis, and it is marked when it differs from the derived one.
    var deadLoad by remember { mutableStateOf("5.0") }
    var liveLoad by remember { mutableStateOf("3.0") }
    var useManualForces by remember { mutableStateOf(false) }
    var showForcesAdvanced by remember { mutableStateOf(false) }
    var showProof by remember { mutableStateOf(false) }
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

    val derivedForces = derivedHordiRibLoads(deadLoad, liveLoad, ribSpacing, span, designCode)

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
                            viewModel.clearResult()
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
                        PremiumInputField(fcu, stringResource(R.string.hordi_in_fcu), { viewModel.clearResult(); fcu = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(fy, stringResource(R.string.hordi_in_fy), { viewModel.clearResult(); fy = it }, modifier = Modifier.weight(1f))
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
                            ribWidth, stringResource(R.string.hordi_in_rib_width), { viewModel.clearResult(); ribWidth = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            ribSpacing, stringResource(R.string.hordi_in_rib_spacing), { viewModel.clearResult(); ribSpacing = it },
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
                            totalThickness, stringResource(R.string.hordi_in_total_thickness), { viewModel.clearResult(); totalThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            toppingThickness, stringResource(R.string.hordi_in_topping), { viewModel.clearResult(); toppingThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    PremiumInputField(
                        span, "البحر الصافي mm / Clear span between support faces", { viewModel.clearResult(); span = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── Loads and the forces they produce ─────────────────
                item {
                    InputBlockHeader(
                        title = stringResource(R.string.hordi_slab_design_forces),
                        advancedExpanded = showForcesAdvanced,
                        onAdvancedToggle = { showForcesAdvanced = !showForcesAdvanced },
                        advancedContentDescription = stringResource(R.string.hordi_advanced),
                        proofExpanded = showProof,
                        onProofToggle = { showProof = !showProof },
                        proofContentDescription = stringResource(R.string.hordi_proof_open),
                        caveat = stringResource(
                            R.string.hordi_designed_from,
                            stringResource(if (useManualForces) R.string.hordi_from_entry else R.string.hordi_from_computed)
                        )
                    )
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
                    val typedM = designMoment.parseUserDouble()
                    val typedV = designShear.parseUserDouble()
                    val momentDiffers = useManualForces && derivedForces != null && typedM != null &&
                        kotlin.math.abs(typedM - derivedForces.momentKnM) > 1e-6
                    val shearDiffers = useManualForces && derivedForces != null && typedV != null &&
                        kotlin.math.abs(typedV - derivedForces.shearKn) > 1e-6
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        ComputedLine(
                            stringResource(R.string.hordi_computed_wu),
                            derivedForces?.let { "%.2f".format(it.wuKnM2) } ?: "—",
                            stringResource(R.string.hordi_unit_kn_m2)
                        )
                        ComputedLine(
                            stringResource(R.string.hordi_computed_moment),
                            derivedForces?.let { "%.2f".format(it.momentKnM) } ?: "—",
                            stringResource(R.string.hordi_unit_knm)
                        )
                        ComputedLine(
                            stringResource(R.string.hordi_computed_shear),
                            derivedForces?.let { "%.2f".format(it.shearKn) } ?: "—",
                            stringResource(R.string.hordi_unit_kn)
                        )
                        // The proof is the calculation, substituted and cited, and it is the only place
                        // on this block where a sentence is allowed to appear.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            ProofPanel(showProof) {
                                val prov = runCatching {
                                    com.civileg.app.domain.entities.CodeProvisions.forCode(DesignCode.valueOf(designCode))
                                }.getOrNull()
                                val deadKnM2 = deadLoad.parseUserDouble()
                                val liveKnM2 = liveLoad.parseUserDouble()
                                val spanM = (span.parseUserDouble() ?: 0.0) / 1000.0
                                val spacingM = (ribSpacing.parseUserDouble() ?: 0.0) / 1000.0
                                if (derivedForces != null && prov != null && deadKnM2 != null && liveKnM2 != null) {
                                    AppText(
                                        stringResource(
                                            R.string.hordi_proof_wu,
                                            "%.2f".format(prov.loadFactorDead),
                                            "%.2f".format(prov.loadFactorLive),
                                            "%.2f".format(deadKnM2),
                                            "%.2f".format(liveKnM2),
                                            "%.2f".format(derivedForces.wuKnM2)
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    AppText(
                                        stringResource(
                                            R.string.hordi_proof_rib,
                                            "%.2f".format(derivedForces.wuKnM2),
                                            "%.3f".format(spacingM),
                                            "%.2f".format(derivedForces.wuRibKnM)
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    AppText(
                                        stringResource(
                                            R.string.hordi_proof_moment,
                                            "%.2f".format(derivedForces.wuRibKnM),
                                            "%.2f".format(spanM),
                                            "%.2f".format(derivedForces.momentKnM)
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    AppText(
                                        stringResource(
                                            R.string.hordi_proof_shear,
                                            "%.2f".format(derivedForces.wuRibKnM),
                                            "%.2f".format(spanM),
                                            "%.2f".format(derivedForces.shearKn)
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    AppText(
                                        stringResource(
                                            if (designCode == DesignCode.SBC.name) R.string.hordi_proof_clause_sbc
                                            else R.string.hordi_proof_clause_ecp
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (momentDiffers || shearDiffers) {
                                        AppText(
                                            stringResource(
                                                R.string.hordi_override_marked,
                                                if (momentDiffers) "%.2f".format(typedM ?: 0.0) else "—",
                                                "%.2f".format(derivedForces.momentKnM),
                                                if (shearDiffers) "%.2f".format(typedV ?: 0.0) else "—",
                                                "%.2f".format(derivedForces.shearKn)
                                            ),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                        AdvancedPanel(showForcesAdvanced) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = useManualForces,
                                    onCheckedChange = { checked -> useManualForces = checked; viewModel.clearResult() }
                                )
                                AppText(stringResource(R.string.hordi_manual_forces), style = MaterialTheme.typography.bodySmall)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PremiumInputField(
                                    designMoment, stringResource(R.string.hordi_in_moment), { viewModel.clearResult(); designMoment = it },
                                    modifier = Modifier.weight(1f)
                                )
                                PremiumInputField(
                                    designShear, stringResource(R.string.hordi_in_shear), { viewModel.clearResult(); designShear = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                item {
                    PremiumInputField(
                        cover, stringResource(R.string.hordi_in_cover), { viewModel.clearResult(); cover = it },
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
                                        viewModel.clearResult()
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
                                        viewModel.clearResult()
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
                                        viewModel.clearResult()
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
                                        viewModel.clearResult()
                                        loadCombination = combo
                                        loadCombinationExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (designCode == "ECP") {
                    item { JoistDetailInputCard(detailDraft) { viewModel.clearResult(); detailDraft = it } }
                }

                // ── Calculate Button ──────────────────────────────────
                item {
                    AppButton(
                        label = stringResource(R.string.hordi_slab_design_button),
                        onClick = {
                            viewModel.clearResult()
                            val derivedLoads = derivedHordiRibLoads(deadLoad, liveLoad, ribSpacing, span, designCode)
                            val effectiveMoment =
                                if (useManualForces) designMoment.parseUserDouble() else derivedLoads?.momentKnM
                            val effectiveShear =
                                if (useManualForces) designShear.parseUserDouble() else derivedLoads?.shearKn
                            viewModel.calculateHordiSlab(
                                fcu = fcu.parseUserDouble() ?: Double.NaN,
                                fy = fy.parseUserDouble() ?: Double.NaN,
                                ribWidth = ribWidth.parseUserDouble() ?: Double.NaN,
                                ribSpacing = ribSpacing.parseUserDouble() ?: Double.NaN,
                                totalThickness = totalThickness.parseUserDouble() ?: Double.NaN,
                                toppingThickness = toppingThickness.parseUserDouble() ?: Double.NaN,
                                span = span.parseUserDouble() ?: Double.NaN,
                                designMoment = effectiveMoment ?: Double.NaN,
                                designShear = effectiveShear ?: Double.NaN,
                                loadCombination = loadCombination,
                                designCode = designCode,
                                coverMm = cover.parseUserDouble() ?: Double.NaN,
                                barBondClass = barBondClass,
                                supportCondition = supportCondition,
                                loadingApplicability = loadingApplicability,
                                detailCase = detailDraft.toCase(
                                    span.parseUserDouble() ?: Double.NaN,
                                    effectiveMoment ?: Double.NaN,
                                    effectiveShear ?: Double.NaN,
                                    cover.parseUserDouble() ?: Double.NaN
                                )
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
                        item { BbsTableCard(panelEntries, title = "Partial panel bottom bars incl straight development, NOT complete BBS") }
                    } else if (panelBottom != null && panelBottom.reasons.isNotEmpty()) {
                        item { ResultDataCard(stringResource(R.string.hordi_card_panel_takeoff_na), listOf(stringResource(R.string.hordi_row_reason) to panelBottom.reasons.joinToString("; ")),
                            icon = Icons.Default.Warning, accentColor = Color(0xFFE53935)) }
                    }
                    if (bbsEntries.isNotEmpty() && panelEntries.isEmpty()) {
                        item { BbsTableCard(bbsEntries, title = "Review only: main bar bodies for ONE RIB, no end anchorage") }
                    }
                    val boqRows = runCatching { viewModel.reviewBoqRows() }.getOrDefault(emptyList())
                    if (boqRows.isNotEmpty()) {
                        item { BoqTableCard(boqRows, title = "Partial review quantities, not total member takeoff") }
                    }

                    // Reinforcement Result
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

                    // No default mesh, stirrups or support bars are presented
                    // as adopted design. The shared drawing awaits a real layout.
                    item {
                        ResultDataCard(stringResource(R.string.hordi_card_drawing_not_issued),
                            listOf(stringResource(R.string.hordi_row_reason) to "Anchorage, topping steel, stirrups, supports and cross ribs are not adopted by this engine"),
                            icon = Icons.Default.Warning, accentColor = Color(0xFFE53935))
                    }

                    // Code Notes
                    if (res.codeNotes.isNotEmpty()) {
                        item { FormulaCard(res.codeNotes, title = stringResource(R.string.hordi_slab_design_calculations)) }
                    }

                    // Export & Save
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                label = stringResource(R.string.hordi_btn_export_pdf),
                                onClick = { viewModel.exportToPdf(context) { } },
                                modifier = Modifier.weight(1f),
                                enabled = !isExporting,
                                loading = isExporting,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                icon = Icons.Default.PictureAsPdf
                            )
                            AppButton(
                                label = stringResource(R.string.hordi_btn_save),
                                onClick = { /* save */ },
                                modifier = Modifier.weight(1f),
                                enabled = false,
                                style = AppButtonStyle.Outline,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                icon = Icons.Default.Save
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
 * The loads a rib carries, or null while a field it needs is empty or impossible. The same expression feeds the
 * printed lines and the design, so the number on the page is the number the bars were designed from.
 */
private fun derivedHordiRibLoads(
    dead: String,
    live: String,
    spacingMm: String,
    spanMm: String,
    codeName: String
): HordiRibLoads? {
    val deadKnM2 = dead.parseUserDouble() ?: return null
    val liveKnM2 = live.parseUserDouble() ?: return null
    val spacing = spacingMm.parseUserDouble() ?: return null
    val spanM = (spanMm.parseUserDouble() ?: return null) / 1000.0
    if (spacing <= 0.0 || spanM <= 0.0 || deadKnM2 < 0.0 || liveKnM2 < 0.0) return null
    val code = runCatching { DesignCode.valueOf(codeName) }.getOrNull() ?: return null
    return hordiRibLoads(deadKnM2, liveKnM2, spacing, spanM, code)
}
