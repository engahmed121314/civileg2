// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.civileg.app.domain.entities.SteelWarehouseAnalysisResult
import com.civileg.app.domain.entities.SteelWarehouseInputs
import java.util.Locale
import kotlin.math.*

@Composable
fun ProfessionalWarehouseDrawing(
    inputs: SteelWarehouseInputs,
    result: SteelWarehouseAnalysisResult,
    viewMode: Int = 0, // 0: Front Elevation, 1: Plan View, 2: Side Elevation, 3: 3D
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── Responsive config ──────────────────────────────────────────
    val cfg = drawingDimensionsConfig()
    // ── Code-reference annotation ──────────────────────────────────

    Canvas(modifier = modifier.fillMaxWidth().fillMaxSize()) {
        val w = size.width
        val h = size.height

        // ── Combined section indicator ──────────────────────────
//         drawCombinedSectionLabel(cfg.headerHeight, w, listOf("Front", "Plan", "Side", "3D"), cfg, DrawingColorDefaults.AccentCyan)

        // ── Section separator & zone labels per view mode ───────
        val zoneLabel = when (viewMode) {
            0 -> "FRONT ELEVATION"
            1 -> "PLAN VIEW"
            2 -> "SIDE ELEVATION"
            3 -> "3D VOLUMETRIC"
            else -> "WAREHOUSE"
        }
        drawSectionSeparator(cfg.headerHeight + 2f, w, zoneLabel, cfg, DrawingColorDefaults.ExtensionGray, Color(0x55333333))
        drawZoneLabel(cfg.margin, cfg.headerHeight + cfg.margin, when(viewMode) { 0 -> "FRONT"; 1 -> "PLAN"; 2 -> "SIDE"; 3 -> "3D"; else -> "WH" }, cfg, Color.White, Color(0x55333333))

        when (viewMode) {
            0 -> drawWarehouseFront(inputs, result, cfg)
            1 -> drawWarehousePlan(inputs, result, cfg)
            2 -> drawWarehouseSide(inputs, result, cfg)
            3 -> drawWarehouse3D(inputs, result, cfg)
        }

        // ── Responsive title block ────────────────────────────────
        // Result summary strip and north arrow (no title block below them any more).
        drawSheetAnnotations(
            w - cfg.titleBlockWidth - cfg.margin,
            h - cfg.titleBlockHeight - cfg.margin,
            cfg,
            resultSummary
        )
        // The drawing title block is omitted here: its text overprinted its own small box, and the PDF carries its own title block.
    }
}

private fun fmtM(v: Double): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

/** Same bay count the calc engine uses (CalculatorEngine.designSteelWarehouse), so drawing and calc agree. */
private fun engineBays(inputs: SteelWarehouseInputs): Int = max(1, (inputs.length / max(inputs.baySpacing, 0.01)).roundToInt())

private fun ridgeOf(inputs: SteelWarehouseInputs): Double {
    val eave = max(inputs.eaveHeight, 1.0)
    return if (inputs.ridgeHeight > eave) inputs.ridgeHeight else eave + inputs.span * inputs.slope
}

/** Member legend stacked under the zone badge: one row per line, fixed row pitch, so rows cannot overprint. */
private fun DrawScope.drawLegend(rows: List<String>, cfg: DrawingDimensionsConfig) {
    val ts = cfg.annotationTextSmall
    var y = cfg.headerHeight + cfg.margin + ts * 4f
    rows.forEach {
        drawWarehouseText(it, cfg.margin, y, Color.White.copy(alpha = 0.85f), ts)
        y += ts * 1.4f
    }
}

