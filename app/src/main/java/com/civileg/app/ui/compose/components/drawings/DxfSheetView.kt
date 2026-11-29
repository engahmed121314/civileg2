package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
 * The sheet is fitted to the card, with pinch zoom and drag.
 */
internal class DxfSheetEntity(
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
    val closed: Boolean = false
)

internal fun parseDxfSheet(dxf: String): List<DxfSheetEntity> {
    val lines = dxf.split('\n').map { it.trimEnd('\r') }
    val out = ArrayList<DxfSheetEntity>()
    var inEntities = false
    var type = ""
    var data = ArrayList<Pair<Int, String>>()
    fun flush() {
        if (type.isEmpty()) return
        val layer = data.firstOrNull { it.first == 8 }?.second?.trim() ?: "0"
        fun num(code: Int) = data.firstOrNull { it.first == code }?.second?.trim()?.toDoubleOrNull() ?: 0.0
        when (type) {
            "LINE" -> out.add(DxfSheetEntity('L', doubleArrayOf(num(10), num(11)), doubleArrayOf(num(20), num(21)), layer = layer))
            "LWPOLYLINE" -> {
                val xs = data.filter { it.first == 10 }.mapNotNull { it.second.trim().toDoubleOrNull() }
                val ys = data.filter { it.first == 20 }.mapNotNull { it.second.trim().toDoubleOrNull() }
                val n = min(xs.size, ys.size)
                if (n >= 2) {
                    val flags = data.firstOrNull { it.first == 70 }?.second?.trim()?.toIntOrNull() ?: 0
                    out.add(DxfSheetEntity('L', xs.take(n).toDoubleArray(), ys.take(n).toDoubleArray(), layer = layer, closed = (flags and 1) == 1))
                }
            }
            "CIRCLE" -> out.add(DxfSheetEntity('C', doubleArrayOf(num(10)), doubleArrayOf(num(20)), r = num(40), layer = layer))
            "ARC" -> out.add(DxfSheetEntity('A', doubleArrayOf(num(10)), doubleArrayOf(num(20)), r = num(40), a0 = num(50), a1 = num(51), layer = layer))
            "TEXT", "MTEXT" -> {
                val t = data.firstOrNull { it.first == 1 }?.second ?: ""
                if (t.isNotBlank()) {
                    val clean = t.replace("%%c", "\u00D8").replace("%%C", "\u00D8").replace("%%d", "\u00B0").replace("%%p", "\u00B1")
                        .replace("\\P", " ")
                        .let { u -> Regex("\\\\U\\+([0-9A-Fa-f]{4})").replace(u) { m -> m.groupValues[1].toInt(16).toChar().toString() } }
                    out.add(DxfSheetEntity('T', doubleArrayOf(num(10)), doubleArrayOf(num(20)), text = clean, height = num(40), rotation = num(50), layer = layer))
                }
            }
        }
    }
    var i = 0
    while (i + 1 < lines.size) {
        val code = lines[i].trim().toIntOrNull()
        val value = lines[i + 1]
        i += 2
        if (code == null) continue
        if (code == 0) {
            if (inEntities) flush()
            type = value.trim()
            data = ArrayList()
            if (type == "ENDSEC") { inEntities = false; type = "" }
        } else if (code == 2 && value.trim() == "ENTITIES" && !inEntities && type == "SECTION") {
            inEntities = true; type = ""
        } else if (type.isNotEmpty()) {
            data.add(code to value)
        }
    }
    return out
}

private fun layerColor(layer: String): Color = when {
    layer.contains("REBAR_BOTTOM") -> Color(0xFFFF5A5A)
    layer.contains("REBAR_TOP") -> Color(0xFF5AA0FF)
    layer.contains("STIRRUP") -> Color(0xFFC878FF)
    layer.contains("DISTRIBUTION") -> Color(0xFF50DC50)
    layer.contains("DIM") -> Color(0xFF50C8FF)
    layer == "TEXT" -> Color(0xFFFFF08C)
    layer.contains("SLAB") -> Color(0xFFE6E6E6)
    else -> Color(0xFF9AA6B2)
}

