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
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    // The strength entry is fcu (cube) for ECP and f'c (cylinder) for SBC/ACI; no conversion is applied, so switching between them clears it.
    var strengthNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val columns = remember {
        mutableStateListOf(
            RaftColumnRow("1500", "1500", "400", "400", "1500", "1000"),
            RaftColumnRow("4500", "1500", "400", "400", "1500", "1000"),
            RaftColumnRow("1500", "4500", "400", "400", "1500", "1000"),
            RaftColumnRow("4500", "4500", "400", "400", "1500", "1000")
        )
    }
    fun currentForm() = RaftFormParser.Form(
        raftB, raftL, thickness, soil, fcu, fy, cover, esoil, subgrade, selectedCode,
        columns.map { RaftFormParser.ColumnText(it.x, it.y, it.w, it.d, it.pu, it.ps) }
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
                    StrapInputField(fcu, if (selectedCode == DesignCode.ECP) "fcu (MPa)" else stringResource(R.string.slab_fc_cylinder_label), { fcu = it; strengthNotice = null }, Modifier.weight(1f))
                    StrapInputField(fy, "fy (MPa)", { fy = it }, Modifier.weight(1f))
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
                AppButton(label = stringResource(R.string.raft_add_column), onClick = { columns.add(RaftColumnRow("", "", "400", "400", "", "")) }, style = AppButtonStyle.Outline)
            }
            item {
                AppButton(
                    label = stringResource(R.string.calculate),
                    onClick = {
                        viewModel.clearResult()
                        when (val parsed = RaftFormParser.parse(currentForm())) {
                            is RaftFormParser.Parsed.Ok -> viewModel.calculate(parsed.input)
                            is RaftFormParser.Parsed.Rejected ->
                                viewModel.reportInputError(if (parsed.problem == RaftFormParser.Problem.FIELDS) errFields else errColumns)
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
                        // Only the ECP clause note is rebuilt; another code's note (no rigidity criterion read) stays as the engine wrote it.
                        val rigidityNote = if (res.rigidity.status != RaftFoundationEngine.RigidStatus.NOT_REQUIRED) raftRigidityNote(res.rigidity) else res.rigidity.note
                        res.notes.forEach { AppText(if (it == res.rigidity.note) rigidityNote else it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    // Same chrome as the other drawing pages: the dark frame, the toolbar and one tab per view the sheet draws.
                    // A tab is offered only when the sheet has that block: no X band means no section along X, and so on.
                    val hasX = res.strips.any { it.axis == RaftFoundationEngine.Axis.X }
                    val hasY = res.strips.any { it.axis == RaftFoundationEngine.Axis.Y }
                    val hasBars = res.strips.any { it.bottom.barDiameter > 0.0 || it.top.barDiameter > 0.0 }
                    val labelAll = stringResource(R.string.drawing_view_all)
                    val labelPlan = stringResource(R.string.drawing_view_plan)
                    val labelSecX = stringResource(R.string.raft_view_section_x)
                    val labelSecY = stringResource(R.string.raft_view_section_y)
                    val labelBars = stringResource(R.string.view_reinforcement)
                    // (sheet view id, tab label); ids: 0 all, 1 plan, 2 section X, 3 section Y, 4 detailing
                    val tabs = listOfNotNull(
                        0 to labelAll, 1 to labelPlan,
                        if (hasX) 2 to labelSecX else null,
                        if (hasY) 3 to labelSecY else null,
                        if (hasBars) 4 to labelBars else null
                    )
                    var tab by remember { mutableStateOf(0) }
                    val selected = tab.coerceIn(0, tabs.size - 1)
                    val sheet = remember(res, selected) { viewModel.buildDxfDrawing(tabs[selected].first) }
                    if (sheet != null) {
                        InteractiveDrawingScreen(
                            onExportDxf = { viewModel.exportToDxf(context) },
                            title = stringResource(R.string.raft_drawing_title),
                            subtitle = stringResource(R.string.footing_reinforcement_detail),
                            drawingHeightDp = 520,
                            viewModes = tabs.map { it.second },
                            selectedViewMode = selected,
                            onViewModeChanged = { tab = it },
                            designCode = res.code,
                            drawingContent = { DxfSheetView(sheet, Modifier.fillMaxSize()) }
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppButton(
                            label = stringResource(R.string.export_pdf),
                            onClick = { viewModel.exportToPdf(context) { file -> if (file != null) ExportUtils.openPdf(context, file) } },
                            modifier = Modifier.weight(1f), icon = Icons.Default.PictureAsPdf
                        )
                        AppButton(label = "DXF", onClick = { viewModel.exportToDxf(context) }, modifier = Modifier.weight(1f), style = AppButtonStyle.Outline, fontWeight = FontWeight.Bold)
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
        // Both cells are weighted. An unweighted value is measured first with the full row width, so a long
        // value (a sentence) left the weighted label zero width and the label wrapped one glyph per line.
        AppText(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        AppText(
            value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/** The 6-7-3-2 note rebuilt from the engine's own numbers in the app language; same parts, same order as the engine's English text. */
@Composable
private fun raftRigidityNote(r: RaftFoundationEngine.Rigidity): String {
    val us = java.util.Locale.US
    val kr = if (r.krX != null && r.krY != null) stringResource(R.string.raft_rigidity_note_kr, String.format(us, "%.3f", r.krX), String.format(us, "%.3f", r.krY))
        else stringResource(R.string.rigidity_note_kr_missing)
    val sp = if (r.needsK && r.beta != null && r.meanSpacingMm != null && r.spacingLimitMm != null)
        stringResource(R.string.rigidity_note_sp, String.format(us, "%.4f", r.beta), String.format(us, "%.0f", r.meanSpacingMm), String.format(us, "%.0f", r.spacingLimitMm))
        else if (r.needsK) stringResource(R.string.rigidity_note_sp_needs_k) else stringResource(R.string.raft_rigidity_note_sp_none)
    val concl = stringResource(when (r.status) {
        RaftFoundationEngine.RigidStatus.RIGID -> R.string.rigidity_note_rigid
        RaftFoundationEngine.RigidStatus.NOT_RIGID -> R.string.raft_rigidity_note_not_rigid
        else -> R.string.rigidity_note_pending
    })
    return stringResource(R.string.rigidity_note_head) + kr + sp + concl
}
