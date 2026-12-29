package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import com.civileg.app.utils.DxfDrawable
import com.civileg.app.utils.DxfExporter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws a calculation-driven DXF sheet (the same [DxfDrawable] that the DXF/PDF export writes) inside the
 * drawing card, so the screen shows the same marks, shapes and schedule as the exported sheet.
 * The preview opens on the drawing alone, fitted to the drawing's own bounding box: the sheet border and the title block
 * belong to the exported sheet, and fitting them on screen shrank the reinforcement into a corner of an A3 frame.
 * Pinch to zoom (1x to 8x over the fitted scale), drag to pan while zoomed (the drawing never leaves the frame),
 * double-tap to reset. 1:1 shows the sheet at its own scale and FIT returns to the fitted view. Content is clipped to
 * the card. At the fitted scale a one-finger drag is not consumed, so the page still scrolls.
 */
internal data class DxfSheetEntity(
    val kind: Char,                 // L line/polyline, C circle, A arc, T text
    val xs: DoubleArray,
    val ys: DoubleArray,
    val r: Double = 0.0,
    val a0: Double = 0.0,
    val a1: Double = 0.0,
    val text: String = "",
    val height: Double = 0.0,
    val rotation: Double = 0.0,
    val layer: String = "0",
    val closed: Boolean = false,
    /**
     * The entity's own colour, group 62 of its record, or 0 when it has none.
     *
     * Read from the file rather than assumed: the exporter writes this number for a bar and for its schedule row, and
     * the print paints from the same number, so the two surfaces cannot drift.
     */
    val aci: Int = 0
)

