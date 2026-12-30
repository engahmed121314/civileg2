package com.civileg.app.ui.compose.screens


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
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.validation.FormValidator
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalWaffleSlabDrawing
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.domain.*
import com.civileg.app.ui.compose.components.*
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.viewmodel.WaffleSlabViewModel
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

/**
 * شاشة تصميم بلاطة الوافل — Waffle Slab Design Screen
 * Scoped internal-rib review. Full design and fabrication outputs are withheld.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaffleSlabScreen(
    viewModel: WaffleSlabViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current

    val scope = rememberCoroutineScope()

    // ── Input state ────────────────────────────────────────────────
    var supportCase by remember { mutableStateOf(WaffleSlabDesign.SupportCase.UNSPECIFIED) }
    // No position is preselected. The head check takes the transferred moment to the critical section the
    // column's position gives, so the page asks rather than assuming an interior column.
    var columnPosition by remember { mutableStateOf<com.civileg.app.domain.calculations.ColumnPosition?>(null) }
    // The two inputs an edge or corner head check needs, both with no default: the free-edge distance that 4-2-2-4
    // truncates the perimeter by, and the column's design load, which 6-2-5-7 takes as given. Blank means not entered,
    // and the engine refuses the case by name rather than checking a number the page invented.
    var freeEdgeDistance by remember { mutableStateOf("") }
    var columnReaction by remember { mutableStateOf("") }
    var designCode by remember { mutableStateOf(defaultDesignCode().name) }
    var lx by remember { mutableStateOf("6000") }
    var ly by remember { mutableStateOf("7500") }
    var ribSpacing by remember { mutableStateOf("600") }
    var ribWidth by remember { mutableStateOf("150") }
    var ribHeight by remember { mutableStateOf("300") }
    var toppingThickness by remember { mutableStateOf("50") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var liveLoad by remember { mutableStateOf("3") }
    var deadLoad by remember { mutableStateOf("3") }
    var clearCover by remember { mutableStateOf("25") }
    var spanBasis by remember { mutableStateOf(WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE) }
    var supportWidth by remember { mutableStateOf("") }

    val result by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val errorMsg by viewModel.error.observeAsState()

    LaunchedEffect(lx, ly, ribSpacing, ribWidth, ribHeight, toppingThickness, fcu, fy, liveLoad, deadLoad, clearCover, designCode, supportCase, spanBasis, supportWidth, columnPosition, freeEdgeDistance, columnReaction) {
        viewModel.clearResult()
    }

    // Show errors via Snackbar
    val snackbarHostState = remember { SnackbarHostState() }

    // Which view the drawing shows. Hoisted here, above the list: a remember inside a LazyColumn item is legal only
    // inside item { }, and a state held in a row is lost the moment that row scrolls out of composition.
    var drawingViewMode by remember { mutableStateOf(0) }
    LaunchedEffect(errorMsg) {
        errorMsg?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.waffle_slab_title), fontWeight = FontWeight.Bold) },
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
                        title = stringResource(R.string.waffle_slab_config),
                        icon = Icons.Default.ViewModule
                    )
                }

                // Design Code Selector
                item {
                    CodeSelectorChips(
                        selectedCode = designCode,
                        codes = listOf("ECP" to "ECP 203", "ACI" to "ACI 318 (SBC 304 text)", "SBC" to "SBC 304"),
                        onCodeSelected = { designCode = it }
                    )
                }

                item {
                    Column {
                        AppText(stringResource(R.string.wfs_support))
                        WaffleSlabDesign.SupportCase.values().forEach { option ->
                            // The support case decides whether the page designs at all, so the case that produced a
                            // result has to be selectable by name rather than by guessing at a sibling control:
                            // waffle_support_unspecified, waffle_support_on_beams, waffle_support_on_columns.
                            val optionTag = "waffle_support_" + option.name.lowercase(java.util.Locale.ROOT)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = supportCase == option,
                                    onClick = { supportCase = option },
                                    modifier = Modifier.testTag(optionTag)
                                )
                                AppText(when (option) {
                                    WaffleSlabDesign.SupportCase.UNSPECIFIED -> stringResource(R.string.wfs_select)
                                    WaffleSlabDesign.SupportCase.ON_BEAMS -> stringResource(R.string.wfs_beams)
                                    WaffleSlabDesign.SupportCase.ON_COLUMNS -> stringResource(R.string.wfs_columns)
                                })
                            }
                        }
                        if (supportCase == WaffleSlabDesign.SupportCase.ON_COLUMNS) {
                            // The position decides whether the head check can be formed at all: the interior section is
                            // read from the print, the edge and corner sections are refused with their reason.
                            Spacer(Modifier.height(8.dp))
                            AppText(stringResource(R.string.wfs_column_position))
                            com.civileg.app.domain.calculations.ColumnPosition.entries.forEach { option ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = columnPosition == option,
                                        onClick = { columnPosition = option },
                                        modifier = Modifier.testTag("waffle_position_" + option.name.lowercase(java.util.Locale.ROOT))
                                    )
                                    AppText(when (option) {
                                        com.civileg.app.domain.calculations.ColumnPosition.INTERIOR -> stringResource(R.string.column_position_interior)
                                        com.civileg.app.domain.calculations.ColumnPosition.EDGE -> stringResource(R.string.column_position_edge)
                                        com.civileg.app.domain.calculations.ColumnPosition.CORNER -> stringResource(R.string.column_position_corner)
                                    })
                                }
                            }
                            // Only an edge or corner column has a free edge and needs a reaction the app cannot derive.
                            // The two fields appear for those positions and for no other, and neither carries a default.
                            if (columnPosition == com.civileg.app.domain.calculations.ColumnPosition.EDGE ||
                                columnPosition == com.civileg.app.domain.calculations.ColumnPosition.CORNER
                            ) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = freeEdgeDistance,
                                        onValueChange = { freeEdgeDistance = it },
                                        label = { AppText(stringResource(R.string.wfs_free_edge_distance), fontSize = 12.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f).testTag("waffle_free_edge_distance"),
                                        shape = PremiumDesignSystem.InputShape, singleLine = true
                                    )
                                    OutlinedTextField(
                                        value = columnReaction,
                                        onValueChange = { columnReaction = it },
                                        label = { AppText(stringResource(R.string.wfs_column_reaction), fontSize = 12.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f).testTag("waffle_column_reaction"),
                                        shape = PremiumDesignSystem.InputShape, singleLine = true
                                    )
                                }
                                AppText(stringResource(R.string.wfs_edge_inputs_note))
                            }
                        }
                    }
                }

                // ── Geometry ──────────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.waffle_slab_geometry), icon = Icons.Default.SquareFoot) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = lx, onValueChange = { lx = it },
                            label = { AppText(stringResource(R.string.wfs_lx), fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = PremiumDesignSystem.InputShape, singleLine = true
                        )
                        OutlinedTextField(
                            value = ly, onValueChange = { ly = it },
                            label = { AppText(stringResource(R.string.wfs_ly), fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = PremiumDesignSystem.InputShape, singleLine = true
                        )
                    }
                }
                item {
                    CodeSelectorChips(
                        selectedCode = spanBasis.name,
                        codes = listOf(
                            WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE.name to stringResource(R.string.wfs_span_c2c),
                            WaffleSlabDesign.SpanBasis.CLEAR.name to stringResource(R.string.wfs_span_clear)
                        ),
                        onCodeSelected = { spanBasis = WaffleSlabDesign.SpanBasis.valueOf(it) }
                    )
                }
                item {
                    PremiumInputField(
                        supportWidth,
                        stringResource(R.string.wfs_support_width),
                        { supportWidth = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            ribSpacing, stringResource(R.string.wfs_spacing), { ribSpacing = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            ribWidth, stringResource(R.string.wfs_width), { ribWidth = it },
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
                            ribHeight, stringResource(R.string.wfs_height), { ribHeight = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            toppingThickness, stringResource(R.string.wfs_topping), { toppingThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                // ── Material Properties ───────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.waffle_slab_material_properties), icon = Icons.Default.Science) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(fcu, if (designCode == "ECP") "fcu cube (MPa)" else "f'c cylinder (MPa), entered directly", { fcu = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(fy, "fy (MPa)", { fy = it }, modifier = Modifier.weight(1f))
                    }
                }

                // ── Loading ───────────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.waffle_slab_loading), icon = Icons.Default.Layers) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(liveLoad, stringResource(R.string.wfs_live), { liveLoad = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(deadLoad, stringResource(R.string.wfs_dead), { deadLoad = it }, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    PremiumInputField(
                        clearCover, stringResource(R.string.wfs_cover), { clearCover = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── Calculate Button ──────────────────────────────────
                item {
                    AppButton(
                        label = stringResource(R.string.waffle_slab_design_button),
                        onClick = {
                            viewModel.clearResult()
                            viewModel.calculateWaffleSlab(
                                lx = lx.toDoubleOrNull() ?: Double.NaN,
                                ly = ly.toDoubleOrNull() ?: Double.NaN,
                                ribSpacing = ribSpacing.toDoubleOrNull() ?: Double.NaN,
                                ribWidth = ribWidth.toDoubleOrNull() ?: Double.NaN,
                                ribHeight = ribHeight.toDoubleOrNull() ?: Double.NaN,
                                toppingThickness = toppingThickness.toDoubleOrNull() ?: Double.NaN,
                                // Neither is an input on this page: 0 means "not entered", which is what makes the
                                // engine derive the head and the column it ran with and stamp them on the result.
                                solidHeadSize = 0.0,
                                columnWidth = 0.0,
                                fcu = fcu.toDoubleOrNull() ?: Double.NaN,
                                fy = fy.toDoubleOrNull() ?: Double.NaN,
                                liveLoad = liveLoad.toDoubleOrNull() ?: Double.NaN,
                                deadLoad = deadLoad.toDoubleOrNull() ?: Double.NaN,
                                clearCover = clearCover.toDoubleOrNull() ?: Double.NaN,
                                designCode = designCode,
                                supportCase = supportCase,
                                columnPlacement = WafflePageInputs.placement(columnPosition, freeEdgeDistance),
                                columnReactionKn = WafflePageInputs.columnReactionKn(columnReaction),
                                spanBasis = spanBasis,
                                supportWidthMm = supportWidth.toDoubleOrNull() ?: 0.0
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
                    item {
                        // The status line carries the result's own verdict, in the same precedence the exported report
                        // uses. It used to print "Listed checks passed" whenever no check had failed, which is true of a
                        // case the page refused to design: no check failed because no check ran. A refusal now says it
                        // was not designed, with the reason the engine gave, and a result carrying no check at all says
                        // that rather than passing over an empty set.
                        val statusText = when {
                            res.hasFailedChecks -> stringResource(R.string.wfs_fail)
                            res.refusalReason != null ->
                                stringResource(R.string.wfs_not_designed, res.refusalReason.orEmpty())
                            res.safetyChecks.isEmpty() -> stringResource(R.string.wfs_no_checks)
                            else -> stringResource(R.string.wfs_incomplete)
                        }
                        ResultDataCard(stringResource(R.string.wfs_review), listOf(stringResource(R.string.wfs_status) to statusText), icon = Icons.Default.Info)
                    }

                    // ── Drawing ───────────────────────────────────────────
                    // The member the engine designs, drawn: plan coffer grid and solid heads, a section through the ribs
                    // with the topping, the head detail, and the bar schedule. Every dimension is the page's own input and
                    // every bar is the result's own: nothing here is a number the design did not produce, except the solid
                    // head and column sizes, which the waffle result does not carry and which the slab page draws with the
                    // same two constants, so both pages draw the same member.
                    val drawLx = FormValidator.parseNumber(lx)
                    val drawLy = FormValidator.parseNumber(ly)
                    val drawRibSpacing = FormValidator.parseNumber(ribSpacing)
                    val drawRibWidth = FormValidator.parseNumber(ribWidth)
                    val drawRibHeight = FormValidator.parseNumber(ribHeight)
                    val drawTopping = FormValidator.parseNumber(toppingThickness)
                    val drawCover = FormValidator.parseNumber(clearCover)
                    val rib = res.ribDesign
                    if (rib != null && drawLx != null && drawLy != null && drawRibSpacing != null &&
                        drawRibWidth != null && drawRibHeight != null && drawTopping != null && drawCover != null
                    ) item {
                        InteractiveDrawingScreen(
                            title = stringResource(R.string.waffle_drawing_title),
                            // Said in words, not left to a gap: the engine designs the rib bottom steel and no top mesh.
                            subtitle = stringResource(R.string.waffle_drawing_subtitle) + " " +
                                stringResource(R.string.waffle_drawing_no_top_mesh),
                            viewModes = listOf(
                                stringResource(R.string.view_all),
                                stringResource(R.string.slab_view_plan),
                                stringResource(R.string.view_section),
                                stringResource(R.string.slab_view_detail)
                            ),
                            selectedViewMode = drawingViewMode,
                            onViewModeChanged = { drawingViewMode = it },
                            onExportDxf = { viewModel.exportToDxf(context) },
                            drawingContent = {
                                ProfessionalWaffleSlabDrawing(
                                    lx = drawLx,
                                    ly = drawLy,
                                    ribSpacing = drawRibSpacing,
                                    ribWidth = drawRibWidth,
                                    ribHeight = drawRibHeight,
                                    toppingThickness = drawTopping,
                                    // The head and column the design ran with, stamped by the engine: no literal
                                    // here, so the drawing's own fallback covers a refusal and nothing else.
                                    solidHeadSize = res.solidHeadSizeMm,
                                    columnWidth = res.columnWidthMm,
                                    ribBottomDia = rib.flexureReinforcement.diameter.toDouble(),
                                    ribBottomCount = rib.flexureReinforcement.bars.coerceAtLeast(2),
                                    // The waffle engine designs no top mesh, so none is drawn: passing the rib's shear
                                    // links here would put a bar on the sheet that the design never chose.
                                    ribTopDia = 0.0,
                                    ribTopCount = 0,
                                    headBottomDia = rib.flexureReinforcement.diameter.toDouble(),
                                    headBottomCount = rib.flexureReinforcement.bars.coerceAtLeast(2),
                                    cover = drawCover,
                                    viewMode = drawingViewMode,
                                    designCode = DesignCode.valueOf(designCode),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        )
                    }

                    // Rib Design
                    res.ribDesign?.let { rib ->
                        item {
                            ResultDataCard(
                                stringResource(R.string.wfs_x),
                                ribRows(rib),
                                icon = Icons.Default.ViewColumn,
                                accentColor = if (rib.isSafe) Color(0xFF546E7A) else Color(0xFFE53935)
                            )
                        }
                    }
                    // A page that designs no rib states it in the same card, so the absence is read as an answer.
                    if (res.ribDesign == null) item {
                        ResultDataCard(
                            stringResource(R.string.wfs_x),
                            listOf(stringResource(R.string.wfs_rib_not_calculated) to
                                (res.ribDesignNotComputedReason ?: "not calculated: the engine produced no rib design for this case")),
                            icon = Icons.Default.ViewColumn,
                            accentColor = Color(0xFFE53935)
                        )
                    }

                    res.headPunching?.let { hp -> item {
                        // The three values on their own lines, so a failure names which half moved it. The transferred
                        // stress is the one that rests on a preliminary moment, and the card says so on the same line.
                        ResultDataCard(
                            "Head punching (ECP 203 6-2-5-7-1, interior column)",
                            listOf(
                                "Vertical load Qup/(bo d)" to String.format(java.util.Locale.US, "%.3f N/mm2", hp.verticalStressMpa),
                                "Transferred moment (M_fy = 0.45 M0, ECP empirical, preliminary)" to
                                    String.format(java.util.Locale.US, "%.3f N/mm2", hp.transferredStressMpa),
                                "Sum" to String.format(java.util.Locale.US, "%.3f N/mm2", hp.totalStressMpa),
                                "Resistance" to String.format(java.util.Locale.US, "%.3f N/mm2", hp.capacityMpa),
                                "gamma_q" to String.format(java.util.Locale.US, "%.4f", hp.transfer.gammaQ)
                            ),
                            icon = Icons.Default.Warning,
                            accentColor = if (hp.isSafe) Color(0xFF546E7A) else Color(0xFFE53935)
                        )
                    } }

                    if (res.concreteVolume > 0.0) item {
                        ResultDataCard(stringResource(R.string.wfs_geometry), listOf(stringResource(R.string.wfs_concrete) to String.format("%.3f m³", res.concreteVolume)), icon = Icons.Default.Inventory2)
                    }

                    res.ribDesignY?.let { rib -> item {
                        ResultDataCard(stringResource(R.string.wfs_y), ribRows(rib), icon = Icons.Default.ViewColumn, accentColor = if (rib.isSafe) Color(0xFF546E7A) else Color(0xFFE53935))
                    } }
                    if (res.ribDesignY == null) item {
                        ResultDataCard(
                            stringResource(R.string.wfs_y),
                            listOf(stringResource(R.string.wfs_rib_not_calculated) to
                                (res.ribDesignNotComputedReason ?: "not calculated: the engine produced no rib design for this case")),
                            icon = Icons.Default.ViewColumn,
                            accentColor = Color(0xFFE53935)
                        )
                    }
                    // Safety Checks List
                    if (res.safetyChecks.isNotEmpty()) {
                        item {
                            SafetyCheckList(res.safetyChecks.map {
                                Triple(localizedCheckName(it.name), WaffleSlabDesign.checkRowText(it.calculated, it.limit, it.unit), it.passed)
                            })
                        }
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
                                        AppText(stringResource(R.string.waffle_slab_warnings), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFFF9800))
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    res.warnings.forEach { w ->
                                        AppTextBlock("• $w", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    // Code Notes
                    if (res.codeNotes.isNotEmpty()) {
                        item { FormulaCard(res.codeNotes, title = stringResource(R.string.waffle_slab_design_calculations)) }
                    }

                    // Export & Save
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                label = "Export PDF",
                                testTag = "waffle_slab_export_pdf",
                                onClick = {
                                    scope.launch {
                                        viewModel.exportToPdf(context) { file -> }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !isExporting,
                                loading = isExporting,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                icon = Icons.Default.PictureAsPdf
                            )
                            AppButton(
                                label = "Save",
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
                            AppText(stringResource(R.string.waffle_slab_calculating), fontSize = 14.sp, color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Rows of one rib card: bars, steel, depth, shear demand against capacity, utilization and the check.
 * A capacity or a demand that was not computed is never printed as a number.
 */
