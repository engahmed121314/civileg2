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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.RaftFormParser
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.drawings.DxfSheetView
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.domain.plan2d.planFieldNumber
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.utils.ExportUtils
import com.civileg.app.viewmodel.ProjectViewModel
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
    projectViewModel: ProjectViewModel = hiltViewModel(),
    /** The project whose plan this page was opened from, or -1 when it was opened on its own. */
    projectId: Long = -1L,
    /** The raft type on that plan this page was opened on, or blank when it was opened on its own. */
    planTypeId: String = "",
    /** The placed raft on that plan this page was opened on, or -1. */
    planElementId: Int = -1,
    onNavigateBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val result by viewModel.result.observeAsState()
    val error by viewModel.error.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val projects by projectViewModel.allProjects.observeAsState(emptyList())
    var showSaveDialog by remember { mutableStateOf(false) }
    var designName by remember { mutableStateOf("") }
    // The project this page was opened from is the one a save lands in unless another is picked.
    var selectedProjectId by remember(projectId) { mutableStateOf(projectId) }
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
    // The stock length the bars are cut from. Blank = not entered: the bar schedule, the lap count and the tonnage are withheld.
    var stock by remember { mutableStateOf("") }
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
    // Opened from the plan: the raft type's plan dimensions, thickness, bearing capacity, strengths and code fill this
    // page before the engineer touches anything. The column layout, the cover, the soil modulus and the stock length
    // are not on the plan, so they stay his to enter, and nothing is designed until he presses the page's own action.
    LaunchedEffect(planTypeId) {
        if (planTypeId.isBlank() && planElementId < 0) return@LaunchedEffect
        val f = viewModel.planTypeFields(projectId, planTypeId, planElementId) ?: return@LaunchedEffect
        raftL = planFieldNumber(f.lengthMm)
        raftB = planFieldNumber(f.widthMm)
        thickness = planFieldNumber(f.thicknessMm)
        soil = planFieldNumber(f.soilBearingKpa)
        fcu = planFieldNumber(f.fcuMpa)
        fy = planFieldNumber(f.fyMpa)
        selectedCode = f.code
    }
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
                                    // Withheld is its own state, above safe and above unsafe: nothing was checked, so a
                                    // verdict word that read as a pass would be as wrong as one that read as a failure.
                                    res.stripRefusal != null -> stringResource(R.string.raft_withheld)
                                    res.isSafe -> stringResource(R.string.raft_safe)
                                    !res.checksOk -> stringResource(R.string.raft_unsafe)
                                    res.rigidity.status == RaftFoundationEngine.RigidStatus.NOT_RIGID -> stringResource(R.string.raft_rigidity_not_rigid)
                                    else -> rigidityPrompt
                                },
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                // The colour is decided here, not in the result: withheld is neutral, because it is
                                // neither a pass nor a failure - and checksOk is shared with the strip footing engine.
                                color = if (res.isSafe) MaterialTheme.colorScheme.primary
                                    else if (res.stripRefusal != null) MaterialTheme.colorScheme.onSurface
                                    else if (res.checksOk && res.rigidity.status != RaftFoundationEngine.RigidStatus.NOT_RIGID) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.error
                            )
                            RaftRow(stringResource(R.string.raft_service_pressure), res.serviceCornerPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa")
                            RaftRow(stringResource(R.string.raft_allow_net), "%.1f kPa".format(res.allowableNetKpa))
                            RaftRow(stringResource(R.string.raft_soil_bearing), okText(failLabel, res.bearingOk))
                            RaftRow(stringResource(R.string.raft_contact), okText(failLabel, res.contactOk))
                            RaftRow(stringResource(R.string.raft_min_thickness), "${res.thicknessMm.toInt()} / ${res.minThicknessMm.toInt()} mm " + okText(failLabel, res.thicknessOk))
                            RaftRow(stringResource(R.string.raft_concrete_volume), "%.2f m3".format(res.concreteVolumeM3))
                            // Withheld, not zero: with no strip design there is no steel to weigh, and "0 kg" would read
                            // as a design that needs none.
                            RaftRow(
                                stringResource(R.string.raft_steel_weight),
                                if (res.strips.isEmpty()) "withheld - see the note" else "%.0f kg".format(res.steelWeightKg)
                            )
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
                        Box(modifier = Modifier.fillMaxWidth().height(520.dp)) { DxfSheetView(sheet, Modifier.fillMaxSize()) }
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
                item {
                    // A designed raft can be kept in a project. The sheet and the DXF are files; this is the record.
                    AppButton(
                        label = stringResource(R.string.save),
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        style = AppButtonStyle.Outline,
                        testTag = "raft_save"
                    )
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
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
                        label = { AppText(stringResource(R.string.raft_name_hint)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    AppText(stringResource(R.string.select_project), style = MaterialTheme.typography.labelMedium)
                    if (projects.isEmpty()) {
                        AppText(stringResource(R.string.no_projects_available), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
                    // Save replaces the row this page wrote last, so a second raft needs its own button. Same label as
                    // the slab and footing dialogs, so one action reads the same across the app.
                    AppButton(
                        label = stringResource(R.string.slab_save_as_new),
                        fillMaxWidth = false,
                        style = AppButtonStyle.Text,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            viewModel.saveRaftAsNew(selectedProjectId, designName)
                            showSaveDialog = false
                        }
                    )
                    AppButton(
                        label = stringResource(R.string.save),
                        fillMaxWidth = false,
                        enabled = projects.any { it.id == selectedProjectId },
                        onClick = {
                            viewModel.saveRaft(selectedProjectId, designName)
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

private fun okText(failLabel: String, ok: Boolean) = if (ok) "OK" else failLabel



@Composable
private fun RaftRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}