private fun DrawScope.drawWarehouseFront(inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult, cfg: DrawingDimensionsConfig) {
    val w = size.width
    val h = size.height
    val pad = 60f
    val ts = cfg.annotationTextSmall

    val span = max(inputs.span, 1.0)
    val eaveH = max(inputs.eaveHeight, 1.0)
    val ridgeH = ridgeOf(inputs)
    val rafterLen = sqrt((span / 2.0).pow(2) + (ridgeH - eaveH).pow(2))

    val scale = min((w - 2 * pad) / span.toFloat(), (h - 2 * pad - ts * 6f) / ridgeH.toFloat())
    val drawSpan = span.toFloat() * scale
    val drawEave = eaveH.toFloat() * scale
    val drawRidge = ridgeH.toFloat() * scale

    val x1 = (w - drawSpan) / 2f
    val x2 = x1 + drawSpan
    val xMid = (x1 + x2) / 2f
    val yBase = h - pad - ts * 2f
    val yEave = yBase - drawEave
    val yRidge = yBase - drawRidge

    drawLine(Color.Gray, Offset(0f, yBase), Offset(w, yBase), 2f)
    drawPath(Path().apply {
        moveTo(x1, yBase); lineTo(x1, yEave); lineTo(xMid, yRidge); lineTo(x2, yEave); lineTo(x2, yBase)
    }, Color.White, style = Stroke(3f))

    // Mezzanine level: drawn at the input mezzanine height (not half the eave height). Not designed by the engine, so no section label.
    if (inputs.numberOfStories == 2 && inputs.mezzanineHeight > 0.0 && inputs.mezzanineHeight < eaveH) {
        val yFloor = yBase - inputs.mezzanineHeight.toFloat() * scale
        drawLine(Color.Green, Offset(x1, yFloor), Offset(x2, yFloor), 3f)
        drawWarehouseText("Mezzanine level +${fmtM(inputs.mezzanineHeight)} m", xMid, yFloor - ts * 0.4f, Color.Green.copy(alpha = 0.9f), ts, center = true)
    }

    // Purlins: positions from the purlin spacing input, measured along the slope from the eave (same spacing the engine uses for the count).
    val sp = inputs.purlinSpacing.takeIf { it > 0 } ?: 1.5
    if (inputs.usePurlins) {
        var d = 0.0
        while (d <= rafterLen + 1e-9) {
            val f = (d / rafterLen).toFloat()
            val xl = x1 + (xMid - x1) * f
            val yl = yEave + (yRidge - yEave) * f
            val xr = x2 - (x2 - xMid) * f
            drawCircle(Color.Gray, 3.5f, Offset(xl, yl))
            drawCircle(Color.Gray, 3.5f, Offset(xr, yl))
            d += sp
        }
    }

    // Supports: neutral symbol only. Base plate size and bolts are not designed by the engine, so none are drawn or labelled.
    drawRect(Color.Gray, Offset(x1 - 12f, yBase), Size(24f, 4f))
    drawRect(Color.Gray, Offset(x2 - 12f, yBase), Size(24f, 4f))

    // Dimensions, each in its own free band: span below the ground line, eave left, ridge right.
    drawWarehouseText("${fmtM(span)} m", xMid, yBase + ts * 2.2f, Color.Cyan, ts * 1.2f, center = true)
    drawWarehouseText("${fmtM(eaveH)} m", x1 - 14f, yEave + drawEave / 2, Color.Cyan, ts * 1.1f, center = true, rotation = -90f)
    drawWarehouseText("${fmtM(ridgeH)} m", x2 + 20f, yRidge + drawRidge / 2, Color.Cyan, ts * 1.1f, center = true, rotation = -90f)

    val rows = mutableListOf(
        "Column: ${result.mainFrame.columnSection?.sectionName ?: "not designed"}",
        "Rafter: ${result.mainFrame.rafterSection.sectionName}"
    )
    if (inputs.usePurlins) rows += "Purlin: ${result.secondaryMembers.purlinSection?.sectionName ?: "not designed"} @ ${fmtM(sp)} m along slope"
    drawLegend(rows, cfg)
}

