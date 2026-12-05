package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Foundation
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.R
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.*
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ExportUtils
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

/**
 * Slice 0 plan screen: grid, column and footing types, tap-to-place, quantities table, DXF export.
 * Quantities only: no prices, no structural-safety statement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan2DScreen(
    projectId: Long,
    onNavigateBack: () -> Unit = {},
    viewModel: Plan2DViewModel = hiltViewModel()
) {
    // The plan belongs to one project: load that project's saved plan once per project id.
    LaunchedEffect(projectId) { viewModel.load(projectId) }
    val state by viewModel.state.collectAsState()
    val loadError by viewModel.loadError.collectAsState()
    val saveError by viewModel.saveError.collectAsState()
    val table by viewModel.table.collectAsState()
    val kind by viewModel.selectedKind.collectAsState()
    val selectedId by viewModel.selectedTypeId.collectAsState()
    val context = LocalContext.current
    var exportError by remember { mutableStateOf<String?>(null) }
    val dxfFailed = stringResource(R.string.plan2d_dxf_failed)
    val dxfFailedFmt = stringResource(R.string.plan2d_dxf_failed_detail)
    val unknownText = stringResource(R.string.plan2d_unknown)

    // Toolbar state: which sheet is open, and the one-line hint that says what a tap will do.
    var openDialog by remember { mutableStateOf(PlanDialog.None) }
    val chosenColumn = state.columnTypes.firstOrNull { it.id == selectedId }
    val chosenFooting = state.footingTypes.firstOrNull { it.id == selectedId }
    val hint = when {
        kind == PlanElementKind.COLUMN && chosenColumn != null ->
            stringResource(R.string.plan2d_hint_place_column, columnLabel(chosenColumn))
        kind == PlanElementKind.FOOTING && chosenFooting != null ->
            stringResource(R.string.plan2d_hint_place_footing, footingLabel(chosenFooting))
        else -> stringResource(R.string.plan2d_hint_choose_type)
    }
    val exportPlan: () -> Unit = {
        exportError = null
        try {
            val drawing = viewModel.dxfBuilder()
            val bbs = table?.bbs.orEmpty()
            val file = drawing?.let {
                DxfExporter().exportDxf(it, File(context.cacheDir, "Plan_2D.dxf").absolutePath, bbs)
            }
            if (file != null) ExportUtils.openFile(context, file, "application/dxf")
            else exportError = dxfFailed
        } catch (e: Throwable) {
            exportError = String.format(dxfFailedFmt, e.message?.take(100) ?: unknownText)
        }
    }

    // Empty-canvas prompt: shows when the plan is empty, then hides itself after two seconds of
    // frame time (not wall time, so a test drives it with the compose clock). It comes back the next
    // time the plan becomes empty, and it does not flash back on recomposition or rotation because
    // both flags survive a saveable restore.
    val planEmpty = state.elements.isEmpty()
    var canvasHintOn by rememberSaveable { mutableStateOf(false) }
    var canvasHintDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(planEmpty) {
        if (planEmpty && !canvasHintDone) {
            canvasHintOn = true
            val start = withFrameNanos { it }
            var now = start
            while (now - start < 2_000_000_000L) now = withFrameNanos { it }
            canvasHintOn = false
            canvasHintDone = true
        } else if (!planEmpty) {
            canvasHintOn = false
            canvasHintDone = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.plan2d_title)) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PlanToolbar(
                state = state,
                kind = kind,
                selectedId = selectedId,
                hint = hint,
                onSelectColumn = { viewModel.selectType(PlanElementKind.COLUMN, it) },
                onSelectFooting = { viewModel.selectType(PlanElementKind.FOOTING, it) },
                onNewColumnType = { openDialog = PlanDialog.ColumnType },
                onNewFootingType = { openDialog = PlanDialog.FootingType },
                onGrid = { openDialog = PlanDialog.Grid },
                onExport = { exportPlan() },
                exportEnabled = table?.elements?.isNotEmpty() == true
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.plan2d_disclaimer), style = MaterialTheme.typography.bodySmall)

                loadError?.let {
                    Text(
                        stringResource(R.string.plan2d_load_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                saveError?.let {
                    Text(
                        stringResource(R.string.plan2d_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Box(Modifier.fillMaxWidth()) {
                    PlanCanvas(state, table, onNode = { i, j -> viewModel.tapNode(i, j) })
                    if (planEmpty && canvasHintOn) {
                        Card(
                            modifier = Modifier.align(Alignment.Center).padding(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    stringResource(R.string.plan2d_canvas_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.testTag("plan2d_canvas_hint")
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    stringResource(R.string.plan2d_canvas_empty_sub),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                table?.let { QuantitiesTable(it) }

                exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    when (openDialog) {
        PlanDialog.Grid -> GridDialog(
            grid = state.grid,
            onApply = {
                viewModel.setGrid(it)
                openDialog = PlanDialog.None
            },
            onDismiss = { openDialog = PlanDialog.None }
        )
        PlanDialog.ColumnType -> ColumnTypeDialog(
            nextId = "CT${state.columnTypes.size + 1}",
            onAdd = {
                viewModel.addColumnType(it)
                viewModel.selectType(PlanElementKind.COLUMN, it.id)
                openDialog = PlanDialog.None
            },
            onDismiss = { openDialog = PlanDialog.None }
        )
        PlanDialog.FootingType -> FootingTypeDialog(
            nextId = "FT${state.footingTypes.size + 1}",
            onAdd = {
                viewModel.addFootingType(it)
                viewModel.selectType(PlanElementKind.FOOTING, it.id)
                openDialog = PlanDialog.None
            },
            onDismiss = { openDialog = PlanDialog.None }
        )
        PlanDialog.None -> Unit
    }
}

/** Grid sheet: the same two span fields and the same "Apply grid" action, off the page. */
@Composable
private fun GridDialog(grid: GridSpec, onApply: (GridSpec) -> Unit, onDismiss: () -> Unit) {
    var xs by remember(grid) { mutableStateOf(grid.xSpansMm.joinToString(",") { it.toInt().toString() }) }
    var ys by remember(grid) { mutableStateOf(grid.ySpansMm.joinToString(",") { it.toInt().toString() }) }
    var err by remember { mutableStateOf<String?>(null) }
    val errSpans = stringResource(R.string.plan2d_err_spans)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan2d_dialog_grid_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.plan2d_current_grid, gridSummary(grid)),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = xs,
                    onValueChange = { xs = it },
                    label = { Text(stringResource(R.string.plan2d_x_spans)) },
                    modifier = Modifier.fillMaxWidth().testTag("plan2d_field_x"),
                    singleLine = true
                )
                OutlinedTextField(
                    value = ys,
                    onValueChange = { ys = it },
                    label = { Text(stringResource(R.string.plan2d_y_spans)) },
                    modifier = Modifier.fillMaxWidth().testTag("plan2d_field_y"),
                    singleLine = true
                )
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val px = parseSpans(xs)
                val py = parseSpans(ys)
                if (px == null || py == null) err = errSpans
                else {
                    err = null
                    onApply(GridSpec(px, py))
                }
            }) { Text(stringResource(R.string.plan2d_apply_grid)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan2d_close)) }
        }
    )
}