@Composable
fun DxfSheetView(drawing: DxfDrawable, modifier: Modifier = Modifier.fillMaxSize()) {
    val entities = remember(drawing) {
        runCatching { parseDxfSheet(DxfExporter().renderToString(drawing)) }.getOrDefault(emptyList())
    }
    val zoom = 1f
    val pan = Offset.Zero
    val bounds = remember(entities) {
        var x0 = Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (e in entities) {
            for (k in e.xs.indices) {
                x0 = min(x0, e.xs[k] - e.r); x1 = max(x1, e.xs[k] + e.r)
                y0 = min(y0, e.ys[k] - e.r); y1 = max(y1, e.ys[k] + e.r)
            }
            if (e.kind == 'T') {
                // Text runs to the right of its anchor: include its width so long note lines are not cut off.
                x1 = max(x1, e.xs[0] + e.text.length * e.height * 0.62)
                y1 = max(y1, e.ys[0] + e.height)
            }
        }
        doubleArrayOf(x0, y0, x1, y1)
    }
    val aspect = if (bounds[2] > bounds[0] && bounds[3] > bounds[1]) ((bounds[2] - bounds[0]) / (bounds[3] - bounds[1])).toFloat().coerceIn(0.3f, 4f) else 1.4f
    // No drag or pinch handler: a one-finger drag over the sheet must keep scrolling the page.
    // The sheet is an English drawing: lay it out left to right even inside the Arabic (RTL) screens, so it opens at its left edge.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
    ) {
    Canvas(
        modifier = Modifier.width(1000.dp).aspectRatio(aspect)
    ) {
        if (entities.isEmpty() || bounds[2] <= bounds[0] || bounds[3] <= bounds[1]) return@Canvas
        val w = bounds[2] - bounds[0]
        val h = bounds[3] - bounds[1]
        val pad = 12f
        val fit = min((size.width - 2 * pad) / w.toFloat(), (size.height - 2 * pad) / h.toFloat())
        val sc = fit * zoom
        val ox = (size.width - w.toFloat() * sc) / 2f + pan.x
        val oy = (size.height - h.toFloat() * sc) / 2f + pan.y
        fun px(x: Double) = ox + ((x - bounds[0]).toFloat()) * sc
        fun py(y: Double) = size.height - oy - ((y - bounds[1]).toFloat()) * sc
        val paint = android.graphics.Paint().apply { isAntiAlias = true; typeface = android.graphics.Typeface.MONOSPACE }
        for (e in entities) {
            val color = layerColor(e.layer)
            when (e.kind) {
                'L' -> {
                    val path = androidx.compose.ui.graphics.Path()
                    for (k in e.xs.indices) {
                        if (k == 0) path.moveTo(px(e.xs[k]), py(e.ys[k])) else path.lineTo(px(e.xs[k]), py(e.ys[k]))
                    }
                    if (e.closed) path.close()
                    drawPath(path, color, style = Stroke(width = 1.4f))
                }
                'C' -> drawCircle(color, radius = max(1.2f, (e.r * sc).toFloat()), center = Offset(px(e.xs[0]), py(e.ys[0])), style = Stroke(width = 1.4f))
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
                    drawPath(path, color, style = Stroke(width = 1.4f))
                }
                'T' -> {
                    val textPx = max(7f, (e.height * sc * 1.2).toFloat())
                    paint.color = color.toArgb()
                    paint.textSize = textPx
                    val nc = drawContext.canvas.nativeCanvas
                    nc.save()
                    nc.rotate(-e.rotation.toFloat(), px(e.xs[0]), py(e.ys[0]))
                    nc.drawText(e.text, px(e.xs[0]), py(e.ys[0]), paint)
                    nc.restore()
                }
            }
        }
    }
    }
    }
}