private fun DrawScope.drawWarehousePlan(inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult, cfg: DrawingDimensionsConfig) {
    val w = size.width
    val h = size.height
    val pad = 60f
    val ts = cfg.annotationTextSmall

    val length = max(inputs.length, 1.0)
    val span = max(inputs.span, 1.0)
    val numBays = engineBays(inputs)

    val scale = min((w - 2 * pad) / length.toFloat(), (h - 2 * pad - ts * 6f) / span.toFloat())
    val drawL = length.toFloat() * scale
    val drawS = span.toFloat() * scale
    val xStart = (w - drawL) / 2f
    val yStart = (h - drawS) / 2f + ts * 2f

    drawRect(Color.Gray.copy(alpha = 0.3f), Offset(xStart, yStart), Size(drawL, drawS))
    drawRect(Color.White, Offset(xStart, yStart), Size(drawL, drawS), style = Stroke(2f))

    // Frame lines: numBays + 1 frames, as in the engine; bay width = length / numBays.
    for (i in 0..numBays) {
        val x = xStart + drawL * i / numBays
        drawLine(Color.White.copy(alpha = 0.6f), Offset(x, yStart), Offset(x, yStart + drawS), 1.5f)
        drawRect(Color.White, Offset(x - 3f, yStart - 3f), Size(6f, 6f))
        drawRect(Color.White, Offset(x - 3f, yStart + drawS - 3f), Size(6f, 6f))
    }

    // Purlin lines along the length, at the spacing input measured along the slope, mirrored about the ridge.
    if (inputs.usePurlins) {
        val ridgeH = ridgeOf(inputs)
        val eaveH = max(inputs.eaveHeight, 1.0)
        val rafterLen = sqrt((span / 2.0).pow(2) + (ridgeH - eaveH).pow(2))
        val sp = inputs.purlinSpacing.takeIf { it > 0 } ?: 1.5
        var d = sp
        while (d < rafterLen - 1e-9) {
            val runM = d * (span / 2.0) / rafterLen
            val off = runM.toFloat() * scale
            drawLine(Color.Gray, Offset(xStart, yStart + off), Offset(xStart + drawL, yStart + off), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            drawLine(Color.Gray, Offset(xStart, yStart + drawS - off), Offset(xStart + drawL, yStart + drawS - off), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            d += sp
        }
        drawLine(Color.Gray, Offset(xStart, yStart + drawS / 2), Offset(xStart + drawL, yStart + drawS / 2), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
    }

    drawWarehouseText("${fmtM(length)} m (${numBays} bays x ${fmtM(length / numBays)} m)", xStart + drawL / 2, yStart + drawS + ts * 2.2f, Color.Cyan, ts * 1.1f, center = true)
    drawWarehouseText("${fmtM(span)} m", xStart - 14f, yStart + drawS / 2, Color.Cyan, ts * 1.1f, center = true, rotation = -90f)
}

private fun DrawScope.drawWarehouseSide(inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult, cfg: DrawingDimensionsConfig) {
    val w = size.width
    val h = size.height
    val pad = 60f
    val ts = cfg.annotationTextSmall

    val length = max(inputs.length, 1.0)
    val eaveH = max(inputs.eaveHeight, 1.0)
    val numBays = engineBays(inputs)

    val scale = min((w - 2 * pad) / length.toFloat(), (h - 2 * pad - ts * 6f) / eaveH.toFloat())
    val drawL = length.toFloat() * scale
    val drawE = eaveH.toFloat() * scale
    val drawB = drawL / numBays

    val xStart = (w - drawL) / 2f
    val yBase = h - pad - ts * 2f
    val yEave = yBase - drawE

    drawLine(Color.Gray, Offset(0f, yBase), Offset(w, yBase), 2f)
    for (i in 0..numBays) {
        val x = xStart + i * drawB
        drawLine(Color.White, Offset(x, yBase), Offset(x, yEave), 2f)
    }
    drawLine(Color.White, Offset(xStart, yEave), Offset(xStart + drawL, yEave), 3f)

    // X-bracing only in the bays the calc engine braced (1-based), and only when bracing is on and issued.
    val br = result.bracing
    if (inputs.useBracing && br != null && br.issued) {
        br.bracedBays.forEach { bayNo ->
            if (bayNo in 1..numBays) {
                val x1 = xStart + (bayNo - 1) * drawB
                val x2 = x1 + drawB
                drawLine(Color.Yellow.copy(alpha = 0.7f), Offset(x1, yBase), Offset(x2, yEave), 1.5f)
                drawLine(Color.Yellow.copy(alpha = 0.7f), Offset(x2, yBase), Offset(x1, yEave), 1.5f)
            }
        }
    }

    drawWarehouseText("${fmtM(length)} m (${numBays} bays x ${fmtM(length / numBays)} m)", xStart + drawL / 2, yBase + ts * 2.2f, Color.Cyan, ts * 1.1f, center = true)
    drawWarehouseText("${fmtM(eaveH)} m", xStart - 14f, yEave + drawE / 2, Color.Cyan, ts * 1.1f, center = true, rotation = -90f)

    val rows = mutableListOf("Column: ${result.mainFrame.columnSection?.sectionName ?: "not designed"}")
    if (inputs.useBracing && br != null && br.issued) rows += "X-bracing: ${br.sectionName}, bays ${br.bracedBays.joinToString(",")}"
    drawLegend(rows, cfg)
}

private fun DrawScope.drawWarehouse3D(inputs: SteelWarehouseInputs, result: SteelWarehouseAnalysisResult, cfg: DrawingDimensionsConfig) {
    val w = size.width
    val h = size.height

    val centerX = w / 2
    val centerY = h / 2 + 80f
    val eaveH = max(inputs.eaveHeight, 1.0)
    val ridgeH = ridgeOf(inputs)
    val scale = min(w / inputs.span.toFloat(), h / ridgeH.toFloat()) * 0.45f

    val s = inputs.span.toFloat() * scale
    val eh = eaveH.toFloat() * scale
    val rh = ridgeH.toFloat() * scale
    val l = inputs.length.toFloat() * scale * 0.35f

    val ang = Math.toRadians(25.0)
    val dx = (cos(ang) * s).toFloat()
    val dy = (sin(ang) * s).toFloat()
    val dzx = (cos(ang) * l).toFloat()
    val dzy = (sin(ang) * l).toFloat()

    val p1 = Offset(centerX - dx/2, centerY + dy/2)
    val p2 = Offset(centerX + dx/2, centerY - dy/2)
    val p3 = Offset(p1.x, p1.y - eh)
    val p4 = Offset(p2.x, p2.y - eh)
    val p5 = Offset(centerX, (p3.y + p4.y)/2 - (rh - eh))

    val b1 = Offset(p1.x - dzx, p1.y - dzy)
    val b2 = Offset(p2.x - dzx, p2.y - dzy)
    val b3 = Offset(p3.x - dzx, p3.y - dzy)
    val b4 = Offset(p4.x - dzx, p4.y - dzy)
    val b5 = Offset(p5.x - dzx, p5.y - dzy)

    val colorWall = Color(0xFF1A237E).copy(alpha = 0.4f)
    val colorRoof = Color(0xFF3F51B5).copy(alpha = 0.5f)
    val colorFrame = Color.White

    drawPath(Path().apply {
        moveTo(b1.x, b1.y); lineTo(b2.x, b2.y)
        lineTo(b4.x, b4.y); lineTo(b5.x, b5.y)
        lineTo(b3.x, b3.y); close()
    }, colorWall)
    drawPath(Path().apply {
        moveTo(p1.x, p1.y); lineTo(b1.x, b1.y)
        lineTo(b3.x, b3.y); lineTo(p3.x, p3.y); close()
    }, colorWall.copy(alpha = 0.6f))
    drawPath(Path().apply {
        moveTo(p2.x, p2.y); lineTo(b2.x, b2.y)
        lineTo(b4.x, b4.y); lineTo(p4.x, p4.y); close()
    }, colorWall.copy(alpha = 0.3f))

    // Mezzanine at the input mezzanine height.
    if (inputs.numberOfStories == 2 && inputs.mezzanineHeight > 0.0 && inputs.mezzanineHeight < eaveH) {
        val mz = inputs.mezzanineHeight.toFloat() * scale
        val f3 = Offset(p1.x, p1.y - mz)
        val f4 = Offset(p2.x, p2.y - mz)
        val fb3 = Offset(b1.x, b1.y - mz)
        val fb4 = Offset(b2.x, b2.y - mz)
        drawPath(Path().apply {
            moveTo(f3.x, f3.y); lineTo(f4.x, f4.y)
            lineTo(fb4.x, fb4.y); lineTo(fb3.x, fb3.y); close()
        }, Color.Green.copy(alpha = 0.3f))
        drawLine(Color.Green, f3, f4, 4f)
    }

    drawPath(Path().apply {
        moveTo(p3.x, p3.y); lineTo(b3.x, b3.y)
        lineTo(b5.x, b5.y); lineTo(p5.x, p5.y); close()
    }, colorRoof)
    drawPath(Path().apply {
        moveTo(p4.x, p4.y); lineTo(b4.x, b4.y)
        lineTo(b5.x, b5.y); lineTo(p5.x, p5.y); close()
    }, colorRoof.copy(alpha = 0.7f))

    fun drawSolidFrame(bl: Offset, br: Offset, el: Offset, er: Offset, rd: Offset) {
        drawLine(colorFrame, bl, el, 6f)
        drawLine(colorFrame, br, er, 6f)
        drawLine(colorFrame, el, rd, 5f)
        drawLine(colorFrame, er, rd, 5f)
    }
    drawSolidFrame(b1, b2, b3, b4, b5)
    drawSolidFrame(p1, p2, p3, p4, p5)

    // The 3D view is schematic (length is foreshortened); it shows no bracing or base plate detail because those are not drawn from the calc here.
    drawWarehouseText("Steel: ${String.format(Locale.US, "%.1f", result.totalWeight)} t (designed members only)", 20f, h - 30f, Color.Cyan, cfg.annotationTextSmall * 1.2f)
}

private fun DrawScope.drawWarehouseText(
    text: String, x: Float, y: Float, color: Color, sizePx: Float,
    center: Boolean = false, bold: Boolean = false, rotation: Float = 0f
) {
    val paint = Paint().apply {
        this.color = color.toArgb()
        this.textSize = sizePx
        this.isFakeBoldText = bold
        this.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        this.isAntiAlias = true
    }
    if (rotation != 0f) {
        drawContext.canvas.nativeCanvas.save()
        drawContext.canvas.nativeCanvas.rotate(rotation, x, y)
        drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
        drawContext.canvas.nativeCanvas.restore()
    } else {
        drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
    }
}