private fun parseSpans(s: String): List<Double>? {
    val parts = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val v = parts.map { it.toDoubleOrNull() ?: return null }
    return if (v.all { it > 0.0 }) v else null
}

private fun gridSummary(g: GridSpec): String =
    g.xSpansMm.joinToString(",") { it.toInt().toString() } + " / " +
        g.ySpansMm.joinToString(",") { it.toInt().toString() }

/** Column type sheet. Same fields, defaults and validation text as the form it replaces. */
@Composable
private fun ColumnTypeDialog(nextId: String, onAdd: (ColumnTypeDef) -> Unit, onDismiss: () -> Unit) {
    var b by remember { mutableStateOf("300") }
    var d by remember { mutableStateOf("600") }
    var pu by remember { mutableStateOf("1200") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_column_fields)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan2d_dialog_column_type_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("plan2d_field_b", stringResource(R.string.plan2d_f_b), b, Modifier.weight(1f)) { b = it }
                    NumField("plan2d_field_h", stringResource(R.string.plan2d_f_h), d, Modifier.weight(1f)) { d = it }
                    NumField("plan2d_field_pu", stringResource(R.string.plan2d_f_pu), pu, Modifier.weight(1f)) { pu = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("plan2d_field_fcu", stringResource(R.string.plan2d_f_fcu), fcu, Modifier.weight(1f)) { fcu = it }
                    NumField("plan2d_field_fy", stringResource(R.string.plan2d_f_fy), fy, Modifier.weight(1f)) { fy = it }
                }
                DesignCodeRow(code) { code = it }
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = listOf(b, d, pu, fcu, fy).map { it.toDoubleOrNull() }
                if (v.any { it == null || it <= 0.0 }) err = errFields
                else {
                    err = null
                    onAdd(ColumnTypeDef(nextId, nextId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, code))
                }
            }) { Text(stringResource(R.string.plan2d_add_column_type)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan2d_close)) }
        }
    )
}

