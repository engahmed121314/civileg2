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
import com.civileg.app.domain.calculations.utils.StripFormParser
import com.civileg.app.domain.calculations.utils.StripFootingEngine
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.drawings.DxfSheetView
import com.civileg.app.ui.compose.components.drawings.InteractiveDrawingScreen
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.utils.ExportUtils
import com.civileg.app.viewmodel.StripFoundationViewModel

/** One column row of the raft form; every field is a string so a blank stays blank (never replaced by a default). */
private class StripColumnRow(x: String, w: String, d: String, pu: String, ps: String) {
    var x by mutableStateOf(x)
    var w by mutableStateOf(w)
    var d by mutableStateOf(d)
    var pu by mutableStateOf(pu)
    var ps by mutableStateOf(ps)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StripFoundationScreen(
    viewModel: StripFoundationViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val error by viewModel.error.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val failLabel = stringResource(R.string.raft_fail)
    val errFields = stringResource(R.string.strip_err_fields)
    val errColumns = stringResource(R.string.raft_err_columns)
    val errWall = stringResource(R.string.strip_err_wall)
    LaunchedEffect(error) { error?.let { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long) } }

    var stripL by remember { mutableStateOf("6000") }
    var stripB by remember { mutableStateOf("1200") }
    var thickness by remember { mutableStateOf("500") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var cover by remember { mutableStateOf("") } // blank = the selected code's minimum cover
    var wallT by remember { mutableStateOf("") } // all three wall fields blank = no wall
    var wallPu by remember { mutableStateOf("") }
    var wallPs by remember { mutableStateOf("") }
    var esoil by remember { mutableStateOf("") } // blank = not entered (the ECP rigidity check waits for this input)
    var kSub by remember { mutableStateOf("") }
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    val columns = remember {
        mutableStateListOf(
            StripColumnRow("500", "400", "400", "1200", "800"),
            StripColumnRow("3000", "400", "400", "1200", "800"),
            StripColumnRow("5500", "400", "400", "1200", "800")
        )
    }
    fun currentForm() = StripFormParser.Form(
        stripL, stripB, thickness, soil, fcu, fy, cover, selectedCode, wallT, wallPu, wallPs,
        columns.map { StripFormParser.ColumnText(it.x, it.w, it.d, it.pu, it.ps) },
        esoil, kSub
    )
    // An edited input makes the shown result stale: drop it so it cannot be read or exported as the new case.
    val signature = StripFormParser.signature(currentForm())
    LaunchedEffect(signature) { viewModel.clearResult() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.strip_title), fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AppText(stringResource(R.string.strip_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(stripB, stringResource(R.string.strip_width), { stripB = it }, Modifier.weight(1f))
                    StrapInputField(stripL, stringResource(R.string.strip_length), { stripL = it }, Modifier.weight(1f))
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
                    StrapInputField(fcu, "fcu (MPa)", { fcu = it }, Modifier.weight(1f))
                    StrapInputField(fy, "fy (MPa)", { fy = it }, Modifier.weight(1f))
                    StrapInputField(cover, stringResource(R.string.raft_cover_optional), { cover = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(esoil, stringResource(R.string.strip_esoil), { esoil = it }, Modifier.weight(1f))
                    StrapInputField(kSub, stringResource(R.string.strip_k_subgrade), { kSub = it }, Modifier.weight(1f))
                }
            }
            item { DesignCodeSelectorRow(selectedCode = selectedCode, onCodeSelected = { selectedCode = it }) }
            item { AppText(stringResource(R.string.strip_wall_hint), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StrapInputField(wallT, stringResource(R.string.strip_wall_thickness), { wallT = it }, Modifier.weight(1f))
                    StrapInputField(wallPu, "Pu (kN/m)", { wallPu = it }, Modifier.weight(1f))
                    StrapInputField(wallPs, "Ps (kN/m)", { wallPs = it }, Modifier.weight(1f))
                }
            }

            item {
                AppText(
                    stringResource(R.string.strip_columns_hint),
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
                AppButton(label = stringResource(R.string.raft_add_column), onClick = { columns.add(StripColumnRow("", "400", "400", "", "")) }, style = AppButtonStyle.Outline)
            }
            item {
                AppButton(
                    label = stringResource(R.string.calculate),
                    onClick = {
                        viewModel.clearResult()
                        when (val parsed = StripFormParser.parse(currentForm())) {
                            is StripFormParser.Parsed.Ok -> viewModel.calculate(parsed.input)
                            is StripFormParser.Parsed.Rejected ->
                                viewModel.reportInputError(when (parsed.problem) {
                                    StripFormParser.Problem.FIELDS -> errFields
                                    StripFormParser.Problem.WALL -> errWall
                                    else -> errColumns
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
                                    res.rigidity.kr == null && res.rigidity.needsK && res.rigidity.beta == null -> R.string.strip_rigidity_enter_esoil_k
                                    res.rigidity.kr == null -> R.string.strip_rigidity_enter_esoil
                                    else -> R.string.strip_rigidity_enter_k
                                }
                            )
                            AppText(
                                when {
                                    res.isSafe -> stringResource(R.string.raft_safe)
                                    !res.checksOk -> stringResource(R.string.raft_unsafe)
                                    res.rigidity.status == StripFootingEngine.RigidStatus.NOT_RIGID -> stringResource(R.string.strip_rigidity_not_rigid)
                                    else -> rigidityPrompt
                                },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                color = if (res.isSafe) MaterialTheme.colorScheme.primary
                                    else if (res.checksOk && res.rigidity.status != StripFootingEngine.RigidStatus.NOT_RIGID) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.error
                            )
                            if (res.code == com.civileg.app.domain.entities.DesignCode.ECP) {
                                StripRow(
                                    stringResource(R.string.strip_rigidity),
                                    when (res.rigidity.status) {
                                        StripFootingEngine.RigidStatus.RIGID -> stringResource(R.string.strip_rigidity_rigid)
                                        StripFootingEngine.RigidStatus.NOT_RIGID -> stringResource(R.string.strip_rigidity_not_rigid)
                                        else -> rigidityPrompt
                                    }
                                )
                            }
                            StripRow(stringResource(R.string.strip_end_pressure), res.serviceEndPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa")
                            StripRow(stringResource(R.string.raft_allow_net), "%.1f kPa".format(res.allowableNetKpa))
                            StripRow(stringResource(R.string.raft_soil_bearing), stripOkText(failLabel, res.bearingOk))
                            StripRow(stringResource(R.string.raft_contact), stripOkText(failLabel, res.contactOk))
                            StripRow(stringResource(R.string.raft_min_thickness), "${res.thicknessMm.toInt()} / ${res.minThicknessMm.toInt()} mm " + stripOkText(failLabel, res.thicknessOk))
                            StripRow(stringResource(R.string.raft_concrete_volume), "%.2f m3".format(res.concreteVolumeM3))
                            StripRow(stringResource(R.string.raft_steel_weight), "%.0f kg".format(res.steelWeightKg))
                        }
                    }
                }
                if (res.punching.isNotEmpty()) item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(stringResource(R.string.raft_punching), fontWeight = FontWeight.Bold)
                            res.punching.forEach {
                                StripRow("C${it.columnIndex} (bo ${it.perimeterMm.toInt()} mm)", "%.2f / %.2f MPa ".format(it.appliedMpa, it.capacityMpa) + stripOkText(failLabel, it.ok))
                            }
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(stringResource(R.string.strip_steel), fontWeight = FontWeight.Bold)
                            val lg = res.longitudinal
                            StripRow(stringResource(R.string.strip_long_moments), "M+ %.0f / M- %.0f kN.m".format(lg.mBottomKnM, lg.mTopKnM))
                            StripRow(stringResource(R.string.raft_bottom_top), lg.bottom.barString + " / " + lg.top.barString)
                            StripRow(stringResource(R.string.raft_oneway), "%.0f / %.0f kN ".format(lg.vMaxKn, lg.oneWayCapacityKn) + stripOkText(failLabel, lg.oneWayOk))
                            val tv = res.transverse
                            StripRow(stringResource(R.string.strip_transverse), tv.bars.barString + " /m")
                            StripRow(stringResource(R.string.strip_transverse_shear), "%.0f / %.0f kN/m ".format(tv.vKnPerM, tv.oneWayCapacityKnPerM) + stripOkText(failLabel, tv.oneWayOk))
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // Only the ECP clause note is rebuilt; another code's note (no rigidity criterion read) stays as the engine wrote it.
                        val rigidityNote = if (res.rigidity.status != StripFootingEngine.RigidStatus.NOT_REQUIRED) stripRigidityNote(res.rigidity) else res.rigidity.note
                        res.notes.forEach { AppText(if (it == res.rigidity.note) rigidityNote else it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    // Same chrome as the other drawing pages: the dark frame, the toolbar and one tab per view the sheet draws.
                    // Every tab is a block the sheet really contains (plan, section along the strip, section A-A, detailing).
                    var viewMode by remember { mutableStateOf(0) }
                    val sheet = remember(res, viewMode) { viewModel.buildDxfDrawing(viewMode) }
                    if (sheet != null) {
                        InteractiveDrawingScreen(
                            onExportDxf = { viewModel.exportToDxf(context) },
                            title = stringResource(R.string.strip_drawing_title),
                            subtitle = stringResource(R.string.footing_reinforcement_detail),
                            drawingHeightDp = 520,
                            // The detailing tab is last, so leaving it out never shifts another tab's index. It is offered
                            // only when the schedule has a bar to draw: a tab that opens empty is not offered.
                            viewModes = listOfNotNull(
                                stringResource(R.string.drawing_view_all),
                                stringResource(R.string.drawing_view_plan),
                                stringResource(R.string.drawing_view_longitudinal),
                                stringResource(R.string.drawing_view_cross_section),
                                if (res.longitudinal.bottom.barDiameter > 0.0 || res.transverse.bars.barDiameter > 0.0) stringResource(R.string.view_reinforcement) else null
                            ),
                            selectedViewMode = viewMode,
                            onViewModeChanged = { viewMode = it },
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


private fun stripOkText(failLabel: String, ok: Boolean) = if (ok) "OK" else failLabel

/** The 6-7-3-2 note rebuilt from the engine's own numbers in the app language; same parts, same order as the engine's English text. */
@Composable
private fun stripRigidityNote(r: StripFootingEngine.Rigidity): String {
    val us = java.util.Locale.US
    val kr = if (r.kr != null) stringResource(R.string.rigidity_note_kr, String.format(us, "%.3f", r.kr))
        else stringResource(R.string.rigidity_note_kr_missing)
    val sp = if (r.needsK && r.beta != null)
        stringResource(R.string.rigidity_note_sp, String.format(us, "%.4f", r.beta), String.format(us, "%.0f", r.meanSpacingMm), String.format(us, "%.0f", r.spacingLimitMm))
        else if (r.needsK) stringResource(R.string.rigidity_note_sp_needs_k) else stringResource(R.string.rigidity_note_sp_none)
    val concl = stringResource(when (r.status) {
        StripFootingEngine.RigidStatus.RIGID -> R.string.rigidity_note_rigid
        StripFootingEngine.RigidStatus.NOT_RIGID -> R.string.rigidity_note_not_rigid
        else -> R.string.rigidity_note_pending
    })
    return stringResource(R.string.rigidity_note_head) + kr + sp + concl
}

@Composable
private fun StripRow(label: String, value: String) {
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
