package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * The 2D plan page: grid, column and footing types, tap-to-place, the drawing, quantities table,
 * DXF export. Quantities only: no prices, no structural-safety statement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan2DScreen(
    projectId: Long,
    onNavigateBack: () -> Unit = {},
    /** Opens the page of the element long-pressed, by its own id: the design it is drawn from, or a new one. */
    onOpenElement: (Int) -> Unit = {},
    viewModel: Plan2DViewModel = hiltViewModel()
) {
    // The plan belongs to one project: load that project's saved plan once per project id.
    LaunchedEffect(projectId) { viewModel.load(projectId) }

    // A design saved on an element's page writes that element's link to its row. Reading the links back when
    // this page is shown again is what makes the plan follow it, and it has to happen before the next edit is
    // written over the top of it.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.refreshDesignLinks()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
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

            GridEditor(state.grid) { viewModel.setGrid(it) }
            TypeEditor(
                onAddColumn = { viewModel.addColumnType(it) },
                onAddFooting = { viewModel.addFootingType(it) },
                nextColumnId = "CT${state.columnTypes.size + 1}",
                nextFootingId = "FT${state.footingTypes.size + 1}"
            )

            // Type picker: tap a chip, then tap a grid node to place (tap again to remove).
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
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

            // Bulk placement: the two things a plan of any size needs, without tapping every node. The type
            // used is the selected chip of that kind, or the first type the user defined, and the button is
            // disabled when it would change nothing.
            val columnTypeId = (if (kind == PlanElementKind.COLUMN) selectedId else null)
                ?.takeIf { id -> state.columnTypes.any { it.id == id } }
                ?: state.columnTypes.firstOrNull()?.id
            val footingTypeId = (if (kind == PlanElementKind.FOOTING) selectedId else null)
                ?.takeIf { id -> state.footingTypes.any { it.id == id } }
                ?: state.footingTypes.firstOrNull()?.id
            val nodes = state.grid.xLines.size * state.grid.yLines.size
            val columnsPlaced = state.elements.count { it.kind == PlanElementKind.COLUMN }
            val withoutFooting = state.columnsWithoutFooting().size
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    enabled = columnTypeId != null && nodes > columnsPlaced,
                    onClick = { columnTypeId?.let { viewModel.fillColumns(it) } }
                ) { Text(stringResource(R.string.plan2d_place_columns)) }
                OutlinedButton(
                    enabled = footingTypeId != null && withoutFooting > 0,
                    onClick = { footingTypeId?.let { viewModel.distributeFootings(it) } }
                ) { Text(stringResource(R.string.plan2d_place_footings)) }
            }
            // The result line: what the plan holds now, counted from the same state the drawing and the
            // quantities table are built from, so it cannot disagree with either of them.
            Text(
                stringResource(
                    R.string.plan2d_result_line,
                    state.grid.xLines.size, state.grid.yLines.size,
                    columnsPlaced,
                    state.elements.count { it.kind == PlanElementKind.FOOTING }
                ),
                style = MaterialTheme.typography.bodySmall
            )

            val drawing = remember(state, table) {
                PlanDrawing.of(
                    state,
                    table?.columnSizes.orEmpty(),
                    table?.footingSizes.orEmpty(),
                    table?.elements.orEmpty().filter { !it.designConfirmed }.map { it.mark }.toSet(),
                    state.layers
                )
            }
            PlanLayerToggles(state.layers) { kind, visible -> viewModel.setLayerVisible(kind, visible) }
            PlanCanvas(
                drawing,
                onNode = { i, j -> viewModel.tapNode(i, j) },
                // A long press names an element instead of placing one: it opens that element's own page.
                onLongPressNode = { i, j ->
                    // Only a footing has a page in this stage; another kind is left alone rather than opening
                    // a page that is not its own.
                    PlanDrawing.elementAt(drawing, i, j)
                        ?.takeIf { it.kind == PlanElementKind.FOOTING }
                        ?.let { onOpenElement(it.elementId) }
                }
            )

            // A tap selects; it never removes. Removal is this button, and it names what goes.
            val selectedId by viewModel.selectedElement.collectAsState()
            val selectedElement = selectedId?.let { id -> state.elements.firstOrNull { it.id == id } }
            var pendingRemoval by remember { mutableStateOf<PlacedElement?>(null) }
            selectedElement?.let { element ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.markOf(element) + "  " + if (element.designId != null)
                            com.civileg.app.domain.calculations.fsT(
                                "مرتبط بتصميم محفوظ",
                                "Linked to a saved design"
                            )
                        else com.civileg.app.domain.calculations.fsT("بدون تصميم", "No design"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { pendingRemoval = element }) {
                        Text(com.civileg.app.domain.calculations.fsT("حذف", "Remove"))
                    }
                }
            }
            pendingRemoval?.let { element ->
                AlertDialog(
                    onDismissRequest = { pendingRemoval = null },
                    title = { Text(com.civileg.app.domain.calculations.fsT("حذف العنصر", "Remove element")) },
                    text = {
                        Text(
                            if (element.designId != null)
                                com.civileg.app.domain.calculations.fsT(
                                    "${state.markOf(element)} مرتبط بتصميم محفوظ. حذفه يحذف موضعه من المسقط فقط، والتصميم يبقى في المشروع.",
                                    "${state.markOf(element)} is linked to a saved design. Removing it removes its place on the plan only; the design stays in the project."
                                )
                            else com.civileg.app.domain.calculations.fsT(
                                "${state.markOf(element)} ليس مرتبطًا بتصميم. حذفه يحذف موضعه من المسقط فقط.",
                                "${state.markOf(element)} has no design. Removing it removes its place on the plan only."
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.removeSelected()
                            pendingRemoval = null
                        }) { Text(com.civileg.app.domain.calculations.fsT("حذف", "Remove")) }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingRemoval = null }) {
                            Text(com.civileg.app.domain.calculations.fsT("إلغاء", "Cancel"))
                        }
                    }
                )
            }
            PlanLegend(drawing)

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

