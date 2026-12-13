package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
                        res.notes.forEach { AppText(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    // The same frame, toolbar and exports the other pages use. No view chips: this page draws one sheet
                    // (ElementDxfDrawings.stripSheet composes the plan, the longitudinal section, the transverse detail
                    // and the bar schedule into it) and the builder takes no view parameter, so a chip would change
                    // nothing on the screen. The pile page takes the same shape for the same reason.
                    val configuration = LocalConfiguration.current
                    val drawingHeight = if (configuration.smallestScreenWidthDp >= 600) 580 else 480
                    InteractiveDrawingScreen(
                        title = stringResource(R.string.strip_drawing_title),
                        subtitle = stringResource(R.string.strip_drawing_sub),
                        drawingHeightDp = drawingHeight,
                        showViewModes = false,
                        onExportPdf = { viewModel.exportToPdf(context) { file -> if (file != null) ExportUtils.openPdf(context, file) } },
                        onExportDxf = { viewModel.exportToDxf(context) },
                        drawingContent = {
                            val sheet = remember(res) { viewModel.buildDxfDrawing() }
                            if (sheet != null) DxfSheetView(sheet, Modifier.fillMaxSize())
                        }
                    )
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}


private fun stripOkText(failLabel: String, ok: Boolean) = if (ok) "OK" else failLabel

/**
 * True when the label and the value cannot share one line, so the row has to stack instead.
 *
 * The row used to give the label `weight(1f)` and leave the value unweighted, and Compose measures the unweighted
 * child first: a value wider than the row therefore took the whole width and left the label zero, which wrapped it
 * at every glyph - a vertical column of single characters down the right edge. The measured case that produced it is
 * the rigidity row, whose value ("enter Esoil and K ...") measures 373 px at 14sp against a 296 px row on a 360 dp
 * phone, and the label ("rigidity check 6-7-3-2", 147 px) then got nothing.
 *
 * The rule is the fix, and it is a rule rather than a truncation: nothing is shrunk, shortened or ellipsized, the row
 * only changes shape. Pure so it can be pinned by a unit test with the measured widths.
 */
internal fun stripRowStacks(labelWidthPx: Int, valueWidthPx: Int, rowWidthPx: Int): Boolean =
    labelWidthPx + valueWidthPx > rowWidthPx

@Composable
private fun StripRow(label: String, value: String) {
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    val labelWidth = measurer.measure(label, style).size.width
    val valueWidth = measurer.measure(value, style).size.width
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (stripRowStacks(labelWidth, valueWidth, constraints.maxWidth)) {
            // Label above the value: both keep their full text and their full size.
            Column(modifier = Modifier.fillMaxWidth()) {
                AppText(label, style = style)
                AppText(value, fontWeight = FontWeight.Bold, style = style)
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AppText(label, style = style, modifier = Modifier.weight(1f))
                AppText(value, fontWeight = FontWeight.Bold, style = style)
            }
        }
    }
}