/**
 * Footing type sheet. Same fields, defaults and validation text. The last four fields sit on two
 * rows instead of one because a dialog is narrower than the page was; order and labels are unchanged.
 */
@Composable
private fun FootingTypeDialog(nextId: String, onAdd: (FootingTypeDef) -> Unit, onDismiss: () -> Unit) {
    var b by remember { mutableStateOf("300") }
    var d by remember { mutableStateOf("600") }
    var pu by remember { mutableStateOf("1200") }
    var ps by remember { mutableStateOf("850") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errFields = stringResource(R.string.plan2d_err_footing_fields)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan2d_dialog_footing_type_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("plan2d_field_b", stringResource(R.string.plan2d_f_b), b, Modifier.weight(1f)) { b = it }
                    NumField("plan2d_field_h", stringResource(R.string.plan2d_f_h), d, Modifier.weight(1f)) { d = it }
                    NumField("plan2d_field_pu", stringResource(R.string.plan2d_f_pu), pu, Modifier.weight(1f)) { pu = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("plan2d_field_service", stringResource(R.string.plan2d_f_service), ps, Modifier.weight(1f)) { ps = it }
                    NumField("plan2d_field_soil", stringResource(R.string.plan2d_f_soil), soil, Modifier.weight(1f)) { soil = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField("plan2d_field_fcu", stringResource(R.string.plan2d_f_fcu), fcu, Modifier.weight(1f)) { fcu = it }
                    NumField("plan2d_field_fy", stringResource(R.string.plan2d_f_fy), fy, Modifier.weight(1f)) { fy = it }
                }
                DesignCodeRow(code) { code = it }
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = listOf(b, d, pu, ps, soil, fcu, fy).map { it.toDoubleOrNull() }
                if (v.any { it == null || it <= 0.0 }) err = errFields
                else {
                    err = null
                    onAdd(
                        FootingTypeDef(
                            nextId, nextId,
                            v[2]!!, v[3]!!, v[4]!!,
                            v[0]!!, v[1]!!,
                            v[5]!!, v[6]!!,
                            code
                        )
                    )
                }
            }) { Text(stringResource(R.string.plan2d_add_footing_type)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan2d_close)) }
        }
    )
}

@Composable
private fun NumField(
    tag: String,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValue: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label) },
        modifier = modifier.testTag(tag),
        singleLine = true
    )
}

@Composable
private fun DesignCodeRow(code: DesignCode, onCode: (DesignCode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DesignCode.values().forEach { c ->
            FilterChip(selected = code == c, onClick = { onCode(c) }, label = { Text(c.name) })
        }
    }
}

