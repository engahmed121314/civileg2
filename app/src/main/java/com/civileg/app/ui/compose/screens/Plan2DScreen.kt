package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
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

            // Toolbar: the grid and type editors used to sit loose in the body. They are popups behind icon buttons now,
            // the way the frame page's toolbar works, so the body starts at the plan itself.
            var chipsShown by remember { mutableStateOf(true) }
            var gridOpen by remember { mutableStateOf(false) }
            var typesOpen by remember { mutableStateOf(false) }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { chipsShown = !chipsShown }) {
                        Icon(
                            imageVector = if (chipsShown) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = stringResource(
                                if (chipsShown) R.string.plan2d_tools_hide else R.string.plan2d_tools_show
                            )
                        )
                    }
                    Text(
                        stringResource(R.string.plan2d_tools),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Box {
                        IconButton(onClick = { gridOpen = true }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.plan2d_tool_grid))
                        }
                        DropdownMenu(expanded = gridOpen, onDismissRequest = { gridOpen = false }) {
                            Box(Modifier.widthIn(max = 340.dp).padding(12.dp)) {
                                GridEditor(state.grid) { viewModel.setGrid(it) }
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { typesOpen = true }) {
                            Icon(Icons.Default.List, contentDescription = stringResource(R.string.plan2d_tool_types))
                        }
                        DropdownMenu(expanded = typesOpen, onDismissRequest = { typesOpen = false }) {
                            Box(Modifier.widthIn(max = 340.dp).padding(12.dp)) {
                                TypeEditor(
                                    onAddColumn = { viewModel.addColumnType(it); typesOpen = false },
                                    onAddFooting = { viewModel.addFootingType(it); typesOpen = false },
                                    nextColumnId = "CT${state.columnTypes.size + 1}",
                                    nextFootingId = "FT${state.footingTypes.size + 1}"
                                )
                            }
                        }
                    }
                }
            }

            // Type picker: tap a chip, then tap a grid node to place (tap again to remove). The row scrolls: with a
            // column and a footing type the last chip used to fall off the right edge of a narrow phone unreachable.
            if (chipsShown) Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                state.columnTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.COLUMN && selectedId == t.id,
                        onClick = { viewModel.selectType(PlanElementKind.COLUMN, t.id) },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_column, t.id, t.widthMm.toInt().toString(), t.depthMm.toInt().toString()) + "\u2069") }
                    )
                }
                state.footingTypes.forEach { t ->
                    FilterChip(
                        selected = kind == PlanElementKind.FOOTING && selectedId == t.id,
                        onClick = { viewModel.selectType(PlanElementKind.FOOTING, t.id) },
                        label = { Text("\u2066" + stringResource(R.string.plan2d_chip_footing, t.id, t.pKn.toInt().toString()) + "\u2069") }
                    )
                }
            }

            PlanCanvas(state, table, onNode = { i, j -> viewModel.tapNode(i, j) })

            table?.let { QuantitiesTable(it) }

            Button(
                enabled = table?.elements?.isNotEmpty() == true,
                onClick = {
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
            ) { Text(stringResource(R.string.export_autocad_dxf)) }
            exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun GridEditor(grid: GridSpec, onChange: (GridSpec) -> Unit) {
    var xs by remember(grid) { mutableStateOf(grid.xSpansMm.joinToString(",") { it.toInt().toString() }) }
    var ys by remember(grid) { mutableStateOf(grid.ySpansMm.joinToString(",") { it.toInt().toString() }) }
    var err by remember { mutableStateOf<String?>(null) }
    val errSpans = stringResource(R.string.plan2d_err_spans)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(xs, { xs = it }, label = { Text(stringResource(R.string.plan2d_x_spans)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(ys, { ys = it }, label = { Text(stringResource(R.string.plan2d_y_spans)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(onClick = {
            val px = parseSpans(xs); val py = parseSpans(ys)
            if (px == null || py == null) err = errSpans
            else { err = null; onChange(GridSpec(px, py)) }
        }) { Text(stringResource(R.string.plan2d_apply_grid)) }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

private fun parseSpans(s: String): List<Double>? {
    val parts = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val v = parts.map { it.toDoubleOrNull() ?: return null }
    return if (v.all { it > 0.0 }) v else null
}

@Composable
private fun TypeEditor(
    onAddColumn: (ColumnTypeDef) -> Unit,
    onAddFooting: (FootingTypeDef) -> Unit,
    nextColumnId: String,
    nextFootingId: String
) {
    var b by remember { mutableStateOf("300") }
    var d by remember { mutableStateOf("600") }
    var pu by remember { mutableStateOf("1200") }
    var ps by remember { mutableStateOf("850") }
    var soil by remember { mutableStateOf("150") }
    var fcu by remember { mutableStateOf("30") }
    var fy by remember { mutableStateOf("400") }
    var code by remember { mutableStateOf(DesignCode.ECP) }
    var err by remember { mutableStateOf<String?>(null) }
    val errColumn = stringResource(R.string.plan2d_err_column_fields)
    val errFooting = stringResource(R.string.plan2d_err_footing_fields)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(b, stringResource(R.string.plan2d_f_b), Modifier.weight(1f)) { b = it }
            num(d, stringResource(R.string.plan2d_f_h), Modifier.weight(1f)) { d = it }
            num(pu, stringResource(R.string.plan2d_f_pu), Modifier.weight(1f)) { pu = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            num(ps, stringResource(R.string.plan2d_f_service), Modifier.weight(1f)) { ps = it }
            num(soil, stringResource(R.string.plan2d_f_soil), Modifier.weight(1f)) { soil = it }
            num(fcu, stringResource(R.string.plan2d_f_fcu), Modifier.weight(1f)) { fcu = it }
            num(fy, stringResource(R.string.plan2d_f_fy), Modifier.weight(1f)) { fy = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DesignCode.values().forEach { c ->
                FilterChip(selected = code == c, onClick = { code = c }, label = { Text(c.name) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = {
                val v = listOf(b, d, pu, fcu, fy).map { it.toDoubleOrNull() }
                if (v.any { it == null || it <= 0.0 }) err = errColumn
                else { err = null; onAddColumn(ColumnTypeDef(nextColumnId, nextColumnId, v[0]!!, v[1]!!, v[2]!!, v[3]!!, v[4]!!, code)) }
            }) { Text(stringResource(R.string.plan2d_add_column_type)) }
            OutlinedButton(onClick = {
                val v = listOf(b, d, pu, ps, soil, fcu, fy).map { it.toDoubleOrNull() }
                if (v.any { it == null || it <= 0.0 }) err = errFooting
                else { err = null; onAddFooting(FootingTypeDef(nextFootingId, nextFootingId, v[2]!!, v[3]!!, v[4]!!, v[0]!!, v[1]!!, v[5]!!, v[6]!!, code)) }
            }) { Text(stringResource(R.string.plan2d_add_footing_type)) }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun num(value: String, label: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, modifier = modifier, singleLine = true)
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
        Modifier.fillMaxWidth().height(320.dp).background(MaterialTheme.colorScheme.surface)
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