/**
 * The plan drawing: grid with its axis names on all four ends, one dimension per bay and the overall
 * dimension, the placed columns and footings at their designed sizes with their marks, and pinch zoom
 * with pan for reading a large layout. What to draw comes from [PlanDrawing], the same description the
 * exported sheet uses, so the page and the sheet cannot disagree.
 *
 * Text is thinned by measured width, not by a guessed threshold: a dimension number is drawn only when
 * the bay is wider than the number itself, and element marks only when the bay is wider than a mark, both
 * computed from the text size the drawing actually uses (PlanDrawing's fit helpers). Elements carry their
 * mark alone; the type, the size and the count are in the legend under the drawing, because 49 footings
 * each labelled "F12 2200x2200" run into the axis names and into each other.
 */
/**
 * One toggle per element kind. A hidden layer is not drawn on the page, but its elements are still placed and
 * still counted, so hiding is a view of the same plan and never a deletion.
 */
@Composable
private fun PlanLayerToggles(
    layers: List<PlanLayer>,
    onToggle: (PlanElementKind, Boolean) -> Unit
) {
    val ordered = PlanLayers.byKind(layers).values.toList()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (layer in ordered) {
            val name = when (layer.kind) {
                PlanElementKind.COLUMN -> "COLUMNS"
                PlanElementKind.FOOTING -> "FOOTINGS"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = layer.visible, onCheckedChange = { onToggle(layer.kind, it) })
                Text(name, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun PlanCanvas(
    drawing: PlanDrawing.Drawing,
    onNode: (Int, Int) -> Unit,
    onLongPressNode: (Int, Int) -> Unit = { _, _ -> }
) {
    val gridColor = MaterialTheme.colorScheme.outline
    val labelArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val dimArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val failedColor = MaterialTheme.colorScheme.error
    val colColor = Color(0xFF1565C0)
    val ftgColor = Color(0xFF2E7D32)

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(420.dp).background(MaterialTheme.colorScheme.surface)
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val marginPx = with(density) { 76.dp.toPx() }
        val baseScale = remember(drawing, widthPx, heightPx, marginPx) {
            PlanDrawing.fitScale(drawing, widthPx, heightPx, marginPx)
        }
        var zoom by remember(drawing) { mutableStateOf(1f) }
        var pan by remember(drawing) { mutableStateOf(Offset.Zero) }

        val scale = baseScale * zoom
        val midX = (drawing.minXMm + drawing.maxXMm) / 2.0
        val midY = (drawing.minYMm + drawing.maxYMm) / 2.0
        val minBayPx = ((drawing.xSpans.minOfOrNull { it.lengthMm } ?: drawing.widthMm) * scale).toFloat()

        val gesture = Modifier
            .pointerInput(drawing) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    zoom = (zoom * zoomChange).coerceIn(1f, 6f)
                    pan += panChange
                }
            }
            .pointerInput(drawing, scale, pan) {
                // The node a gesture lands on, or null when it lands nowhere near one, so a stray tap places
                // nothing and a stray long press opens nothing.
                fun nearestNode(tap: Offset): Pair<Int, Int>? {
                    var best: Pair<Int, Int>? = null
                    var bestD = Float.MAX_VALUE
                    for (i in drawing.xLinesMm.indices) {
                        for (j in drawing.yLinesMm.indices) {
                            val px = size.width / 2f + pan.x + ((drawing.xLinesMm[i] - midX) * scale).toFloat()
                            val py = size.height / 2f + pan.y - ((drawing.yLinesMm[j] - midY) * scale).toFloat()
                            val d = hypot(px - tap.x, py - tap.y)
                            if (d < bestD) { bestD = d; best = i to j }
                        }
                    }
                    return if (bestD <= 36f) best else null
                }
                detectTapGestures(
                    onTap = { tap -> nearestNode(tap)?.let { onNode(it.first, it.second) } },
                    onLongPress = { tap -> nearestNode(tap)?.let { onLongPressNode(it.first, it.second) } }
                )
            }

        Canvas(Modifier.fillMaxSize().then(gesture)) {
            fun pt(xMm: Double, yMm: Double) = Offset(
                (size.width / 2f + pan.x + (xMm - midX) * scale).toFloat(),
                (size.height / 2f + pan.y - (yMm - midY) * scale).toFloat()
            )

            val paint = android.graphics.Paint().apply { isAntiAlias = true }
            fun text(t: String, x: Float, y: Float, sizePx: Float, color: Int, align: android.graphics.Paint.Align) {
                paint.color = color
                paint.textSize = sizePx
                paint.textAlign = align
                drawContext.canvas.nativeCanvas.drawText(t, x, y, paint)
            }

            val xs = drawing.xLinesMm
            val ys = drawing.yLinesMm
            val axisPx = 10.sp.toPx()
            val dimPx = 8.sp.toPx()
            val gap = 4.dp.toPx()
            val band = 14.dp.toPx()

            // Grid lines, run past the outer lines as the sheet runs them, and a dot at every node.
            for (x in xs) {
                drawLine(gridColor, pt(x, ys.first() - PlanDrawing.GRID_OVERHANG_MM), pt(x, ys.last() + PlanDrawing.GRID_OVERHANG_MM), strokeWidth = 1f)
            }
            for (y in ys) {
                drawLine(gridColor, pt(xs.first() - PlanDrawing.GRID_OVERHANG_MM, y), pt(xs.last() + PlanDrawing.GRID_OVERHANG_MM, y), strokeWidth = 1f)
            }
            for (x in xs) for (y in ys) drawCircle(gridColor, 3f, pt(x, y))

            // Everything outside the plan hangs off the drawing extents, not off the outer grid lines:
            // the outermost columns and footings sit ON those lines, so a label placed against them would
            // land inside an element.
            val topEdge = pt(0.0, drawing.maxYMm).y
            val bottomEdge = pt(0.0, drawing.minYMm).y
            val leftEdge = pt(drawing.minXMm, 0.0).x
            val rightEdge = pt(drawing.maxXMm, 0.0).x

            // Axis names on all four ends.
            for (i in xs.indices) {
                val x = pt(xs[i], 0.0).x
                text(drawing.xLabels[i], x, topEdge - gap, axisPx, labelArgb, android.graphics.Paint.Align.CENTER)
                text(drawing.xLabels[i], x, bottomEdge + gap + axisPx, axisPx, labelArgb, android.graphics.Paint.Align.CENTER)
            }
            for (j in ys.indices) {
                val y = pt(0.0, ys[j]).y
                text(drawing.yLabels[j], leftEdge - gap, y + axisPx / 3f, axisPx, labelArgb, android.graphics.Paint.Align.RIGHT)
                text(drawing.yLabels[j], rightEdge + gap, y + axisPx / 3f, axisPx, labelArgb, android.graphics.Paint.Align.LEFT)
            }

            // One dimension per bay, above and below on X and left and right on Y, with the overall dimension outside them.
            val dimArgbColor = Color(dimArgb)
            fun dimH(fromMm: Double, toMm: Double, y: Float, label: String, drawLabel: Boolean) {
                val x1 = pt(fromMm, 0.0).x
                val x2 = pt(toMm, 0.0).x
                drawLine(dimArgbColor, Offset(x1, y), Offset(x2, y), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x1, y - 4f), Offset(x1, y + 4f), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x2, y - 4f), Offset(x2, y + 4f), strokeWidth = 1f)
                if (drawLabel) text(label, (x1 + x2) / 2f, y - 3f, dimPx, dimArgb, android.graphics.Paint.Align.CENTER)
            }
            fun dimV(fromMm: Double, toMm: Double, x: Float, label: String, drawLabel: Boolean) {
                val y1 = pt(0.0, fromMm).y
                val y2 = pt(0.0, toMm).y
                drawLine(dimArgbColor, Offset(x, y1), Offset(x, y2), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x - 4f, y1), Offset(x + 4f, y1), strokeWidth = 1f)
                drawLine(dimArgbColor, Offset(x - 4f, y2), Offset(x + 4f, y2), strokeWidth = 1f)
                if (drawLabel) text(label, x - 3f, (y1 + y2) / 2f, dimPx, dimArgb, android.graphics.Paint.Align.CENTER)
            }
            val drawDimLabels = PlanDrawing.dimensionLabelsFit(drawing, minBayPx, dimPx)
            val spanTop = topEdge - gap - axisPx - band
            val spanBottom = bottomEdge + gap + axisPx + band
            val spanLeft = leftEdge - gap - axisPx - band
            val spanRight = rightEdge + gap + axisPx + band
            for (span in drawing.xSpans) {
                dimH(span.fromMm, span.toMm, spanTop, span.text, drawDimLabels)
                dimH(span.fromMm, span.toMm, spanBottom, span.text, drawDimLabels)
            }
            for (span in drawing.ySpans) {
                dimV(span.fromMm, span.toMm, spanLeft, span.text, drawDimLabels)
                dimV(span.fromMm, span.toMm, spanRight, span.text, drawDimLabels)
            }
            if (drawing.xSpans.isNotEmpty()) {
                dimH(xs.first(), xs.last(), spanTop - band * 1.6f, PlanDrawing.fmt(drawing.xOverallMm), true)
            }
            if (drawing.ySpans.isNotEmpty()) {
                dimV(ys.first(), ys.last(), spanLeft - band * 1.6f, PlanDrawing.fmt(drawing.yOverallMm), true)
            }

            // Placed elements at their designed sizes, with their marks once the layout is large enough to read them.
            val drawLabels = PlanDrawing.elementLabelsFit(drawing, minBayPx, dimPx)
            // Footings first, so a column standing on one is drawn over it, as the sheet does.
            for (e in drawing.elements.sortedBy { if (it.kind == PlanElementKind.COLUMN) 1 else 0 }) {
                val centre = pt(e.centreXMm, e.centreYMm)
                val size = e.sizeMm
                if (size == null) {
                    drawCircle(failedColor, 8f, centre, style = Stroke(2f))
                } else {
                    val w = (size.first * scale).toFloat()
                    val h = (size.second * scale).toFloat()
                    val colour = if (e.kind == PlanElementKind.COLUMN) colColor else ftgColor
                    drawRect(colour, Offset(centre.x - w / 2f, centre.y - h / 2f), Size(w, h), style = Stroke(2f))
                    if (drawLabels) {
                        // A column's mark sits beside its outline, never on it: at a 7x7 fit the column is about
                        // 6 px and a mark drawn over it is a blob. A footing's mark sits inside its box, lifted
                        // clear of the border so it cannot read as part of the outline, and is left off when the
                        // box is too small to hold it - the legend carries every mark either way.
                        if (e.kind == PlanElementKind.COLUMN) {
                            text(e.pageLabel, centre.x + w / 2f + 3f, centre.y - h / 2f - 3f, dimPx, labelArgb, android.graphics.Paint.Align.LEFT)
                        } else if (PlanDrawing.footingMarkFits(w, h, e.pageLabel, dimPx)) {
                            text(e.pageLabel, centre.x - w / 2f + 2f, centre.y + h / 2f - 3f - dimPx * 0.22f, dimPx, labelArgb, android.graphics.Paint.Align.LEFT)
                        }
                    }
                }
            }
        }

        TextButton(
            onClick = { zoom = 1f; pan = Offset.Zero },
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)
        ) {
            Text(stringResource(R.string.plan2d_canvas_fit), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** The legend under the drawing: one row per placed type, then the marks the drawing cannot hide. */
@Composable
private fun PlanLegend(d: PlanDrawing.Drawing) {
    val legendFmt = stringResource(R.string.plan2d_legend_row)
    val missingFmt = stringResource(R.string.plan2d_missing_footing_note)
    val unconfirmedFmt = stringResource(R.string.plan2d_unconfirmed_note)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        d.legend.forEach { row ->
            Text(
                String.format(legendFmt, row.typeName, row.marks.joinToString(", "), row.sizeText, row.count),
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (d.columnsWithoutFooting.isNotEmpty()) {
            Text(
                String.format(missingFmt, d.columnsWithoutFooting.joinToString(", ")),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (d.unconfirmedMarks.isNotEmpty()) {
            Text(
                String.format(unconfirmedFmt, d.unconfirmedMarks.joinToString(", ")),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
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
