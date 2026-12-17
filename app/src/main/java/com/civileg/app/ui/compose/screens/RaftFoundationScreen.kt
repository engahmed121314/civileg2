package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.RaftFormParser
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.drawings.DxfSheetView
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.utils.ExportUtils
import com.civileg.app.viewmodel.RaftFoundationViewModel

/** One column row of the raft form; every field is a string so a blank stays blank (never replaced by a default). */
private class RaftColumnRow(x: String, y: String, w: String, d: String, pu: String, ps: String) {
    var x by mutableStateOf(x)
    var y by mutableStateOf(y)
    var w by mutableStateOf(w)
    var d by mutableStateOf(d)
    var pu by mutableStateOf(pu)
    var ps by mutableStateOf(ps)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaftFoundationScreen(
    viewModel: RaftFoundationViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val error by viewModel.error.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val failLabel = stringResource(R.string.raft_fail)
    val errFields = stringResource(R.string.raft_err_fields)
    val errColumns = stringResource(R.string.raft_err_columns)
    val errOutside = stringResource(R.string.raft_err_outside)
    val errOverlap = stringResource(R.string.raft_err_overlap)
    LaunchedEffect(error) { error?.let { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long) } }

    var raftB by remember { mutableStateOf("6000") }
    var raftL by remember { mutableStateOf("6000") }
    var thickness by remember { mutableStateOf("600") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var cover by remember { mutableStateOf("") } // blank = the selected code's minimum cover
    var esoil by remember { mutableStateOf("") } // blank = not entered; feeds only the ECP 6-7-3-2 rigidity check
    var subgrade by remember { mutableStateOf("") }
    // The stock length the bars are cut from. Blank = not entered: the bar schedule, the lap count and the tonnage are withheld.
    var stock by remember { mutableStateOf("") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    // A target column spacing for the starting layout. It generates centres only - size and loads stay blank - so the
    // grid is a place to start typing rather than a design the page decided.
    var columnSpacing by remember { mutableStateOf("") }
    // The strength entry is fcu (cube) for ECP and f'c (cylinder) for SBC/ACI; no conversion is applied, so switching between them clears it.
    var strengthNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    // One blank row. The page used to open on a four-column grid at 1500/4500 with 400 x 400 columns and loads of
    // Pu 1500 / Ps 1000: a layout and four loads the user never entered, which the design then used and the page
    // presented as his. A number he did not enter must not reach a check, so nothing is seeded - not the centres,
    // not the sizes, not the loads - and the row above the list says what each column needs.
    val columns = remember { mutableStateListOf(RaftColumnRow("", "", "", "", "", "")) }
    fun currentForm() = RaftFormParser.Form(
        raftB, raftL, thickness, soil, fcu, fy, cover, esoil, subgrade, selectedCode,
        columns.map { RaftFormParser.ColumnText(it.x, it.y, it.w, it.d, it.pu, it.ps) },
        stock = stock
    )
    // An edited input makes the shown result stale: drop it so it cannot be read or exported as the new case.
    val signature = RaftFormParser.signature(currentForm())
    LaunchedEffect(signature) { viewModel.clearResult() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.raft_title), fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AppText(stringResource(R.string.raft_section_raft_soil), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(raftB, stringResource(R.string.raft_width), { raftB = it }, Modifier.weight(1f))
                    StrapInputField(raftL, stringResource(R.string.raft_length), { raftL = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(thickness, stringResource(R.string.raft_thickness), { thickness = it }, Modifier.weight(1f))
                    StrapInputField(soil, stringResource(R.string.raft_soil), { soil = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(fcu, if (selectedCode == DesignCode.ECP) stringResource(R.string.steel_fcu_mpa) else stringResource(R.string.slab_fc_cylinder_label), { fcu = it; strengthNotice = null }, Modifier.weight(1f))
                    StrapInputField(fy, stringResource(R.string.steel_fy_mpa), { fy = it }, Modifier.weight(1f))
                    StrapInputField(cover, stringResource(R.string.raft_cover_optional), { cover = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(esoil, stringResource(R.string.raft_esoil_optional), { esoil = it }, Modifier.weight(1f))
                    StrapInputField(subgrade, stringResource(R.string.raft_subgrade_optional), { subgrade = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Decides the bar lengths, the lap count and the tonnage; with it blank the schedule and the quantities are withheld.
                    StrapInputField(stock, stringResource(R.string.raft_stock_required), { stock = it }, Modifier.weight(1f))
                }
            }
            item {
                DesignCodeSelectorRow(selectedCode = selectedCode, onCodeSelected = { code ->
                    if ((selectedCode == DesignCode.ECP) != (code == DesignCode.ECP)) {
                        strengthNotice = Pair(selectedCode == DesignCode.ECP, fcu)
                        fcu = ""
                    }
                    selectedCode = code
                })
            }
            strengthNotice?.let { n ->
                item {
                    AppText(
                        stringResource(if (n.first) R.string.slab_fcu_cleared else R.string.slab_fc_cleared, n.second.ifBlank { "-" }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            item {
                AppText(
                    stringResource(R.string.raft_columns_hint),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
                )
            }
            columns.forEachIndexed { i, c ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            AppText("C${i + 1}", fontWeight = FontWeight.Bold)
                            if (columns.size > 1) TextButton(onClick = { columns.remove(c) }) { AppText(stringResource(R.string.raft_remove)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.x, "x (mm)", { c.x = it }, Modifier.weight(1f))
                            StrapInputField(c.y, "y (mm)", { c.y = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.w, stringResource(R.string.raft_col_width), { c.w = it }, Modifier.weight(1f))
                            StrapInputField(c.d, stringResource(R.string.raft_col_depth), { c.d = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.pu, "Pu (kN)", { c.pu = it }, Modifier.weight(1f))
                            StrapInputField(c.ps, "Ps (kN)", { c.ps = it }, Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                AppText(stringResource(R.string.raft_columns_waiting), style = MaterialTheme.typography.bodySmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = columnSpacing,
                        onValueChange = { columnSpacing = it },
                        label = { AppText(stringResource(R.string.raft_col_spacing)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AppButton(
                        label = stringResource(R.string.raft_generate_grid),
                        onClick = {
                            val grid = RaftFormParser.startingGrid(raftB, raftL, columnSpacing)
                            if (grid == null) {
                                viewModel.reportInputError(errFields)
                            } else {
                                columns.clear()
                                grid.forEach { columns.add(RaftColumnRow(it.x, it.y, it.w, it.d, it.pu, it.ps)) }
                            }
                        },
                        style = AppButtonStyle.Outline
                    )
                }
                AppButton(label = stringResource(R.string.raft_add_column), onClick = { columns.add(RaftColumnRow("", "", "", "", "", "")) }, style = AppButtonStyle.Outline)
            }
            item {
                AppButton(
                    label = stringResource(R.string.calculate),
                    onClick = {
                        viewModel.clearResult()
                        when (val parsed = RaftFormParser.parse(currentForm())) {
                            is RaftFormParser.Parsed.Ok -> viewModel.calculate(parsed.input)
                            is RaftFormParser.Parsed.Rejected ->
                                viewModel.reportInputError(
                                    when (parsed.problem) {
                                        RaftFormParser.Problem.FIELDS -> errFields
                                        RaftFormParser.Problem.COLUMNS -> errColumns
                                        RaftFormParser.Problem.OUTSIDE_FOOTPRINT -> errOutside
                                        RaftFormParser.Problem.OVERLAP -> errOverlap
                                    })
                        }
                    }
                )
            }

            result?.let { res ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Verdict: SAFE or NOT SAFE only. Checks pass but the rigid method is not shown to apply:
                            // blank soil values get a plain input prompt (user-input state), a failed 6-7-3-2 gets its own line.
                            val rigidityPrompt = stringResource(
                                when {
                                    res.rigidity.krX == null && res.rigidity.needsK && res.rigidity.beta == null -> R.string.raft_rigidity_enter_esoil_k
                                    res.rigidity.krX == null -> R.string.raft_rigidity_enter_esoil
                                    else -> R.string.raft_rigidity_enter_k
                                }
                            )
                            AppText(
                                when {
                                    res.isSafe -> stringResource(R.string.raft_safe)
                                    !res.checksOk -> stringResource(R.string.raft_unsafe)
                                    res.rigidity.status == RaftFoundationEngine.RigidStatus.NOT_RIGID -> stringResource(R.string.raft_rigidity_not_rigid)
                                    else -> rigidityPrompt
                                },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                color = if (res.isSafe) MaterialTheme.colorScheme.primary
                                    else if (res.checksOk && res.rigidity.status != RaftFoundationEngine.RigidStatus.NOT_RIGID) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.error
                            )
                            RaftRow(stringResource(R.string.raft_service_pressure), res.serviceCornerPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa")
                            RaftRow(stringResource(R.string.raft_allow_net), "%.1f kPa".format(res.allowableNetKpa))
                            RaftRow(stringResource(R.string.raft_soil_bearing), okText(failLabel, res.bearingOk))
                            RaftRow(stringResource(R.string.raft_contact), okText(failLabel, res.contactOk))
                            RaftRow(stringResource(R.string.raft_min_thickness), "${res.thicknessMm.toInt()} / ${res.minThicknessMm.toInt()} mm " + okText(failLabel, res.thicknessOk))
                            RaftRow(stringResource(R.string.raft_concrete_volume), "%.2f m3".format(res.concreteVolumeM3))
                            RaftRow(stringResource(R.string.raft_steel_weight), "%.0f kg".format(res.steelWeightKg))
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(stringResource(R.string.raft_punching), fontWeight = FontWeight.Bold)
                            res.punching.forEach {
                                RaftRow("C${it.columnIndex} (bo ${it.perimeterMm.toInt()} mm)", "%.2f / %.2f MPa ".format(it.appliedMpa, it.capacityMpa) + okText(failLabel, it.ok))
                            }
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(stringResource(R.string.raft_strips), fontWeight = FontWeight.Bold)
                            res.strips.forEach {
                                val tag = it.axis.name + it.index
                                RaftRow("$tag (b ${it.bandWidthMm.toInt()} mm, d ${it.effectiveDepthMm.toInt()})", "M+ %.0f / M- %.0f kN.m".format(it.mBottomKnM, it.mTopKnM))
                                RaftRow(stringResource(R.string.raft_bottom_top), it.bottom.barString + " / " + it.top.barString)
                                RaftRow(stringResource(R.string.raft_oneway), "%.0f / %.0f kN ".format(it.vMaxKn, it.oneWayCapacityKn) + okText(failLabel, it.oneWayOk))
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        res.notes.forEach { AppText(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    val sheet = remember(res) { viewModel.buildDxfDrawing() }
                    if (sheet != null) {
                        // The same chrome every other page's drawing has: the dark frame, the title bar and the info
                        // toggle come from InteractiveDrawingScreen. The view chips are off on purpose - this page draws
                        // the exported sheet, which already carries every view the chips would switch between, so a chip
                        // here would change nothing on the screen (the component's own showViewModes doc says so). The
                        // page keeps its own PDF and DXF buttons below, so none are passed to the toolbar.
                        InteractiveDrawingScreen(
                            title = stringResource(R.string.raft_drawing_title),
                            subtitle = stringResource(R.string.raft_drawing_sub),
                            showViewModes = false,
                            drawingHeightDp = 520,
                            drawingContent = { DxfSheetView(sheet, Modifier.fillMaxSize()) }
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.export_pdf),
                            onClick = { viewModel.exportToPdf(context) { file -> if (file != null) ExportUtils.openPdf(context, file) } },
                            // The artifact case matches this control by tag: the page's label is a string resource and
                            // the case's table keys it under another id, so a text matcher never found it.
                            modifier = Modifier.weight(1f), icon = Icons.Default.PictureAsPdf, testTag = "raft_export_pdf"
                        )
                        AppButton(label = "DXF", onClick = { viewModel.exportToDxf(context) }, modifier = Modifier.weight(1f), style = AppButtonStyle.Outline, fontWeight = FontWeight.Bold, testTag = "raft_export_dxf")
                    }
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}


private fun okText(failLabel: String, ok: Boolean) = if (ok) "OK" else failLabel

@Composable
private fun RaftRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}