internal fun parseDxfSheet(dxf: String): List<DxfSheetEntity> {
    val lines = dxf.split('\n').map { it.trimEnd('\r') }
    val out = ArrayList<DxfSheetEntity>()

    // ── Records ────────────────────────────────────────────────────────────────────────────────────
    // (type, codes) for every entity, in both sections. A DIMENSION keeps its geometry in the anonymous block it
    // names and an INSERT places a block, so neither is drawable from the ENTITIES section alone: this parser used
    // to walk that section only and drew neither, which is why the sheet on screen and the sheet in the PDF came
    // out undimensioned while the DXF itself carried every dimension.
    data class Rec(val type: String, val codes: MutableList<Pair<Int, String>>)
    val blocks = HashMap<String, MutableList<Rec>>()
    val entities = ArrayList<Rec>()
    var section = ""
    var current: Rec? = null
    var blockName: String? = null
    var i = 0
    while (i + 1 < lines.size) {
        val code = lines[i].trim().toIntOrNull()
        val value = lines[i + 1].trim()
        i += 2
        if (code == null) continue
        if (code == 0) {
            current?.let { rec ->
                when {
                    section == "BLOCKS" && blockName != null && rec.type != "BLOCK" && rec.type != "ENDBLK" ->
                        blocks.getOrPut(blockName!!) { ArrayList() }.add(rec)
                    section == "ENTITIES" -> entities.add(rec)
                }
            }
            current = Rec(value, ArrayList<Pair<Int, String>>())
            when (value) {
                "SECTION" -> section = ""
                "ENDSEC" -> section = ""
                "ENDBLK" -> blockName = null
                else -> {}
            }
            continue
        }
        if (code == 2 && current?.type == "SECTION") { section = value; continue }
        if (code == 2 && current?.type == "BLOCK" && section == "BLOCKS") { blockName = value; continue }
        current?.codes?.add(code to value)
    }
    current?.let { rec -> if (section == "ENTITIES") entities.add(rec) }

    // ── Drawing ────────────────────────────────────────────────────────────────────────────────────
    fun emit(rec: Rec, tx: Double, ty: Double, sx: Double, sy: Double, rot: Double, depth: Int) {
        val layer = rec.codes.firstOrNull { it.first == 8 }?.second ?: "0"
        // 62 is the entity's own colour, written after the layer by the exporter. 256 is BYLAYER and 0 is BYBLOCK:
        // both mean "no colour of my own", which is what a line that is not a bar carries.
        val aci = rec.codes.firstOrNull { it.first == 62 }?.second?.toIntOrNull()?.takeIf { it in 1..255 } ?: 0
        fun add(e: DxfSheetEntity) {
            out.add(if (aci > 0) e.copy(aci = aci) else e)
        }
        fun num(c: Int) = rec.codes.firstOrNull { it.first == c }?.second?.toDoubleOrNull() ?: 0.0
        fun px(x: Double, y: Double): Pair<Double, Double> {
            val c = kotlin.math.cos(rot); val s = kotlin.math.sin(rot)
            val xr = x * c - y * s; val yr = x * s + y * c
            return Pair(tx + xr * sx, ty + yr * sy)
        }
        when (rec.type) {
            "LINE" -> {
                val a = px(num(10), num(20)); val b = px(num(11), num(21))
                add(DxfSheetEntity('L', doubleArrayOf(a.first, b.first), doubleArrayOf(a.second, b.second), layer = layer))
            }
            "LWPOLYLINE" -> {
                val xs = rec.codes.filter { it.first == 10 }.mapNotNull { it.second.toDoubleOrNull() }
                val ys = rec.codes.filter { it.first == 20 }.mapNotNull { it.second.toDoubleOrNull() }
                val n = min(xs.size, ys.size)
                if (n >= 2) {
                    val flags = rec.codes.firstOrNull { it.first == 70 }?.second?.toIntOrNull() ?: 0
                    val pts = (0 until n).map { px(xs[it], ys[it]) }
                    add(DxfSheetEntity('L', pts.map { it.first }.toDoubleArray(), pts.map { it.second }.toDoubleArray(),
                        layer = layer, closed = (flags and 1) == 1))
                }
            }
            "CIRCLE" -> {
                val c0 = px(num(10), num(20))
                add(DxfSheetEntity('C', doubleArrayOf(c0.first), doubleArrayOf(c0.second), r = num(40) * kotlin.math.abs(sx), layer = layer))
            }
            "ARC" -> {
                val c0 = px(num(10), num(20))
                add(DxfSheetEntity('A', doubleArrayOf(c0.first), doubleArrayOf(c0.second), r = num(40) * kotlin.math.abs(sx),
                    a0 = num(50), a1 = num(51), layer = layer))
            }
            "SOLID" -> {
                val pts = ArrayList<Pair<Double, Double>>()
                for (k in 0..3) {
                    val a = rec.codes.firstOrNull { it.first == 10 + k }?.second?.toDoubleOrNull()
                    val b = rec.codes.firstOrNull { it.first == 20 + k }?.second?.toDoubleOrNull()
                    if (a != null && b != null) pts.add(px(a, b))
                }
                if (pts.size >= 3) {
                    add(DxfSheetEntity('L', pts.map { it.first }.toDoubleArray(), pts.map { it.second }.toDoubleArray(),
                        layer = layer, closed = true))
                }
            }
            "TEXT", "MTEXT" -> {
                val t = rec.codes.firstOrNull { it.first == 1 }?.second ?: ""
                if (t.isNotBlank()) {
                    val clean = t.replace("%%c", "\u00D8").replace("%%C", "\u00D8").replace("%%d", "\u00B0").replace("%%p", "\u00B1")
                        .replace("\\P", " ")
                        .let { u -> Regex("\\\\U\\+([0-9A-Fa-f]{4})").replace(u) { m -> m.groupValues[1].toInt(16).toChar().toString() } }
                    val p0 = px(num(10), num(20))
                    add(DxfSheetEntity('T', doubleArrayOf(p0.first), doubleArrayOf(p0.second), text = clean,
                        height = num(40) * kotlin.math.abs(sx), rotation = num(50) + Math.toDegrees(rot), layer = layer))
                }
            }
            "INSERT", "DIMENSION" -> {
                val name = rec.codes.firstOrNull { it.first == 2 }?.second
                val body = name?.let { blocks[it] }
                if (body != null && depth < 4) {
                    // A DIMENSION's block is written in the sheet's own coordinates; an INSERT places its block.
                    val isDim = rec.type == "DIMENSION"
                    val bx = if (isDim) 0.0 else num(10)
                    val by = if (isDim) 0.0 else num(20)
                    val isx = if (isDim) 1.0 else (rec.codes.firstOrNull { it.first == 41 }?.second?.toDoubleOrNull() ?: 1.0)
                    val isy = if (isDim) 1.0 else (rec.codes.firstOrNull { it.first == 42 }?.second?.toDoubleOrNull() ?: 1.0)
                    val rot2 = if (isDim) 0.0 else Math.toRadians(num(50))
                    body.forEach { child -> emit(child, bx, by, isx, isy, rot2, depth + 1) }
                }
            }
        }
    }
    entities.forEach { emit(it, 0.0, 0.0, 1.0, 1.0, 0.0, 0) }
    return out
}