@Composable
private fun PlanCanvas(
    state: PlanState,
    table: PlanQuantities.PlanQuantityTable?,
    onNode: (Int, Int) -> Unit
) {
    val xs = state.grid.xLines
    val ys = state.grid.yLines
    val line = MaterialTheme.colorScheme.outline
    val colColor = Color(0xFF1565C0)
    val ftgColor = Color(0xFF2E7D32)
    // Extents include the drawn footing/column rectangles so nothing is clipped at a grid edge.
    // A fixed 2000 mm pad keeps node positions stable while elements are placed; it grows only if a rectangle is larger.
    val pad = 2000.0
    var minX = xs.first() - pad; var maxX = xs.last() + pad; var minY = ys.first() - pad; var maxY = ys.last() + pad
    for (e in state.elements) {
        val sz0 = if (e.kind == PlanElementKind.COLUMN) table?.columnSizes?.get(e.typeId) else table?.footingSizes?.get(e.typeId)
        if (sz0 != null) {
            val cx0 = xs[e.gridI]; val cy0 = ys[e.gridJ]
            minX = minOf(minX, cx0 - sz0.first / 2); maxX = maxOf(maxX, cx0 + sz0.first / 2)
            minY = minOf(minY, cy0 - sz0.second / 2); maxY = maxOf(maxY, cy0 + sz0.second / 2)
        }
    }
    val extentX = (maxX - minX).coerceAtLeast(1.0)
    val extentY = (maxY - minY).coerceAtLeast(1.0)
    val margin = 24f

    Canvas(
        Modifier.fillMaxWidth().height(320.dp).testTag("plan2d_canvas").background(MaterialTheme.colorScheme.surface)
            .pointerInput(xs, ys, minX, minY, extentX, extentY) {
                detectTapGestures { tap ->
                    val scale = min((size.width - 2 * margin) / extentX.toFloat(), (size.height - 2 * margin) / extentY.toFloat())
                    val ox = margin - minX.toFloat() * scale; val oy = size.height - margin + minY.toFloat() * scale
                    var best: Pair<Int, Int>? = null
                    var bestD = Float.MAX_VALUE
                    for (i in xs.indices) for (j in ys.indices) {
                        val p = Offset(ox + xs[i].toFloat() * scale, oy - ys[j].toFloat() * scale)
                        val dist = hypot(p.x - tap.x, p.y - tap.y)
                        if (dist < bestD) { bestD = dist; best = i to j }
                    }
                    // Only accept taps near a node (within 36 px) so stray taps place nothing.
                    if (best != null && bestD <= 36f) onNode(best.first, best.second)
                }
            }
    ) {
        val scale = min((size.width - 2 * margin) / extentX.toFloat(), (size.height - 2 * margin) / extentY.toFloat())
        val ox = margin - minX.toFloat() * scale; val oy = size.height - margin + minY.toFloat() * scale
        fun pt(x: Double, y: Double) = Offset(ox + x.toFloat() * scale, oy - y.toFloat() * scale)
        xs.forEach { x -> drawLine(line, pt(x, ys.first()), pt(x, ys.last()), strokeWidth = 1f) }
        ys.forEach { y -> drawLine(line, pt(xs.first(), y), pt(xs.last(), y), strokeWidth = 1f) }
        // Node dots so the tap targets are visible
        for (x in xs) for (y in ys) drawCircle(line, 4f, pt(x, y))
        for (e in state.elements) {
            val cx = xs[e.gridI]; val cy = ys[e.gridJ]
            val sz = if (e.kind == PlanElementKind.COLUMN) table?.columnSizes?.get(e.typeId) else table?.footingSizes?.get(e.typeId)
            val color = if (e.kind == PlanElementKind.COLUMN) colColor else ftgColor
            if (sz != null) {
                // Real size from the design result, drawn to scale
                val tl = pt(cx - sz.first / 2, cy + sz.second / 2)
                drawRect(color, tl, Size((sz.first * scale).toFloat(), (sz.second * scale).toFloat()), style = Stroke(2f))
            } else {
                // Not designed yet (or the design failed): a marker only, not to scale
                drawCircle(color, 9f, pt(cx, cy), style = Stroke(2f))
            }
        }
    }
}