@Composable
private fun ribRows(rib: WaffleSlabDesign.RibDesignResult): List<Pair<String, String>> {
    // The card read isSafe alone, so a rib whose shear gate closed printed FAIL: a calculated check failed,
    // under a Vc row saying the shear was not assessed. The marker is the rib saying no ratio was measured;
    // when it is set, the check row says what is missing and the two rows above stop printing a stand-in.
    val notCalculated = rib.utilizationIsFailureMarker || !rib.utilizationRatio.isFinite()
    val marker = rib.utilizationMarkerCheck?.takeIf { it.isNotBlank() }
    return listOf(
        stringResource(R.string.waffle_slab_bottom_bars) to WaffleSlabDesign.ribBarText(rib),
        stringResource(R.string.wfs_as) to String.format("%.0f / %.0f mm²", rib.flexureReinforcement.providedArea, rib.flexureReinforcement.requiredArea),
        stringResource(R.string.wfs_d) to String.format("d = %.1f mm", rib.ribEffectiveDepthMm),
        stringResource(R.string.wfs_vu) to if (rib.shearDemandKn.isFinite()) String.format("Vu = %.1f kN", rib.shearDemandKn) else "-",
        stringResource(R.string.wfs_shear) to when {
            rib.shearReinforcement.concreteShearCapacity.isFinite() -> String.format("Vc = %.1f kN", rib.shearReinforcement.concreteShearCapacity)
            notCalculated -> stringResource(R.string.wfs_shear_not_computed)
            else -> stringResource(R.string.wfs_shear_not_assessed)
        },
        stringResource(R.string.wfs_util) to if (notCalculated) "-"
            else String.format("%.1f%%", rib.utilizationRatio * 100) +
                if (rib.shearReinforcement.concreteShearCapacity.isFinite()) "" else " " + stringResource(R.string.wfs_util_flexure_only),
        stringResource(R.string.wfs_check) to when {
            notCalculated -> stringResource(R.string.wfs_check_not_calculated, marker ?: stringResource(R.string.wfs_shear_not_computed))
            rib.isSafe -> stringResource(R.string.wfs_pass)
            else -> stringResource(R.string.wfs_fail)
        }
    )
}