/**
 * The screen colour of an entity, by the steel type its layer names.
 *
 * The exporter resolves the app's own layer keys onto the office layers before it writes the file, so a sheet on
 * screen carries "SD-Lower RFT", "SD-Upper RFT" and "SD-Stirrups" - not "0_REBAR_BOTTOM" and its siblings. Reading
 * only the app keys painted every bar the fallback grey (or, on the sheets that put their marks on TEXT, yellow), so
 * the drawing separated element types by colour and not steel types. Both spellings are read here: the keys for a
 * drawing that has not been through the office mapping, the office names for one that has.
 */
/**
 * The colours the sheet PRINTS in, for the PDF: white paper, dark linework, and steel colours chosen to read on white.
 *
 * Three outputs, three palettes, and this is the paper one. The screen card is dark and keeps [layerColor]; the DXF
 * carries no background of its own - AutoCAD opens it black - so it keeps the office colours, which were chosen for a
 * black model space (yellow concrete, green-and-yellow dimensions, cyan bottom steel). A PDF is a sheet of paper, so
 * the same drawing is captured here instead: everything that is not steel prints black, and the steel keeps four
 * colours that separate on white - a deep blue that reads where the DXF's pale cyan does not.
 */
private fun paperLayerColor(layer: String): Color = when {
    layer.contains("REBAR_BOTTOM") || layer.contains("Lower RFT") -> Color(0xFF1A56C4)   // bottom steel: deep blue
    layer.contains("REBAR_TOP") || layer.contains("Upper RFT") -> Color(0xFFB0189A)      // top steel: magenta
    layer.contains("STIRRUP") || layer.contains("Stirrups") -> Color(0xFFC62828)         // links: red
    layer.contains("DISTRIBUTION") || layer.contains("Bar distribution") -> Color(0xFF1B7F3B)
    layer == "REBAR" -> Color(0xFF1B7F3B)                                                // bent-up bars: green on paper
    // Concrete, dimensions, text, the sheet frame and the title block: one neutral, as the drawing's non-steel
    // linework prints in. Never white here - white on white paper is an empty sheet.
    else -> Color(0xFF000000)
}

private fun layerColor(layer: String): Color = when {
    layer.contains("DOWEL") -> Color(0xFFFFA726)  // column dowels: own colour, not the grey that blends with outlines
    layer.contains("REBAR_BOTTOM") || layer.contains("Lower RFT") -> Color(0xFFFF5A5A)   // bottom steel
    layer.contains("REBAR_TOP") || layer.contains("Upper RFT") -> Color(0xFF5AA0FF)      // top steel
    layer.contains("STAIR_CAGE") -> Color(0xFFFF9F1C)
    layer.contains("STIRRUP") || layer.contains("Stirrups") -> Color(0xFFC878FF)         // links
    layer.contains("DISTRIBUTION") || layer.contains("Bar distribution") -> Color(0xFF50DC50)
    // Bent-up bars keep the app's one position-agnostic key, which the office templates do not name: its own colour
    // rather than the outline grey, so a fourth steel type reads as a fourth colour.
    layer == "REBAR" -> Color(0xFF7CE38B)
    layer.contains("DIM") -> Color(0xFF50C8FF)
    layer == "TEXT" || layer.contains("Text & Dim") -> Color(0xFFFFF08C)
    layer.contains("SLAB") -> Color(0xFFE6E6E6)
    else -> Color(0xFF9AA6B2)
}

/** Layers the exported sheet frame and its title block are drawn on. The on-screen preview leaves them out. */
private val SHEET_FRAME_LAYERS = setOf("SHEET", "TITLE")