@Composable
private fun QuantitiesTable(t: PlanQuantities.PlanQuantityTable) {
    val notConfirmed = stringResource(R.string.plan2d_not_confirmed)
    val rowElementFmt = stringResource(R.string.plan2d_row_element)
    val rowDiaFmt = stringResource(R.string.plan2d_row_dia)
    val rowTotalFmt = stringResource(R.string.plan2d_row_total)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.plan2d_quantities_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.plan2d_quantities_note), style = MaterialTheme.typography.bodySmall)
        t.failures.forEach {
            Text("${it.typeName}: ${it.reason}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!t.complete) Text(stringResource(R.string.plan2d_incomplete), color = MaterialTheme.colorScheme.error)
        t.elements.forEach { r ->
            val flag = if (r.designConfirmed) "" else "  " + notConfirmed
            Text(String.format(Locale.US, rowElementFmt,
                r.mark, r.typeName, r.concreteM3, r.formworkM2, r.bbsSteelKg, flag), style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        t.byDiameter.forEach { d ->
            Text(String.format(Locale.US, rowDiaFmt, d.diameterMm, d.barCount, d.lengthM, d.weightKg),
                style = MaterialTheme.typography.bodySmall)
        }
        Text(String.format(Locale.US, rowTotalFmt,
            t.totalConcreteM3, t.totalFormworkM2, t.totalBbsSteelKg), style = MaterialTheme.typography.bodyMedium)
    }
}

private enum class PlanDialog { None, Grid, ColumnType, FootingType }

@Composable
private fun columnLabel(t: ColumnTypeDef): String =
    "\u2066" + stringResource(
        R.string.plan2d_chip_column, t.id, t.widthMm.toInt().toString(), t.depthMm.toInt().toString()
    ) + "\u2069"

@Composable
private fun footingLabel(t: FootingTypeDef): String =
    "\u2066" + stringResource(R.string.plan2d_chip_footing, t.id, t.pKn.toInt().toString()) + "\u2069"

/**
 * The page toolbar: one fixed row of icons that never scrolls sideways, and one hint line under it.
 * A type icon opens its type list plus "New ... type..."; the tinted icon is the mode you are in.
 */
@Composable
private fun PlanToolbar(
    state: PlanState,
    kind: PlanElementKind,
    selectedId: String?,
    hint: String,
    onSelectColumn: (String) -> Unit,
    onSelectFooting: (String) -> Unit,
    onNewColumnType: () -> Unit,
    onNewFootingType: () -> Unit,
    onGrid: () -> Unit,
    onExport: () -> Unit,
    exportEnabled: Boolean
) {
    var columnMenu by remember { mutableStateOf(false) }
    var footingMenu by remember { mutableStateOf(false) }
    Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    PlanToolIcon(
                        icon = Icons.Default.ViewColumn,
                        description = stringResource(R.string.plan2d_tool_place_column),
                        selected = kind == PlanElementKind.COLUMN && selectedId != null,
                        onClick = { columnMenu = true }
                    )
                    DropdownMenu(expanded = columnMenu, onDismissRequest = { columnMenu = false }) {
                        state.columnTypes.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(columnLabel(t)) },
                                leadingIcon = {
                                    if (kind == PlanElementKind.COLUMN && selectedId == t.id) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    columnMenu = false
                                    onSelectColumn(t.id)
                                }
                            )
                        }
                        if (state.columnTypes.isNotEmpty()) HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.plan2d_menu_new_column_type)) },
                            onClick = {
                                columnMenu = false
                                onNewColumnType()
                            }
                        )
                    }
                }
                Box {
                    PlanToolIcon(
                        icon = Icons.Default.Foundation,
                        description = stringResource(R.string.plan2d_tool_place_footing),
                        selected = kind == PlanElementKind.FOOTING && selectedId != null,
                        onClick = { footingMenu = true }
                    )
                    DropdownMenu(expanded = footingMenu, onDismissRequest = { footingMenu = false }) {
                        state.footingTypes.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(footingLabel(t)) },
                                leadingIcon = {
                                    if (kind == PlanElementKind.FOOTING && selectedId == t.id) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    footingMenu = false
                                    onSelectFooting(t.id)
                                }
                            )
                        }
                        if (state.footingTypes.isNotEmpty()) HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.plan2d_menu_new_footing_type)) },
                            onClick = {
                                footingMenu = false
                                onNewFootingType()
                            }
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                PlanToolIcon(
                    icon = Icons.Default.GridOn,
                    description = stringResource(R.string.plan2d_tool_grid),
                    selected = false,
                    onClick = onGrid
                )
                PlanToolIcon(
                    icon = Icons.Default.FileDownload,
                    description = stringResource(R.string.plan2d_tool_export),
                    selected = false,
                    enabled = exportEnabled,
                    onClick = onExport
                )
            }
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 2.dp)
            )
        }
    }
}

@Composable
private fun PlanToolIcon(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(48.dp)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                CircleShape
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
