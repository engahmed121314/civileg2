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
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine
import com.civileg.app.ui.compose.components.DesignCodeSelectorRow
import com.civileg.app.ui.compose.components.drawings.DxfSheetView
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.defaultDesignCode
import com.civileg.app.ui.responsive.dimens
import com.civileg.app.utils.ExportUtils
import com.civileg.app.viewmodel.RaftFoundationViewModel

/** One column row of the raft form; every field is a string so a blank stays blank (never replaced by a default). */
private class ColumnRow(x: String, y: String, w: String, d: String, pu: String, ps: String) {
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
    LaunchedEffect(error) { error?.let { snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long) } }

    var raftB by remember { mutableStateOf("6000") }
    var raftL by remember { mutableStateOf("6000") }
    var thickness by remember { mutableStateOf("600") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("25") }
    var fy by remember { mutableStateOf("360") }
    var cover by remember { mutableStateOf("") } // blank = the selected code's minimum cover
    var selectedCode by remember { mutableStateOf(defaultDesignCode()) }
    val columns = remember {
        mutableStateListOf(
            ColumnRow("1500", "1500", "400", "400", "1500", "1000"),
            ColumnRow("4500", "1500", "400", "400", "1500", "1000"),
            ColumnRow("1500", "4500", "400", "400", "1500", "1000"),
            ColumnRow("4500", "4500", "400", "400", "1500", "1000")
        )
    }
    // An edited input makes the shown result stale: drop it so it cannot be read or exported as the new case.
    val signature = listOf(raftB, raftL, thickness, soil, fcu, fy, cover, selectedCode.name) +
        columns.flatMap { listOf(it.x, it.y, it.w, it.d, it.pu, it.ps) }
    LaunchedEffect(signature) { viewModel.clearResult() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(fsT("لبشة", "Raft Foundation"), fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AppText(fsT("أبعاد اللبشة والتربة", "Raft and soil"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(raftB, fsT("العرض B (مم، اتجاه x)", "Width B (mm, x)"), { raftB = it }, Modifier.weight(1f))
                    StrapInputField(raftL, fsT("الطول L (مم، اتجاه y)", "Length L (mm, y)"), { raftL = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(thickness, fsT("السمك (مم)", "Thickness (mm)"), { thickness = it }, Modifier.weight(1f))
                    StrapInputField(soil, fsT("تحمل التربة (kPa)", "Allowable soil (kPa)"), { soil = it }, Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StrapInputField(fcu, "fcu (MPa)", { fcu = it }, Modifier.weight(1f))
                    StrapInputField(fy, "fy (MPa)", { fy = it }, Modifier.weight(1f))
                    StrapInputField(cover, fsT("الغطاء (اختياري)", "Cover (optional)"), { cover = it }, Modifier.weight(1f))
                }
            }
            item { DesignCodeSelectorRow(selectedCode = selectedCode, onCodeSelected = { selectedCode = it }) }

            item {
                AppText(
                    fsT("الأعمدة: الإحداثيات من الركن السفلي الأيسر. Pu حمل مُعامَل، Ps حمل خدمة (kN)", "Columns: coordinates from the bottom-left corner. Pu factored, Ps service load (kN)"),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
                )
            }
            columns.forEachIndexed { i, c ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            AppText("C${i + 1}", fontWeight = FontWeight.Bold)
                            if (columns.size > 1) TextButton(onClick = { columns.remove(c) }) { AppText(fsT("حذف", "Remove")) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.x, "x (mm)", { c.x = it }, Modifier.weight(1f))
                            StrapInputField(c.y, "y (mm)", { c.y = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.w, fsT("عرض العمود", "Col. width (x)"), { c.w = it }, Modifier.weight(1f))
                            StrapInputField(c.d, fsT("عمق العمود", "Col. depth (y)"), { c.d = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StrapInputField(c.pu, "Pu (kN)", { c.pu = it }, Modifier.weight(1f))
                            StrapInputField(c.ps, "Ps (kN)", { c.ps = it }, Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                AppButton(label = fsT("إضافة عمود", "Add column"), onClick = { columns.add(ColumnRow("", "", "400", "400", "", "")) }, style = AppButtonStyle.Outline)
            }
            item {
                AppButton(
                    label = stringResource(R.string.calculate),
                    onClick = {
                        viewModel.clearResult()
                        // Blank or non-numeric fields are rejected with a message, never replaced by a default value.
                        fun num(v: String): Double? = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                        val nB = num(raftB); val nL = num(raftL); val nT = num(thickness); val nSoil = num(soil)
                        val nFcu = num(fcu); val nFy = num(fy)
                        val nCover = if (cover.isBlank()) null else num(cover)
                        val cols = columns.map { c ->
                            val px = c.x.trim().toDoubleOrNull(); val py = c.y.trim().toDoubleOrNull()
                            val w = num(c.w); val d = num(c.d); val pu = num(c.pu); val ps = num(c.ps)
                            if (px == null || py == null || w == null || d == null || pu == null || ps == null) null
                            else RaftFoundationEngine.Column(px, py, w, d, pu, ps)
                        }
                        when {
                            listOf(nB, nL, nT, nSoil, nFcu, nFy).any { it == null } || (cover.isNotBlank() && nCover == null) ->
                                viewModel.reportInputError(fsT("تأكد من إدخال أرقام أكبر من الصفر في حقول اللبشة والتربة والمواد", "Check the raft, soil and material fields: every one must be a number greater than zero"))
                            cols.isEmpty() || cols.any { it == null } ->
                                viewModel.reportInputError(fsT("أكمل بيانات كل عمود (الإحداثيات، الأبعاد، Pu و Ps)", "Complete every column: coordinates, size, Pu and Ps"))
                            else -> viewModel.calculate(
                                RaftFoundationEngine.Input(nB!!, nL!!, nT!!, cols.filterNotNull(), nSoil!!, nFcu!!, nFy!!, selectedCode, nCover)
                            )
                        }
                    }
                )
            }

            result?.let { res ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(
                                if (res.isSafe) fsT("التصميم آمن", "Design is safe") else fsT("التصميم غير آمن، راجع الفحوصات", "Design is not safe, see the checks"),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                color = if (res.isSafe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            RaftRow(fsT("ضغط التربة (الأركان، خدمة)", "Service pressure (corners)"), res.serviceCornerPressuresKpa.joinToString(" / ") { "%.1f".format(it) } + " kPa")
                            RaftRow(fsT("المسموح بعد وزن اللبشة", "Allowable net of self-weight"), "%.1f kPa".format(res.allowableNetKpa))
                            RaftRow(fsT("ضغط التربة", "Soil bearing"), okText(res.bearingOk))
                            RaftRow(fsT("التلامس مع التربة (q min >= 0)", "Contact (q min >= 0)"), okText(res.contactOk))
                            RaftRow(fsT("السمك الأدنى", "Minimum thickness"), "${res.thicknessMm.toInt()} / ${res.minThicknessMm.toInt()} mm " + okText(res.thicknessOk))
                            RaftRow(fsT("حجم الخرسانة", "Concrete volume"), "%.2f m3".format(res.concreteVolumeM3))
                            RaftRow(fsT("وزن الحديد (تقدير)", "Steel weight (estimate)"), "%.0f kg".format(res.steelWeightKg))
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(fsT("قص الاختراق", "Punching shear"), fontWeight = FontWeight.Bold)
                            res.punching.forEach {
                                RaftRow("C${it.columnIndex} (bo ${it.perimeterMm.toInt()} mm)", "%.2f / %.2f MPa ".format(it.appliedMpa, it.capacityMpa) + okText(it.ok))
                            }
                        }
                    }
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppText(fsT("الشرائح (تسليح لكل متر عرض)", "Strips (steel per metre width)"), fontWeight = FontWeight.Bold)
                            res.strips.forEach {
                                val tag = it.axis.name + it.index
                                RaftRow("$tag (b ${it.bandWidthMm.toInt()} mm, d ${it.effectiveDepthMm.toInt()})", "M+ %.0f / M- %.0f kN.m".format(it.mBottomKnM, it.mTopKnM))
                                RaftRow(fsT("سفلي / علوي", "Bottom / top"), it.bottom.barString + " / " + it.top.barString)
                                RaftRow(fsT("قص اتجاه واحد", "One-way shear"), "%.0f / %.0f kN ".format(it.vMaxKn, it.oneWayCapacityKn) + okText(it.oneWayOk))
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

private fun okText(ok: Boolean) = if (ok) "OK" else fsT("غير مطابق", "FAIL")

@Composable
private fun RaftRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AppText(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        AppText(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}