internal fun dxfSheetBounds(entities: List<DxfSheetEntity>): DoubleArray {
        val measure = android.graphics.Paint().apply { typeface = android.graphics.Typeface.MONOSPACE }
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (e in entities) {
            for (k in e.xs.indices) {
                x0 = min(x0, e.xs[k] - e.r); x1 = max(x1, e.xs[k] + e.r)
                y0 = min(y0, e.ys[k] - e.r); y1 = max(y1, e.ys[k] + e.r)
            }
            if (e.kind == 'T') {
                measure.textSize = (e.height * TEXT_SCALE).toFloat().coerceAtLeast(1f)
                val tw = measure.measureText(e.text).toDouble()      // sheet units: 1 px per unit at scale 1
                val rad = e.rotation * PI / 180.0
                val ex = e.xs[0] + tw * cos(rad); val ey = e.ys[0] + tw * sin(rad)
                x0 = min(x0, min(e.xs[0], ex)); x1 = max(x1, max(e.xs[0], ex) + e.height)
                y0 = min(y0, min(e.ys[0], ey)); y1 = max(y1, max(e.ys[0], ey) + e.height)
            }
        }
        return doubleArrayOf(x0, y0, x1, y1)
}

/** Card height (dp) that fits the whole sheet at the given card width, never above maxDp, so the card has no empty dark area below the sheet. */
fun dxfSheetCardHeightDp(drawing: DxfDrawable, cardWidthDp: Float, maxDp: Int): Int {
    val ents = runCatching { parseDxfSheet(DxfExporter().renderToString(drawing)) }.getOrDefault(emptyList())
    // The card is sized to what the preview draws: the drawing, without the sheet border and title block.
    val content = ents.filter { it.layer !in SHEET_FRAME_LAYERS }
    val cb = dxfSheetBounds(content)
    val b = if (cb[2] > cb[0] && cb[3] > cb[1]) cb else dxfSheetBounds(ents)
    if (!(b[2] > b[0] && b[3] > b[1])) return maxDp
    val h = cardWidthDp * ((b[3] - b[1]) / (b[2] - b[0])).toFloat() + 24f + 64f
    return min(maxDp.toFloat(), h).toInt().coerceAtLeast(200)
}

