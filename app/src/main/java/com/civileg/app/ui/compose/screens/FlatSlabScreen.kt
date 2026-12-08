package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.entities.DesignCode
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import com.civileg.app.ui.theme.AppFontSize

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
import androidx.compose.ui.res.stringResource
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
import com.civileg.app.ui.compose.components.common.BbsTableCard
import com.civileg.app.ui.compose.components.common.SteelBasisNote
import com.civileg.app.domain.calculations.base.FlatSlabSteelBasis
import com.civileg.app.ui.compose.components.common.BoqTableCard
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import com.civileg.app.domain.calculations.utils.FlatSlabDetailing
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.compose.components.drawings.ProfessionalFlatSlabDrawing
import com.civileg.app.ui.compose.components.drawings.flatSlabDrawingSummary
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.viewmodel.FlatSlabViewModel
import com.civileg.app.utils.ComposeDrawingCaptureUtil
import com.civileg.app.utils.captureToAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.launch
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.compose.components.localizedCheckName
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextBlock
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlatSlabScreen(
    viewModel: FlatSlabViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val pdfCaptureLayer = ComposeDrawingCaptureUtil.rememberDrawingCaptureLayer()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = (config.screenWidthDp * density.density).toInt()
    val screenHeightPx = (config.screenHeightDp * density.density).toInt()

    val context = LocalContext.current

    // ── Input state ────────────────────────────────────────────────
    var panelType by remember { mutableStateOf(PanelType.INTERIOR) }
    var designMethod by remember { mutableStateOf(DesignMethod.DDM) }
    var designCode by remember { mutableStateOf(defaultDesignCode().name) }
    var lx by remember { mutableStateOf("6.0") }
    var ly by remember { mutableStateOf("7.5") }
    var slabThickness by remember { mutableStateOf("250") }
    var dropThickness by remember { mutableStateOf("0") }
    var dropSizeX by remember { mutableStateOf("0") }
    var dropSizeY by remember { mutableStateOf("0") }
    var columnWidth by remember { mutableStateOf("400") }
    var columnDepth by remember { mutableStateOf("400") }
    // Clear distance from the column face to the free edge. Empty is a real answer: the outer punching section is
    // then taken on the column face and the row says so. It is never filled with a number that reads as measured.
    var edgeOffset by remember { mutableStateOf("") }
    // The 8.10.2 limits the page used to state as assumed: span count each direction, the neighbouring span on each
    // side (blank = the panel ends the run there), and the column offset from the panel centreline.
    var spansX by remember { mutableStateOf("3") }
    var spansY by remember { mutableStateOf("3") }
    var prevSpanX by remember { mutableStateOf("") }
    var nextSpanX by remember { mutableStateOf("") }
    var prevSpanY by remember { mutableStateOf("") }
    var nextSpanY by remember { mutableStateOf("") }
    var columnOffsetX by remember { mutableStateOf("0") }
    var columnOffsetY by remember { mutableStateOf("0") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var liveLoad by remember { mutableStateOf("3.0") }
    var floorFinish by remember { mutableStateOf("2.0") }
    var clearCover by remember { mutableStateOf("25") }
    var showDropInputs by remember { mutableStateOf(false) }
    // An edited input makes the shown result stale: drop it so it cannot be read, exported or saved as the new case.
    LaunchedEffect(panelType, designMethod, designCode, lx, ly, slabThickness, dropThickness, dropSizeX, dropSizeY, columnWidth, columnDepth, edgeOffset, fcu, fy, liveLoad, floorFinish, clearCover, showDropInputs) { viewModel.clearResult() }

    val result by viewModel.result.observeAsState()
    val isLoading by viewModel.isLoading.observeAsState(false)
    val isExporting by viewModel.isExporting.observeAsState(false)
    val errorMsg by viewModel.error.observeAsState()

    // Lap and stock-length context for the bar schedule. The shared detailing helper needs the grades to
    // size a lap; when a grade does not parse this is null and the schedule says the laps are not applied.
    val slabLapContext = remember(designCode, fcu, fy, slabThickness) {
        FlatSlabDetailing.codeContext(
            runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP),
            fcu.toDoubleOrNull() ?: 0.0,
            fy.toDoubleOrNull() ?: 0.0,
            slabThickness.toDoubleOrNull() ?: 0.0
        )
    }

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
                title = { AppText(stringResource(R.string.fs_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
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
                // ── Panel Type Selector ─────────────────────────────
                item {
                    PremiumSectionHeader(
                        title = stringResource(R.string.fs_config_section),
                        icon = Icons.Default.ViewModule
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PanelType.entries.forEach { type ->
                            val selected = type == panelType
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                                shape = PremiumDesignSystem.ChipShape,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shadowElevation = if (selected) 4.dp else 0.dp
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.clickable { panelType = type }
                                ) {
                                    AppText(
                                        type.name,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = AppFontSize.Caption,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

// ── Design Code Selector ─────────────────────────────
item {
    CodeSelectorChips(
        selectedCode = designCode,
        codes = listOf("ECP" to "ECP 203", "ACI" to "ACI 318", "SBC" to "SBC 304"),
        onCodeSelected = { selected ->
            designCode = selected
            // The 8.10.2 fields are read by SBC and ACI only. On a switch to ECP they go back to their empty
            // defaults, so a later switch to a code that reads them cannot carry a stale number into a design.
            if (selected == "ECP") {
                spansX = "3"; spansY = "3"
                prevSpanX = ""; nextSpanX = ""; prevSpanY = ""; nextSpanY = ""
                columnOffsetX = "0"; columnOffsetY = "0"
            }
        }
    )
}

                // ── Geometry ──────────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.fs_geometry_section), icon = Icons.Default.SquareFoot) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = lx, onValueChange = { lx = it },
                            label = { AppText(stringResource(R.string.fs_lx), fontSize = AppFontSize.Small) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            shape = PremiumDesignSystem.InputShape, singleLine = true
                        )
                        OutlinedTextField(
                            value = ly, onValueChange = { ly = it },
                            label = { AppText(stringResource(R.string.fs_ly), fontSize = AppFontSize.Small) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            shape = PremiumDesignSystem.InputShape, singleLine = true
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(
                            slabThickness, stringResource(R.string.fs_slab_thk), { slabThickness = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            columnWidth, stringResource(R.string.fs_col_width), { columnWidth = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    PremiumInputField(
                        columnDepth, stringResource(R.string.fs_col_depth), { columnDepth = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Edge and corner panels only: the distance to the free edge drives the outer punching section
                // (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14). Leaving it empty is allowed and is reported on the row.
                if (panelType != PanelType.INTERIOR) {
                    item {
                        PremiumInputField(
                            edgeOffset, stringResource(R.string.fs_edge_offset), { edgeOffset = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        AppText(
                            stringResource(R.string.fs_edge_offset_note),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = AppFontSize.Caption
                        )
                    }
                }

                // The 8.10.2 limits belong to the direct design method, which SBC and ACI run. ECP runs the empirical
                // method 6-2-5-5-a with its own conditions, so the fields are not shown there: a block the selected
                // code does not read is a number the user types believing something uses it.
                if (designCode != "ECP") {
                // ── DDM limits (8.10.2) ───────────────────────────────
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PremiumInputField(
                            spansX, stringResource(R.string.fs_spans_x), { spansX = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            spansY, stringResource(R.string.fs_spans_y), { spansY = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PremiumInputField(
                            prevSpanX, stringResource(R.string.fs_prev_span_x), { prevSpanX = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            nextSpanX, stringResource(R.string.fs_next_span_x), { nextSpanX = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PremiumInputField(
                            prevSpanY, stringResource(R.string.fs_prev_span_y), { prevSpanY = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            nextSpanY, stringResource(R.string.fs_next_span_y), { nextSpanY = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PremiumInputField(
                            columnOffsetX, stringResource(R.string.fs_col_offset_x), { columnOffsetX = it },
                            modifier = Modifier.weight(1f)
                        )
                        PremiumInputField(
                            columnOffsetY, stringResource(R.string.fs_col_offset_y), { columnOffsetY = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    AppText(
                        stringResource(R.string.fs_ddm_limits_note),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = AppFontSize.Caption
                    )
                }

                }

                // ── Drop Panel Toggle ─────────────────────────────────
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().toggleable(value = showDropInputs, role = Role.Switch, onValueChange = { showDropInputs = it }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.fs_drop_panel), fontWeight = FontWeight.Medium, fontSize = AppFontSize.Body)
                        Switch(checked = showDropInputs, onCheckedChange = null)
                    }
                }
                if (showDropInputs) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PremiumInputField(
                                dropThickness, stringResource(R.string.fs_drop_thk), { dropThickness = it },
                                modifier = Modifier.weight(1f)
                            )
                            PremiumInputField(
                                dropSizeX, stringResource(R.string.fs_drop_size_x), { dropSizeX = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        PremiumInputField(
                            dropSizeY, stringResource(R.string.fs_drop_size_y), { dropSizeY = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // ── Material Properties ───────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.fs_materials_section), icon = Icons.Default.Science) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(fcu, stringResource(if (designCode == "ECP") R.string.fs_fcu else R.string.fs_fc), { fcu = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(fy, stringResource(R.string.fs_fy), { fy = it }, modifier = Modifier.weight(1f))
                    }
                }

                // ── Loading ───────────────────────────────────────────
                item { PremiumSectionHeader(stringResource(R.string.fs_loading_section), icon = Icons.Default.Layers) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PremiumInputField(liveLoad, stringResource(R.string.fs_live_load), { liveLoad = it }, modifier = Modifier.weight(1f))
                        PremiumInputField(floorFinish, stringResource(R.string.fs_floor_finish), { floorFinish = it }, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    PremiumInputField(
                        clearCover, stringResource(R.string.fs_clear_cover), { clearCover = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // ── Calculate Button ──────────────────────────────────
                item {
                    AppButton(
                        label = stringResource(R.string.fs_design_button),
                        onClick = {
                            viewModel.clearResult()
                            // Blank or non-numeric fields are rejected, never replaced by a default value.
                            fun num(v: String): Double? = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                            val nLx = num(lx); val nLy = num(ly); val nT = num(slabThickness)
                            val nCw = num(columnWidth); val nCd = num(columnDepth)
                            val nFcu = num(fcu); val nFy = num(fy); val nLive = num(liveLoad)
                            val nFin = num(floorFinish); val nCover = num(clearCover)
                            val nDropT = if (showDropInputs) num(dropThickness) else 0.0
                            val nDropX = if (showDropInputs) num(dropSizeX) else 0.0
                            val nDropY = if (showDropInputs) num(dropSizeY) else 0.0
                            // Blank is a real answer for the free-edge distance: null means the outline is built on
                            // the column face and the row states it. A filled field must be a positive number.
                            val nEdge = if (panelType == PanelType.INTERIOR || edgeOffset.isBlank()) null else num(edgeOffset)
                            if (panelType != PanelType.INTERIOR && edgeOffset.isNotBlank() && (nEdge == null || nEdge <= 0.0)) {
                                viewModel.reportInputError("Free edge: enter a number greater than zero, or leave it empty / المسافة إلى الحد الحر: أدخل رقماً أكبر من الصفر أو اتركها فارغة")
                                return@AppButton
                            }
                            // The 8.10.2 fields are read by SBC and ACI only: on ECP they are neither validated nor passed.
                            val ddmFieldsUsed = designCode != "ECP"
                            val nSpansX = if (ddmFieldsUsed) spansX.trim().toIntOrNull() else 3
                            val nSpansY = if (ddmFieldsUsed) spansY.trim().toIntOrNull() else 3
                            val nPrevX = if (!ddmFieldsUsed || prevSpanX.isBlank()) null else num(prevSpanX)?.times(1000.0)
                            val nNextX = if (!ddmFieldsUsed || nextSpanX.isBlank()) null else num(nextSpanX)?.times(1000.0)
                            val nPrevY = if (!ddmFieldsUsed || prevSpanY.isBlank()) null else num(prevSpanY)?.times(1000.0)
                            val nNextY = if (!ddmFieldsUsed || nextSpanY.isBlank()) null else num(nextSpanY)?.times(1000.0)
                            val nOffX = if (ddmFieldsUsed) num(columnOffsetX) else 0.0
                            val nOffY = if (ddmFieldsUsed) num(columnOffsetY) else 0.0
                            if (ddmFieldsUsed && (nSpansX == null || nSpansY == null || nSpansX < 1 || nSpansY < 1)) {
                                viewModel.reportInputError("Spans: enter a whole number of spans, one or more, in each direction / عدد البحور: أدخل عدداً صحيحاً أكبر من الصفر في كل اتجاه")
                                return@AppButton
                            }
                            val neighbourFields = listOf(prevSpanX to nPrevX, nextSpanX to nNextX, prevSpanY to nPrevY, nextSpanY to nNextY)
                            if (ddmFieldsUsed && neighbourFields.any { (raw, v) -> raw.isNotBlank() && (v == null || v <= 0.0) }) {
                                viewModel.reportInputError("Adjacent span: enter a length greater than zero, or leave it empty when the panel ends there / البحر المجاور: أدخل طولاً أكبر من الصفر أو اتركه فارغاً إذا انتهى اللوح عنده")
                                return@AppButton
                            }
                            if (ddmFieldsUsed && (nOffX == null || nOffY == null || nOffX < 0.0 || nOffY < 0.0)) {
                                viewModel.reportInputError("Column offset: enter zero or a positive length in mm / إزاحة العمود: أدخل صفراً أو طولاً موجباً بالمليمتر")
                                return@AppButton
                            }
                            val positives = listOf(nLx, nLy, nT, nCw, nCd, nFcu, nFy, nCover)
                            val nonNegatives = listOf(nLive, nFin, nDropT, nDropX, nDropY)
                            if (positives.any { it == null || it <= 0.0 } || nonNegatives.any { it == null || it < 0.0 }) {
                                viewModel.reportInputError("Check the inputs: every field must be a number (dimensions, strengths and cover greater than zero) / تأكد من إدخال أرقام صحيحة في كل الحقول")
                                return@AppButton
                            }
                            viewModel.calculateFlatSlab(
                                panelType = panelType, designMethod = designMethod,
                                lx = nLx!! * 1000.0,
                                ly = nLy!! * 1000.0,
                                slabThickness = nT!!,
                                dropThickness = nDropT!!,
                                dropSizeX = nDropX!!,
                                dropSizeY = nDropY!!,
                                columnWidth = nCw!!,
                                columnDepth = nCd!!,
                                fcu = nFcu!!,
                                fy = nFy!!,
                                liveLoad = nLive!!,
                                floorFinish = nFin!!,
                                numberOfFloors = 10, clearCover = nCover!!,
                                storyHeight = 3.0, designCode = designCode, edgeOffsetMm = nEdge,
                                spansX = nSpansX ?: 3, spansY = nSpansY ?: 3,
                                prevSpanX = nPrevX, nextSpanX = nNextX,
                                prevSpanY = nPrevY, nextSpanY = nNextY,
                                columnOffsetX = nOffX ?: 0.0, columnOffsetY = nOffY ?: 0.0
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
                                Icon(Icons.Default.Error, stringResource(R.string.error), tint = Color(0xFFE53935))
                                Spacer(modifier = Modifier.width(10.dp))
                                AppText(err, fontSize = AppFontSize.Medium, color = Color(0xFFE53935))
                            }
                        }
                    }
                }

                // ── Results ───────────────────────────────────────────
                result?.let { res ->
                    // The drop section starts closed and the page passes 0.0 for its three fields while it is, so a
                    // result computed with the section closed is a slab with no drop. A reader looking at the punching
                    // check cannot tell that from a slab whose drop was entered, so the card says which one this is.
                    if (!showDropInputs) item {
                        AppText(
                            stringResource(R.string.fs_drop_section_closed),
                            fontSize = AppFontSize.Medium,
                            color = Color(0xFFF57C00),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    if (designCode == "ACI") item {
                        AppText(stringResource(R.string.fs_aci_from_sbc_note), fontSize = AppFontSize.Medium, color = Color(0xFFF57C00),
                            modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    // Utilization Gauge
                    item {
                        // The notice stays although the check list below now carries the same sentence: removing a
                        // card is a layout change nobody has seen on a device, and a sentence printed twice is
                        // explainable where a missing card is not. The removal is its own change, with a render.
                        if (res.notAssessedReason != null) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color(0x1AF57C00)),
                                shape = PremiumDesignSystem.CardShape
                            ) {
                                AppText(res.notAssessedReason, fontSize = AppFontSize.Medium, color = Color(0xFFF57C00),
                                    modifier = Modifier.padding(14.dp))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        // The governing utilisation is shown whether or not the verdict is complete: the notice
                        // above says what is not assessed, this card says which check governs and by how much, and
                        // it is the same value and the same basis the report prints.
                        // The card reads the display rule, not the raw field: a marked result prints n/a and names the
                        // check that failed or could not be formed, and never the engine's 2.0 as a percentage.
                        SafetyStatusCard(
                            utilizationRatio = UtilizationDisplay.displayRatio(res), isSafe = res.isSafe,
                            markerCheck = UtilizationDisplay.markerCheckName(res),
                            basis = res.utilizationBasis,
                            title = "${stringResource(R.string.home_flat_slab)} — ${panelType.displayName}"
                        )
                    }

                    // Calculation Steps
                    if (res.calculationSteps.isNotEmpty()) {
                        item { CalculationStepsCard(res.calculationSteps, title = stringResource(R.string.fs_calc_steps_title)) }

                        val bbsEntries = runCatching {
                            BbsGenerator.generateFlatSlabBbs(
                                mark = "FS1",
                                result = res,
                                lxMm = (lx.toDoubleOrNull() ?: 6.0) * 1000.0,
                                lyMm = (ly.toDoubleOrNull() ?: 7.5) * 1000.0,
                                columnWidthMm = columnWidth.toDoubleOrNull() ?: 400.0,
                                columnDepthMm = columnDepth.toDoubleOrNull() ?: 400.0,
                                hasDrop = showDropInputs && (dropSizeX.toDoubleOrNull() ?: 0.0) > 0.0,
                                sourceSupported = designCode == "ECP",
                                lapContext = slabLapContext
                            )
                        }.getOrDefault(emptyList())
                        if (designCode != "ECP") item {
                            AppText(stringResource(R.string.fs_bbs_not_issued, BbsGenerator.flatSlabBbsWithheld(false, true, false).joinToString("; ")),
                                fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                        }
                        if (bbsEntries.isNotEmpty()) {
                            item { BbsTableCard(bbsEntries, title = stringResource(R.string.fs_bbs_title)) }
                            item {
                                val withheld = BbsGenerator.flatSlabBbsWithheld(
                                    hasDrop = showDropInputs && (dropSizeX.toDoubleOrNull() ?: 0.0) > 0.0, columnKnown = true,
                                    lapsApplied = slabLapContext != null)
                                AppText(stringResource(R.string.fs_bbs_incomplete_exclusions, withheld.joinToString("; ")),
                                    fontSize = AppFontSize.Small, color = Color(0xFFF57C00))
                            }
                        }

                        val boqRows = runCatching {
                            BoqEstimator.flatSlabRows(
                                res,
                                lx.toDoubleOrNull() ?: 6.0,
                                ly.toDoubleOrNull() ?: 7.5,
                                "FS1"
                            )
                        }.getOrDefault(emptyList())
                        if (boqRows.isNotEmpty()) {
                            item { BoqTableCard(boqRows, title = stringResource(R.string.fs_boq_title)) }
                        }
                    }

                    // Load Summary
                    item {
                        ResultDataCard(
                            stringResource(R.string.fs_load_summary),
                            listOf(
                                stringResource(R.string.fs_dead_load) to String.format("%.2f kN/m²", res.totalDeadLoad),
                                stringResource(R.string.fs_factored_wu) to String.format("%.2f kN/m²", res.totalFactoredLoad),
                                stringResource(R.string.fs_mox) to String.format("%.1f kN.m", res.panelMomentX),
                                stringResource(R.string.fs_moy) to String.format("%.1f kN.m", res.panelMomentY)
                            ),
                            icon = Icons.Default.Layers, accentColor = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    // Column Strip
                    item {
                        ResultDataCard(
                            stringResource(R.string.fs_col_strip),
                            listOf(
                                stringResource(R.string.fs_pos_m) to String.format("%.1f kN.m", res.columnStripMomentPos),
                                stringResource(R.string.fs_neg_m) to String.format("%.1f kN.m", res.columnStripMomentNeg),
                                stringResource(R.string.fs_top_rebar) to res.columnStripTopRebar.barString,
                                stringResource(R.string.fs_top_as) to String.format("%.0f/%.0f mm²", res.columnStripTopRebar.requiredArea, res.columnStripTopRebar.providedArea),
                                stringResource(R.string.fs_bot_rebar) to res.columnStripBotRebar.barString,
                                stringResource(R.string.fs_bot_as) to String.format("%.0f/%.0f mm²", res.columnStripBotRebar.requiredArea, res.columnStripBotRebar.providedArea),
                                stringResource(R.string.fs_width) to String.format("%.0f mm", res.columnStripWidthX)
                            ),
                            icon = Icons.Default.ViewColumn, accentColor = Color(0xFF1565C0)
                        )
                    }

                    // Middle Strip
                    item {
                        ResultDataCard(
                            stringResource(R.string.fs_mid_strip),
                            listOf(
                                stringResource(R.string.fs_pos_m) to String.format("%.1f kN.m", res.middleStripMomentPos),
                                stringResource(R.string.fs_neg_m) to String.format("%.1f kN.m", res.middleStripMomentNeg),
                                stringResource(R.string.fs_top_rebar) to res.middleStripTopRebar.barString,
                                stringResource(R.string.fs_bot_rebar) to res.middleStripBotRebar.barString
                            ),
                            icon = Icons.Default.ViewStream, accentColor = Color(0xFF2E7D32)
                        )
                    }

                    // Punching Shear
                    item {
                        ResultDataCard(
                            stringResource(R.string.fs_punching_shear),
                            listOf(
                                stringResource(R.string.fs_vu) to String.format("%.1f kN", res.punchingShearVu),
                                stringResource(R.string.fs_vc) to String.format("%.1f kN", res.punchingShearVc),
                                stringResource(R.string.fs_perimeter) to String.format("%.0f mm", res.punchingPerimeter),
                                stringResource(R.string.status) to if (res.punchingShearOk) stringResource(R.string.pass) + " ✓" else stringResource(R.string.fail) + " ✗"
                            ),
                            icon = Icons.Default.Shield,
                            accentColor = if (res.punchingShearOk) Color(0xFF2E7D32) else Color(0xFFE53935)
                        )
                    }

                    // Punching reinforcement
                    res.punchingReinforcement?.let { pr ->
                        item {
                            ResultDataCard(
                                stringResource(R.string.fs_shear_reinf),
                                listOf(
                                    stringResource(R.string.type) to stringResource(R.string.fs_shear_studs),
                                    stringResource(R.string.rebar_dia_label) to "φ${pr.diameter} mm",
                                    stringResource(R.string.rebar_bar_spacing_label) to "@${pr.spacing} mm",
                                    stringResource(R.string.total) to stringResource(R.string.fs_studs_count, pr.bars)
                                ),
                                icon = Icons.Default.Build, accentColor = Color(0xFFF57C00)
                            )
                        }
                    }

                    // Deflection
                    if (res.deflectionAssessed) item {
                        ResultDataCard(
                            stringResource(R.string.fs_deflection),
                            listOf(
                                stringResource(R.string.fs_long_term_delta) to String.format("%.2f mm", res.deflection),
                                stringResource(R.string.pile_allowable_set) to String.format("%.2f mm", res.allowableDeflection),
                                stringResource(R.string.status) to if (res.deflectionOk) stringResource(R.string.pass) + " ✓" else stringResource(R.string.fail) + " ✗"
                            ),
                            icon = Icons.Default.Straighten,
                            accentColor = if (res.deflectionOk) Color(0xFF2E7D32) else Color(0xFFE53935)
                        )
                    }

                    // Drop Panel
                    item {
                        ResultDataCard(
                            stringResource(R.string.fs_drop_panel),
                            listOf(
                                stringResource(R.string.fs_required) to if (res.dropRequired) stringResource(R.string.fs_yes) else stringResource(R.string.fs_no),
                                stringResource(R.string.fs_recommended) to String.format("%.0f mm", res.dropThickness)
                            ),
                            icon = Icons.Default.Dashboard,
                            accentColor = if (res.dropRequired) Color(0xFFF57C00) else Color(0xFF2E7D32)
                        )
                    }

                    // Quantities
                    item {
                        // The schedule total, the same figure the BOQ row prints. The engine value is an upper bound that no
                        // report uses, so it is not shown here as a quantity either: without a schedule the row says so.
                        val scheduleSteelKg = remember(res, designCode, lx, ly, clearCover, columnWidth, columnDepth, slabLapContext) {
                            if (designCode == "ECP") runCatching {
                                com.civileg.app.domain.calculations.utils.FlatSlabDetailing.scheduleSteelKg(
                                    res,
                                    (lx.toDoubleOrNull() ?: 6.0) * 1000.0, (ly.toDoubleOrNull() ?: 7.5) * 1000.0,
                                    clearCover.toDoubleOrNull() ?: 25.0,
                                    columnWidth.toDoubleOrNull() ?: 400.0, columnDepth.toDoubleOrNull() ?: 400.0,
                                    slabLapContext
                                )
                            }.getOrNull() else null
                        }
                        ResultDataCard(
                            stringResource(R.string.fs_quantities),
                            listOf(
                                stringResource(R.string.fs_concrete) to String.format("%.3f m³/panel", res.concreteVolumePerPanel),
                                stringResource(R.string.fs_steel) to (scheduleSteelKg?.let { String.format("%.1f kg/panel", it) }
                                    ?: stringResource(R.string.fs_steel_not_issued))
                            ),
                            icon = Icons.Default.Inventory2, accentColor = Color(0xFF6A1B9A)
                        )
                        SteelBasisNote(
                            FlatSlabSteelBasis.note(scheduleSteelKg),
                            if (scheduleSteelKg != null) R.string.fs_steel_basis else R.string.fs_steel_basis_none
                        )
                    }

                    // Safety Checks. The report's table lists the checks the engine produced and, under them, the
                    // item it could not assess with the reason; the card lists the same rows so the page and the filed
                    // report cannot disagree about what was checked. The notice above prints the same sentence until
                    // its removal is rendered and reviewed.
                    item {
                        SafetyCheckListRows(
                            res.safetyChecks.map {
                                SafetyCheckRow(localizedCheckName(it.name), String.format("%.1f / %.1f %s", it.calculated, it.limit, it.unit), it.passed, it.informational)
                            } + listOfNotNull(
                                res.notAssessedReason?.let {
                                    SafetyCheckRow(
                                        name = stringResource(R.string.check_not_assessed),
                                        detail = it,
                                        isSafe = false,
                                        notAssessed = true
                                    )
                                }
                            )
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
                                        AppText(stringResource(R.string.fs_warnings_title), fontWeight = FontWeight.Bold, fontSize = AppFontSize.Body, color = Color(0xFFFF9800))
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    res.warnings.forEach { w ->
                                        AppTextBlock("• $w", fontSize = AppFontSize.Small, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    // Drawing
                    item {
                        var selectedViewMode by remember { mutableStateOf(0) }
                        val drawingHeight = if (config.smallestScreenWidthDp >= 600) 580 else 480
                        val flatSlabBbsEntries = remember(res, designCode) {
                            runCatching {
                                BbsGenerator.generateFlatSlabBbs(
                                    "FS1", res,
                                    (lx.toDoubleOrNull() ?: 6.0) * 1000.0, (ly.toDoubleOrNull() ?: 7.5) * 1000.0,
                                    clearCover.toDoubleOrNull() ?: 25.0,
                                    columnWidth.toDoubleOrNull() ?: 400.0, columnDepth.toDoubleOrNull() ?: 400.0,
                                    showDropInputs && (dropThickness.toDoubleOrNull() ?: 0.0) > 0.0,
                                    sourceSupported = designCode == "ECP",
                                    lapContext = slabLapContext
                                )
                            }.getOrDefault(emptyList())
                        }

                        InteractiveDrawingScreen(
                            onExportDxf = { viewModel.exportToDxf(context) },
                            title = stringResource(R.string.fs_title),
                            subtitle = stringResource(R.string.fs_panel_plan_subtitle),
                            drawingHeightDp = drawingHeight,
                            viewModes = listOf(stringResource(R.string.view_all), stringResource(R.string.slab_view_plan), stringResource(R.string.fs_view_sec_a), stringResource(R.string.fs_view_sec_b), stringResource(R.string.fs_view_bbs)),
                            selectedViewMode = selectedViewMode,
                            onViewModeChanged = { selectedViewMode = it },
                            drawingContent = {
                                ProfessionalFlatSlabDrawing(
                                    lx = lx.toDoubleOrNull() ?: 6.0,
                                    ly = ly.toDoubleOrNull() ?: 7.5,
                                    slabThickness = slabThickness.toDoubleOrNull() ?: 250.0,
                                    columnWidth = columnWidth.toDoubleOrNull() ?: 400.0,
                                    columnDepth = columnDepth.toDoubleOrNull() ?: 400.0,
                                    dropSizeX = if (showDropInputs) (dropSizeX.toDoubleOrNull() ?: 0.0) else 0.0,
                                    dropSizeY = if (showDropInputs) (dropSizeY.toDoubleOrNull() ?: 0.0) else 0.0,
                                    colStripWidthX = res.columnStripWidthX,
                                    colStripWidthY = res.columnStripWidthY,
                                    punchingPerimeter = res.punchingPerimeter,
                                    colTopRebar = res.columnStripTopRebar,
                                    colBotRebar = res.columnStripBotRebar,
                                    midTopRebar = res.middleStripTopRebar,
                                    midBotRebar = res.middleStripBotRebar,
                                    isSafe = res.isSafe, notAssessed = res.notAssessedReason != null, panelType = panelType,
                                    designCode = runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP),
                                    bbsEntries = flatSlabBbsEntries,
                                    viewMode = selectedViewMode,
                                    resultSummary = flatSlabDrawingSummary(res, runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP)).let { sm ->
                                        // On the sheet, STEEL reads as the scheduled total so it matches the BBS
                                        // table beside it and the PDF BOQ. When the schedule is withheld the
                                        // engine upper bound stays, as in the PDF's "(upper bound)" row.
                                        if (flatSlabBbsEntries.isNotEmpty()) sm.copy(steelWeight = flatSlabBbsEntries.sumOf { it.totalWeightKg }) else sm
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        )
                    }

                    // Invisible capture layer for PDF export
                    item {
                        val flatSlabBbsEntries = remember(res, designCode) {
                            runCatching {
                                BbsGenerator.generateFlatSlabBbs(
                                    "FS1", res,
                                    (lx.toDoubleOrNull() ?: 6.0) * 1000.0, (ly.toDoubleOrNull() ?: 7.5) * 1000.0,
                                    clearCover.toDoubleOrNull() ?: 25.0,
                                    columnWidth.toDoubleOrNull() ?: 400.0, columnDepth.toDoubleOrNull() ?: 400.0,
                                    showDropInputs && (dropThickness.toDoubleOrNull() ?: 0.0) > 0.0,
                                    sourceSupported = designCode == "ECP",
                                    lapContext = slabLapContext
                                )
                            }.getOrDefault(emptyList())
                        }
                        ComposeDrawingCaptureUtil.DrawingCaptureArea(
                            captureLayer = pdfCaptureLayer,
                            widthPx = screenWidthPx,
                            heightPx = screenHeightPx
                        ) {
                            Box(modifier = Modifier.background(Color(0xFF1A1A2E))) {
                                ProfessionalFlatSlabDrawing(
                                    lx = lx.toDoubleOrNull() ?: 6.0,
                                    ly = ly.toDoubleOrNull() ?: 7.5,
                                    slabThickness = slabThickness.toDoubleOrNull() ?: 250.0,
                                    columnWidth = columnWidth.toDoubleOrNull() ?: 400.0,
                                    columnDepth = columnDepth.toDoubleOrNull() ?: 400.0,
                                    dropSizeX = if (showDropInputs) (dropSizeX.toDoubleOrNull() ?: 0.0) else 0.0,
                                    dropSizeY = if (showDropInputs) (dropSizeY.toDoubleOrNull() ?: 0.0) else 0.0,
                                    colStripWidthX = res.columnStripWidthX,
                                    colStripWidthY = res.columnStripWidthY,
                                    punchingPerimeter = res.punchingPerimeter,
                                    colTopRebar = res.columnStripTopRebar,
                                    colBotRebar = res.columnStripBotRebar,
                                    midTopRebar = res.middleStripTopRebar,
                                    midBotRebar = res.middleStripBotRebar,
                                    isSafe = res.isSafe, notAssessed = res.notAssessedReason != null, panelType = panelType,
                                    designCode = runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP),
                                    bbsEntries = flatSlabBbsEntries,
                                    resultSummary = flatSlabDrawingSummary(res, runCatching { DesignCode.valueOf(designCode) }.getOrDefault(DesignCode.ECP)).let { sm ->
                                        // On the sheet, STEEL reads as the scheduled total so it matches the BBS
                                        // table beside it and the PDF BOQ. When the schedule is withheld the
                                        // engine upper bound stays, as in the PDF's "(upper bound)" row.
                                        if (flatSlabBbsEntries.isNotEmpty()) sm.copy(steelWeight = flatSlabBbsEntries.sumOf { it.totalWeightKg }) else sm
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    // Code Notes
                    if (res.codeNotes.isNotEmpty()) {
                        item { FormulaCard(res.codeNotes, title = stringResource(R.string.fs_design_calcs_title)) }
                    }

                    // Export
                    item {
                        PremiumActionButtons(
                            onExportPdf = {
                                scope.launch {
                                    val captureBitmap = try {
                                        pdfCaptureLayer.captureToAndroidBitmap()
                                    } catch (_: Exception) { null }
                                    viewModel.pendingDrawingBitmap = captureBitmap
                                    viewModel.exportToPdf(context) {}
                                }
                            },
                            onSave = {}, isExporting = isExporting
                        )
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
                        AppText(stringResource(R.string.fs_calculating), fontSize = AppFontSize.Body, color = Color.Gray)
                    }
                }
            }
        }
        }
    }
}