@Composable
fun DxfSheetView(
    drawing: DxfDrawable,
    modifier: Modifier = Modifier.fillMaxSize(),
    /**
     * True when this view is being captured for paper (the PDF): the sheet is drawn on white with [paperLayerColor].
     * False on the page itself, where the dark card is the background and the palette is the screen's.
     */
    onPaper: Boolean = false
) {
    SheetTextRecorder.path("DxfSheetView")
    val density = LocalDensity.current.density
    val entities = remember(drawing) {
        runCatching { parseDxfSheet(DxfExporter().renderToString(drawing)) }.getOrDefault(emptyList())
    }
    // The border and the title block are the exported sheet's, not the preview's: on screen the drawing is shown alone
    // and fitted to itself. The export capture turns the frame back on for the bitmap the PDF embeds.
    val showFrame = DxfSheetControls.showSheetFrame.value
    val drawn = remember(entities, showFrame) {
        if (showFrame) entities else entities.filter { it.layer !in SHEET_FRAME_LAYERS }
    }
    // Text drawn in monospace at (height * 1.2) px per sheet unit at scale 1. The width is measured, not estimated.
    val bounds = remember(drawn, entities) {
        val b = dxfSheetBounds(drawn)
        if (b[2] > b[0] && b[3] > b[1]) b else dxfSheetBounds(entities)
    }
    var zoom by remember { mutableStateOf(1f) }
    var absolute by remember { mutableStateOf(false) }    // false: fitted to the drawing; true: 1:1 sheet scale
    var pan by remember { mutableStateOf(Offset.Zero) }   // offset of the drawing centre from the frame centre, in px
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val pad = 12f * density
    val valid = bounds[2] > bounds[0] && bounds[3] > bounds[1]
    val sheetW = if (valid) (bounds[2] - bounds[0]).toFloat() else 1f
    val sheetH = if (valid) (bounds[3] - bounds[1]).toFloat() else 1f

    // Fitted: the whole drawing inside the panel. 1:1: one drawing unit per dp, the drawing at the size it is drawn on
    // the sheet, so a plan wider than the phone is inspected by panning instead of being shrunk to a corner.
    fun fitScale(vs: IntSize): Float =
        if (absolute) density
        else min((vs.width - 2 * pad) / sheetW, (vs.height - 2 * pad) / sheetH).coerceAtLeast(1e-6f)

    // Keep the drawing inside the frame: when it is smaller than the frame it is centred, otherwise its edges cannot pass the frame edges.
    fun clampPan(p: Offset, z: Float, vs: IntSize): Offset {
        val cw = sheetW * fitScale(vs) * z + 2 * pad
        val ch = sheetH * fitScale(vs) * z + 2 * pad
        val mx = max(0f, (cw - vs.width) / 2f)
        val my = max(0f, (ch - vs.height) / 2f)
        return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
    }

    // The sheet is an English drawing: lay it out left to right even inside the Arabic (RTL) screens.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
    // The canvas is only as tall as the fitted drawing (never taller than the card), pinned to the top of the card, so
    // the drawing is not centred in a card that runs below the screen.
    val canvasH = min(maxHeight.value, maxWidth.value * sheetH / sheetW + 24f + 64f).dp
    Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(canvasH).clipToBounds()) {
    Canvas(
        modifier = Modifier.fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { zoom = 1f; absolute = false; pan = Offset.Zero })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val multi = ev.changes.count { it.pressed } > 1
                        // Only take the gesture for two fingers, or one finger while zoomed in. A one-finger drag at the fitted scale keeps scrolling the page.
                        if (viewSize.width > 0 && (multi || zoom > 1.001f || absolute)) {
                            val zc = ev.calculateZoom()
                            val pc = ev.calculatePan()
                            if (zc != 1f || pc != Offset.Zero) {
                                val newZoom = (zoom * zc).coerceIn(1f, 8f)
                                val applied = newZoom / zoom
                                val c = ev.changes.fold(Offset.Zero) { a, ch -> a + ch.position } / ev.changes.size.toFloat() -
                                    Offset(viewSize.width / 2f, viewSize.height / 2f)
                                val moved = c - (c - pan) * applied + pc
                                zoom = newZoom
                                pan = clampPan(moved, newZoom, viewSize)
                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            }
    ) {
        // A captured sheet is a sheet of paper: the white field is part of the drawing, not the card behind it.
        if (onPaper) drawRect(Color.White, size = size)
        if (drawn.isEmpty() || !valid) return@Canvas
        // A pass of this block replaces the pass before it, so the boxes the previous one recorded are not on the sheet
        // any more and a file that keeps them holds two drawings at once. Below the empty check on purpose: a pass with
        // nothing to draw is not a pass that replaces anything.
        if (com.civileg.app.BuildConfig.DEBUG) SheetTextRecorder.beginPass()
        val sc = fitScale(IntSize(size.width.toInt(), size.height.toInt())) * zoom
        val p = clampPan(pan, zoom, IntSize(size.width.toInt(), size.height.toInt()))
        val ox = (size.width - sheetW * sc) / 2f + p.x
        val oy = (size.height - sheetH * sc) / 2f + p.y
        fun px(x: Double) = ox + ((x - bounds[0]).toFloat()) * sc
        fun py(y: Double) = size.height - oy - ((y - bounds[1]).toFloat()) * sc
        val stroke = max(1.2f, 0.6f * density)
        val minText = 2f * density
        val paint = android.graphics.Paint().apply { isAntiAlias = true; typeface = android.graphics.Typeface.MONOSPACE }
        for (e in drawn) {
            // The entity's own colour when the file states one this app can resolve; otherwise the layer's, which is
            // what every entity used before the marks carried a colour. A mark whose index is not in the table prints
            // in its layer colour on purpose - see DxfAciColour - and that is visible rather than guessed.
            val own = com.civileg.app.utils.DxfAciColour.rgb(e.aci)
            val color = if (own != null) Color(own.argb)
                        else if (onPaper) paperLayerColor(e.layer) else layerColor(e.layer)
            when (e.kind) {
                'L' -> {
                    val path = androidx.compose.ui.graphics.Path()
                    for (k in e.xs.indices) {
                        if (k == 0) path.moveTo(px(e.xs[k]), py(e.ys[k])) else path.lineTo(px(e.xs[k]), py(e.ys[k]))
                    }
                    if (e.closed) path.close()
                    drawPath(path, color, style = Stroke(width = if (e.layer.contains("DOWEL")) stroke * 2.6f else stroke))
                }
                'C' -> drawCircle(color, radius = max(1.2f * density, (e.r * sc).toFloat()), center = Offset(px(e.xs[0]), py(e.ys[0])), style = Stroke(width = if (e.layer.contains("DOWEL")) stroke * 2.6f else stroke))
                'A' -> {
                    var a1 = e.a1
                    if (a1 < e.a0) a1 += 360.0
                    val path = androidx.compose.ui.graphics.Path()
                    val steps = 24
                    for (k in 0..steps) {
                        val a = (e.a0 + (a1 - e.a0) * k / steps) * PI / 180.0
                        val x = px(e.xs[0] + e.r * cos(a)); val y = py(e.ys[0] + e.r * sin(a))
                        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color, style = Stroke(width = stroke))
                }
                'T' -> {
                    val textPx = max(minText, (e.height * sc * TEXT_SCALE).toFloat())
                    paint.color = color.toArgb()
                    paint.textSize = textPx
                    var tx = px(e.xs[0]); val ty = py(e.ys[0])
                    // The minimum text size can be wider than its slot at the fitted scale; pull an unrotated line back
                    // inside the frame (only when fitted, so zoomed views keep text at its anchor).
                    if (!absolute && zoom <= 1.001f && e.rotation == 0.0) {
                        val tw = paint.measureText(e.text)
                        tx = min(tx, size.width - pad - tw).coerceAtLeast(pad / 2f)
                        // A line longer than the whole frame is shrunk to fit it when fitted (zoom in to read it).
                        if (tw > size.width - pad) paint.textSize = textPx * (size.width - pad) / tw
                    }
                    val nc = drawContext.canvas.nativeCanvas
                    nc.save()
                    nc.rotate(-e.rotation.toFloat(), tx, ty)
                    nc.drawText(e.text, tx, ty, paint)
                    nc.restore()
                    if (com.civileg.app.BuildConfig.DEBUG && SheetTextRecorder.sink != null) {
                        // The box this draw call used, from this paint: measureText and the font metrics after any
                        // shrink-to-fit above, so a line the fitted view shrank records the size it was drawn at.
                        // Recorded unrotated - the conservative direction, it can only over-report a stack.
                        val fm = paint.fontMetrics
                        // The size the sheet asks for, before the floor at :409 and before any shrink-to-fit: what the
                        // DXF says this string is. The drawn box and this one are recorded together so a reader can
                        // tell a stack in the drawing from a stack the fitted view invented - the floor is above the
                        // body text at 1:50 on a 420 dpi device, so at that scale every small string is drawn larger
                        // than the sheet asks and a pitch that clears its own height in the DXF does not clear it here.
                        val sheetPx = (e.height * sc * TEXT_SCALE).toFloat().coerceAtLeast(1e-4f)
                        val drawnPx = paint.textSize.coerceAtLeast(1e-4f)
                        val k = sheetPx / drawnPx
                        SheetTextRecorder.record(
                            tx, ty + fm.ascent, paint.measureText(e.text), fm.descent - fm.ascent,
                            paint.measureText(e.text) * k, (fm.descent - fm.ascent) * k, e.text
                        )
                    }
                }
            }
        }
    }
    // Buttons for zoom without a pinch (also used by the launch evidence): zoom in, zoom out, 1:1 sheet scale, and back
    // to the fitted view the panel opens in.
    if (!DxfSheetControls.hidden.value) Row(modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
        listOf("+", "-", "1:1", "FIT").forEach { label ->
            Text(
                text = label, color = Color.White, fontSize = MaterialTheme.typography.titleMedium.fontSize,
                modifier = Modifier.padding(start = 6.dp).background(Color(0xCC1E2A38), RoundedCornerShape(6.dp))
                    .clickable {
                        when (label) {
                            "+" -> { zoom = (zoom * 1.6f).coerceAtMost(8f); pan = clampPan(pan, zoom, viewSize) }
                            "-" -> {
                                zoom = (zoom / 1.6f).coerceAtLeast(1f)
                                pan = if (zoom <= 1.001f) Offset.Zero else clampPan(pan, zoom, viewSize)
                            }
                            "1:1" -> { absolute = true; zoom = 1f; pan = Offset.Zero }
                            else -> { absolute = false; zoom = 1f; pan = Offset.Zero }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
    }
    }
    }
}

/** Draw size of sheet text in px per sheet unit of text height at scale 1 (also used to measure the bounds). */
private const val TEXT_SCALE = 1.2

/** Set while a screen is captured for a PDF, so the zoom buttons are not printed into the report. */
object DxfSheetControls {
    val hidden = mutableStateOf(false)

    /**
     * True only while a screen is captured for export. The preview shows the drawing alone; the exported sheet keeps its
     * border and title block, which are what the paper copy needs and what the on-screen panel must not fit to.
     */
    val showSheetFrame = mutableStateOf(false)
}
