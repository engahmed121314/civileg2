package com.civileg.app.ui.compose.components.drawings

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
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.*

/**
 * Professional Footing Engineering Drawing
 * Renders plan view, section view, punching shear perimeter,
 * soil pressure diagram, and reinforcement table.
 * Supports: Isolated, Combined, Raft
 *
 * Uses shared [DrawingColors] and DrawingUtils extensions.
 */
@Composable
fun ProfessionalFootingDrawing(
    footingType: String,
    footingLengthX: Double,
    footingLengthY: Double,
    footingThickness: Double,
    columnWidth: Double,
    columnDepth: Double,
    rebarXDia: Double,
    rebarXCount: Int,
    rebarYDia: Double,
    rebarYCount: Int,
    cover: Double,
    rebarXSpacingMm: Double? = null,
    rebarYSpacingMm: Double? = null,
    col1X: Double = 0.0,
    col2X: Double = 0.0,
    soilPressureMax: Double = 0.0,
    soilPressureMin: Double = 0.0,
    /** Column dowels, ties and height. Null or a 0 field means "not defined": nothing is drawn for it and NOT DEFINED is printed. */
    column: com.civileg.app.utils.ColumnStarterData? = null,
    /** Steel yield (MPa) for the dowel lap; 0 = lap not defined. */
    fyMpa: Double = 0.0,
    /** The form's excavation depth, working space and blinding thickness, in metres. 0 = not entered, and the
     *  panel prints NOT DEFINED rather than a plausible default. */
    excavationDepthM: Double = 0.0,
    workingSpaceM: Double = 0.0,
    blindingThicknessM: Double = 0.0,
    /** Compression bond length of the dowels, mm, and the clause that governs it. Null = no length was formed
     *  (the code has no compression equation, or the dowel is undefined), and the panel says so. */
    dowelLengthMm: Double? = null,
    dowelClause: String? = null,
    /** Tension lap of the column bars onto the dowels, mm, and the clause item that produced it. Always passed as a
     *  pair: a lap length on a sheet without the clause it came from is the same defect as NOT DEFINED was. */
    lapLengthMm: Double? = null,
    lapClause: String? = null,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    InputGuard.positive("footingLengthX", footingLengthX)
    InputGuard.positive("footingLengthY", footingLengthY)
    InputGuard.positive("footingThickness", footingThickness)
    InputGuard.positive("columnWidth", columnWidth)
    InputGuard.positive("columnDepth", columnDepth)
    InputGuard.positive("cover", cover)

    // ── Responsive config ──────────────────────────────────────────────────
    val cfg = drawingDimensionsConfig()

    // ── Code-reference annotation ──────────────────────────────────────────
    val codeLabel = foundationCodeTitle(designCode)  // the code family the foundation engines cite on their steps
    val codeStatus = foundationCodeStatus(designCode)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxSize()
    ) {
        val w = size.width
        val h = size.height

        // ── Safety checks ─────────────────────────────────────────
        val safeLX = footingLengthX.coerceAtLeast(0.5)
        val safeLY = footingLengthY.coerceAtLeast(0.5)
        val safeThick = footingThickness.coerceAtLeast(200.0)
        val safeColW = columnWidth.coerceAtLeast(50.0)
        val safeColD = columnDepth.coerceAtLeast(50.0)

        // Normalize units: drawing logic expects mm
        val lxMm = if (safeLX < 50.0) safeLX * 1000.0 else safeLX
        val lyMm = if (safeLY < 50.0) safeLY * 1000.0 else safeLY
        val thickMm = if (safeThick < 50.0) safeThick * 1000.0 else safeThick

        // ── Color Palette (delegates to shared DrawingColors) ─────
        val C = DrawingColorDefaults
        val concreteFill = Color(0xFF3D3D3D)
        val concreteStroke = Color(0xFF6B6B6B)
        val footingBorder = Color(0xFF8A8A8A)
        val barXColor = C.RebarBlue
        val barYColor = C.TopRebarBlue
        val dimColor = C.ExtensionGray
        val textColor = C.DimensionWhite
        val headerBg = Color(0x55333333)
        val columnFill = Color(0xFF555555)
        val columnStroke = Color(0xFF333333)
        val soilColor = C.SoilBrown
        val soilHatchColor = C.SoilBrown.copy(alpha = 0.7f)
        val shearPerimColor = C.WarningOrange
        val pressureColor = C.UnsafeRed
        val critSectionColor = C.SafeGreen
        val tableHeaderBg = Color(0x55333333)

        // ── Layout zones (proportional, viewMode-aware, responsive) ──────
        val margin = cfg.margin
        val hasPressure = footingType == "Combined" || footingType == "Raft"

        // The sheet's bands are the shared config's plan/section/table fractions less the strip the three
        // detail panels take (0.30 + 0.22 + 0.16 + 0.15 strip against the config's 0.35 + 0.28 + 0.22), so the
        // strip fits without pushing the table off the sheet. The single-view chips keep the config values.
        val planH = when (viewMode) {
            1 -> h * 0.82f
            0 -> h * 0.30f
            else -> h * 0.10f
        }
        val sectionH = when (viewMode) {
            2 -> h * 0.50f
            0 -> h * 0.22f
            else -> h * 0.10f
        }
        val pressureH = if (hasPressure) when (viewMode) {
            2 -> h * 0.18f
            0 -> h * 0.08f
            else -> 0f
        } else 0f
        val tableH = when (viewMode) {
            3 -> h * 0.88f
            0 -> h * 0.16f
            else -> h * 0.10f
        }

        // Footing sheet: the shared config uses fixed pixel heights (header 40, table rows 22) while text scales with density,
        // so on a dense screen text overran its bands. Heights here follow the text size instead.
        val hdrH = maxOf(cfg.headerHeight, cfg.headerTextSize * 2.0f)
        val dimOff = maxOf(cfg.dimOffset, cfg.dimTextSize * 2.4f)
        val zoneLabelY = hdrH + cfg.annotationTextSmall * 1.2f
        val planTop = maxOf(h * 0.05f, zoneLabelY + cfg.sectionLabelTextSize * 2.2f + dimOff)
        val planBottom = planTop + planH
        val secTop = planBottom + h * 0.02f
        val secBottom = secTop + sectionH
        val pressureTop = secBottom + h * 0.01f
        val pressureBottom = pressureTop + pressureH
        var tblTop = if (hasPressure && viewMode == 0) pressureBottom + h * 0.02f
                     else secBottom + h * 0.02f

        // The detail strip sits between the views and the table on the sheet, and the table moves down by it.
        val stripH = if (viewMode == 0) h * 0.15f else 0f
        val stripTop = tblTop + h * 0.01f
        if (viewMode == 0) tblTop = stripTop + stripH + h * 0.01f

        val planLeft = margin + 50f
        val planRight = w - margin
        val planW = planRight - planLeft
        val planDrawH = planBottom - planTop

        // ══════════════════════════════════════════════════════════
        // HEADER
        // ══════════════════════════════════════════════════════════
        drawRect(color = headerBg, topLeft = Offset(0f, 0f), size = Size(w, hdrH))
        drawTextAnnotated(
            "FOOTING DETAIL — ${footingType.uppercase()}",
            w / 2f, hdrH * 0.66f, textColor, cfg.headerTextSize, center = true, bold = true
        )

        // ── Responsive section separators & zone labels ───────
        if (viewMode == 0) {
            // (combined bracket label and separator pills removed: they overprinted the zone headings)
            drawSectionSeparator(zoneLabelY + cfg.sectionLabelTextSize * 1.8f, w, "", cfg)
        } else if (viewMode == 1) {
            drawZoneLabel(margin, planTop + 4f, "PLAN", cfg)
        } else if (viewMode == 2) {
            drawZoneLabel(margin, secTop + 4f, "SECTION", cfg)
        } else if (viewMode == 3) {
            drawZoneLabel(margin, tblTop + 4f, "TABLE", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  PLAN VIEW
        // ══════════════════════════════════════════════════════════
        // Scaling (used by both plan and section views)
        val scaleX = planW / lxMm.toFloat()
        val scaleY = planDrawH / lyMm.toFloat()
        val scale = min(scaleX, scaleY) * 0.92f
        val drawLX = lxMm.toFloat() * scale
        val drawLY = lyMm.toFloat() * scale

        if (viewMode == 0 || viewMode == 1) {
        val fLeft = planLeft + (planW - drawLX) / 2f
        val fTop = planTop + (planDrawH - drawLY) / 2f
        val fRight = fLeft + drawLX
        val fBottom = fTop + drawLY
        val fCenterX = fLeft + drawLX / 2f
        val fCenterY = fTop + drawLY / 2f

        // Footing body
        drawRect(
            color = concreteFill,
            topLeft = Offset(fLeft, fTop),
            size = Size(drawLX, drawLY)
        )

        // Concrete hatching via DrawingUtils
        drawHatchPattern(
            fLeft, fTop, drawLX, drawLY,
            spacing = 16f, angleDeg = 45f,
            color = Color(0x55AAAAAA)
        )

        // ── Bottom reinforcement X-direction (blue lines, horizontal along X) ──
        if (rebarXCount > 1) {
            val barAreaTop = fTop + (cover * scale).toFloat()
            val barAreaBottom = fBottom - (cover * scale).toFloat()
            val step = (barAreaBottom - barAreaTop) / (rebarXCount - 1)
            for (i in 0 until rebarXCount) {
                val by = barAreaTop + i * step
                drawLine(
                    barXColor,
                    Offset(fLeft + (cover * scale).toFloat(), by),
                    Offset(fRight - (cover * scale).toFloat(), by),
                    strokeWidth = cfg.strokeRebar
                )
            }
        }
        // Bar mark for X
        drawTextAnnotated("\u2460", fLeft - 16f, fBottom + 14f, barXColor, cfg.annotationTextSmall, bold = true)

        // ── Bottom reinforcement Y-direction (lighter, vertical along Y) ─
        if (rebarYCount > 1) {
            val barAreaLeft = fLeft + (cover * scale).toFloat()
            val barAreaRight = fRight - (cover * scale).toFloat()
            val step = (barAreaRight - barAreaLeft) / (rebarYCount - 1)
            for (i in 0 until rebarYCount) {
                val bx = barAreaLeft + i * step
                drawLine(
                    barYColor,
                    Offset(bx, fTop + (cover * scale).toFloat()),
                    Offset(bx, fBottom - (cover * scale).toFloat()),
                    strokeWidth = 1.0f
                )
            }
        }
        // Bar mark for Y
        drawTextAnnotated("\u2461", fRight + 16f, fCenterY + 3f, barYColor, cfg.annotationTextSmall, bold = true)

        // ── Column(s) ─────────────────────────────────────────────
        val colDrawW = (safeColW * scale).toFloat()
        val colDrawD = (safeColD * scale).toFloat()

        when (footingType) {
            "Isolated" -> {
                val cL = fCenterX - colDrawW / 2f
                val cT = fCenterY - colDrawD / 2f
                drawRect(color = columnFill, topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD))
                drawRect(
                    color = columnStroke,
                    topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD),
                    style = Stroke(width = 1.5f)
                )
                // Column cross hatching
                drawHatchPattern(cL, cT, colDrawW, colDrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
                // Column ties and bars inside the outline (only when the column data defines them)
                val cdP = column ?: com.civileg.app.utils.ColumnStarterData()
                val coverPxP = (cover * scale).toFloat()
                if (cdP.tiesDefined) {
                    drawRect(
                        color = C.StirrupPurple,
                        topLeft = Offset(cL + coverPxP, cT + coverPxP),
                        size = Size((colDrawW - 2f * coverPxP).coerceAtLeast(1f), (colDrawD - 2f * coverPxP).coerceAtLeast(1f)),
                        style = Stroke(width = cfg.strokeDefault)
                    )
                }
                if (cdP.dowelsDefined) {
                    val insetP = ((cover + (if (cdP.tiesDefined) cdP.tieDiaMm else 0.0) + cdP.barDiaMm / 2.0) * scale).toFloat()
                    val posP = com.civileg.app.utils.ElementDxfDrawings.columnBarPositions(
                        cdP.barCount, (cL + insetP).toDouble(), (cT + insetP).toDouble(),
                        (cL + colDrawW - insetP).toDouble(), (cT + colDrawD - insetP).toDouble()
                    )
                    if (posP != null && colDrawW > 2f * insetP && colDrawD > 2f * insetP) {
                        for ((px, py) in posP) {
                            drawCircle(color = C.AccentCyan, radius = ((cdP.barDiaMm / 2.0) * scale).toFloat().coerceAtLeast(2.5f), center = Offset(px.toFloat(), py.toFloat()))
                        }
                    }
                }

                // ── Punching shear perimeter ───────────────────────
                val d = safeThick - cover
                val dPx = (d * scale).toFloat().coerceAtLeast(1f)
                val boOffset = dPx / 2f
                val psLeft = cL - boOffset
                val psTop = cT - boOffset
                val psWidth = colDrawW + dPx
                val psHeight = colDrawD + dPx
                drawRect(
                    color = shearPerimColor,
                    topLeft = Offset(psLeft, psTop),
                    size = Size(psWidth, psHeight),
                    style = Stroke(width = 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 3f)))
                )
                // Bo label
                drawTextAnnotated("Bo", cL + colDrawW / 2f, psTop - 4f, shearPerimColor, 8f * density)
                // Vc arrows
                val arrowLen = 10f
                val arrowPositions = listOf(
                    Offset(psLeft + 4f, psTop - 2f),
                    Offset(psLeft + psWidth - 4f, psTop - 2f),
                    Offset(psLeft + 4f, psTop + psHeight + 2f),
                    Offset(psLeft + psWidth - 4f, psTop + psHeight + 2f)
                )
                arrowPositions.forEach { pos ->
                    val dirY = if (pos.y < fCenterY) -1f else 1f
                    drawLine(
                        shearPerimColor,
                        Offset(pos.x, pos.y),
                        Offset(pos.x, pos.y + dirY * arrowLen),
                        strokeWidth = 1f
                    )
                    // Arrow head
                    val headY = pos.y + dirY * arrowLen
                    drawLine(shearPerimColor, Offset(pos.x, headY), Offset(pos.x - 2f, headY - dirY * 3f), strokeWidth = 1f)
                    drawLine(shearPerimColor, Offset(pos.x, headY), Offset(pos.x + 2f, headY - dirY * 3f), strokeWidth = 1f)
                }
            }
            "Combined" -> {
                // Two columns
                val c1xNorm = if (safeLX > 0) (col1X / safeLX).toFloat() else 0.3f
                val c2xNorm = if (safeLX > 0) (col2X / safeLX).toFloat() else 0.7f
                val c1L = fLeft + c1xNorm * drawLX - colDrawW / 2f
                val c2L = fLeft + c2xNorm * drawLX - colDrawW / 2f
                for (cL in listOf(c1L, c2L)) {
                    val cT = fCenterY - colDrawD / 2f
                    drawRect(color = columnFill, topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD))
                    drawRect(
                        color = columnStroke,
                        topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD),
                        style = Stroke(width = 1.5f)
                    )
                    drawHatchPattern(cL, cT, colDrawW, colDrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
                }
            }
            "Raft" -> {
                // Multiple columns in a grid
                val colsX = 3
                val colsY = 2
                for (ci in 0 until colsX) {
                    for (cj in 0 until colsY) {
                        val cx = fLeft + drawLX * (ci + 1) / (colsX + 1) - colDrawW / 2f
                        val cy = fTop + drawLY * (cj + 1) / (colsY + 1) - colDrawD / 2f
                        drawRect(color = columnFill, topLeft = Offset(cx, cy), size = Size(colDrawW, colDrawD))
                        drawRect(
                            color = columnStroke,
                            topLeft = Offset(cx, cy), size = Size(colDrawW, colDrawD),
                            style = Stroke(width = 1.2f)
                        )
                    }
                }
            }
            "Strip" -> {
                // Strip (continuous) footing: a row of columns along X.
                val columnsCount = 3
                for (ci in 0 until columnsCount) {
                    val cx = fLeft + drawLX * (ci + 1) / (columnsCount + 1) - colDrawW / 2f
                    val cT = fCenterY - colDrawD / 2f
                    drawRect(color = columnFill, topLeft = Offset(cx, cT), size = Size(colDrawW, colDrawD))
                    drawRect(
                        color = columnStroke,
                        topLeft = Offset(cx, cT), size = Size(colDrawW, colDrawD),
                        style = Stroke(width = 1.5f)
                    )
                    drawHatchPattern(cx, cT, colDrawW, colDrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
                }
                drawTextAnnotated(
                    "STRIP FOOTING — ${columnsCount} COLUMNS",
                    fCenterX, fBottom - 8f, textColor, cfg.annotationTextSmall, center = true
                )
            }
            "Pile Cap" -> {
                // Pile cap: single column over a cap supported on piles.
                val pileR = (min(drawLX, drawLY) * 0.06f).coerceAtLeast(4f)
                val insetX = drawLX * 0.18f
                val insetY = drawLY * 0.22f
                val pilePositions = listOf(
                    Offset(fLeft + insetX, fTop + insetY),
                    Offset(fRight - insetX, fTop + insetY),
                    Offset(fLeft + insetX, fBottom - insetY),
                    Offset(fRight - insetX, fBottom - insetY)
                )
                pilePositions.forEach { p ->
                    drawCircle(color = Color(0xFF2B2B2B), radius = pileR, center = p)
                    drawCircle(color = footingBorder, radius = pileR, center = p, style = Stroke(width = 1.5f))
                }
                drawTextAnnotated(
                    "PILES",
                    fCenterX, fBottom - 10f, textColor, cfg.annotationTextSmall, center = true
                )
                val cL = fCenterX - colDrawW / 2f
                val cT = fCenterY - colDrawD / 2f
                drawRect(color = columnFill, topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD))
                drawRect(
                    color = columnStroke,
                    topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD),
                    style = Stroke(width = 1.5f)
                )
                drawHatchPattern(cL, cT, colDrawW, colDrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
            }
            "Strap" -> {
                // Strap footing: two pads tied by a strap beam (boundary column case).
                val padW = (drawLX * 0.32f).coerceAtLeast(colDrawW * 1.6f).coerceAtMost(drawLX * 0.45f)
                listOf(fLeft, fRight - padW).forEach { px ->
                    drawRect(color = columnFill.copy(alpha = 0.35f), topLeft = Offset(px, fTop), size = Size(padW, drawLY))
                    drawRect(
                        color = footingBorder,
                        topLeft = Offset(px, fTop), size = Size(padW, drawLY),
                        style = Stroke(width = 1.5f)
                    )
                }
                // Strap beam band
                val beamH = (colDrawD * 0.8f).coerceAtMost(drawLY * 0.25f)
                drawRect(
                    color = columnFill.copy(alpha = 0.20f),
                    topLeft = Offset(fLeft + padW, fCenterY - beamH / 2f),
                    size = Size(drawLX - 2f * padW, beamH)
                )
                drawRect(
                    color = columnStroke,
                    topLeft = Offset(fLeft + padW, fCenterY - beamH / 2f),
                    size = Size(drawLX - 2f * padW, beamH),
                    style = Stroke(width = 1.2f)
                )
                drawTextAnnotated("STRAP BEAM", fCenterX, fCenterY + beamH, textColor, cfg.annotationTextSmall, center = true)
                // Columns sitting on each pad
                listOf(fLeft + padW / 2f, fRight - padW / 2f).forEach { cx ->
                    val cL = cx - colDrawW / 2f
                    val cT = fCenterY - colDrawD / 2f
                    drawRect(color = columnFill, topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD))
                    drawRect(
                        color = columnStroke,
                        topLeft = Offset(cL, cT), size = Size(colDrawW, colDrawD),
                        style = Stroke(width = 1.5f)
                    )
                }
            }
        }

        // Footing border
        drawRect(
            color = footingBorder,
            topLeft = Offset(fLeft, fTop),
            size = Size(drawLX, drawLY),
            style = Stroke(width = 3f)
        )

        // ── Dimension lines using DrawingUtils ────────────────────
        // Footing L × B
        drawHorizontalDimension(fLeft, fRight, fTop, "L=${lxMm.toInt()}", dimColor, cfg.dimTextSize, offset = -dimOff)
        drawVerticalDimension(fTop, fBottom, fLeft, "B=${lyMm.toInt()}", dimColor, cfg.dimTextSize, offset = -dimOff)

        // Column b × h (for isolated)
        if (footingType == "Isolated") {
            val cL = fCenterX - colDrawW / 2f
            val cT = fCenterY - colDrawD / 2f
            drawHorizontalDimension(cL, cL + colDrawW, fBottom, "b=${safeColW.toInt()}", C.ExtensionGray, cfg.valueLabelTextSize, offset = cfg.coverDimOffset)
            drawVerticalDimension(cT, cT + colDrawD, cL + colDrawW, "h=${safeColD.toInt()}", C.ExtensionGray, cfg.valueLabelTextSize, offset = cfg.coverDimOffset)
        }

        // Edge distances (isolated)
        if (footingType == "Isolated") {
            val cL = fCenterX - colDrawW / 2f
            val edgeLeft = ((cL - fLeft) / scale).coerceAtLeast(0f)
            val edgeRight = ((fRight - (cL + colDrawW)) / scale).coerceAtLeast(0f)
            drawTextAnnotated("e\u2081=${edgeLeft.toInt()}", fLeft + (cL - fLeft) / 2f, fBottom + 10f, C.ExtensionGray, 7f * density, center = true)
            drawTextAnnotated("e\u2082=${edgeRight.toInt()}", cL + colDrawW + (fRight - cL - colDrawW) / 2f, fBottom + 10f, C.ExtensionGray, 7f * density, center = true)
        }

        // Plan label
        drawTextAnnotated("PLAN", fLeft + 20f, fBottom + 22f, C.ExtensionGray, cfg.sectionLabelTextSize, bold = true)

        // Section cut line using DrawingUtils
        if (viewMode == 0) {
            drawSectionCutLine(
                x1 = fCenterX, y1 = fTop - 20f,
                x2 = fCenterX, y2 = fBottom + 6f,
                label = "A", color = C.SectionLine
            )
        }
        } // end plan view

        // ── Section separator: plan → section ─────────────────
        if (viewMode == 0) {
            drawSectionSeparator(secTop - h * 0.01f, w, "", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  SECTION VIEW
        // ══════════════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 2) {
        val secLeft = margin + 90f
        val secRight = w - margin

        drawTextAnnotated("SECTION A-A", secLeft - 50f, secTop + 4f, C.ExtensionGray, 9f * density, bold = true)

        val maxSecW = secRight - secLeft - 120f
        val secSpanPx = min(drawLX, maxSecW)
        val secScale = secSpanPx / lxMm.toFloat()
        val thickPx = (thickMm * secScale).toFloat().coerceIn(30f, 120f)
        val sLeft = secLeft + (maxSecW - secSpanPx) / 2f
        val sTop = secTop + (sectionH - thickPx) / 2f + 8f
        val sBottom = sTop + thickPx
        val sCenterX = sLeft + secSpanPx / 2f
        val colWpx = (safeColW * secScale).toFloat()

        // Soil below footing (hatched area) using DrawingUtils
        val soilBottom = min(sBottom + 20f, h * 0.60f)
        val soilDepth = (soilBottom - sBottom).coerceAtLeast(0f)
        drawRect(
            color = soilColor.copy(alpha = 0.4f),
            topLeft = Offset(sLeft - 20f, sBottom),
            size = Size(secSpanPx + 40f, soilDepth)
        )
        drawHatchPattern(
            sLeft - 20f, sBottom, secSpanPx + 40f, soilDepth,
            spacing = 8f, angleDeg = -45f, color = soilHatchColor
        )

        // Footing concrete
        if (footingType == "Hybrid (REB)") {
            // Main raft slab
            val raftH = thickPx * 0.4f
            drawRect(color = concreteFill, topLeft = Offset(sLeft, sBottom - raftH), size = Size(secSpanPx, raftH))
            // Thickened Pedestals under column
            val pedW = colWpx * 2.5f
            val pedH = thickPx
            drawRect(color = concreteFill, topLeft = Offset(sCenterX - pedW / 2f, sBottom - pedH), size = Size(pedW, pedH))
            drawRect(color = concreteStroke, topLeft = Offset(sCenterX - pedW / 2f, sBottom - pedH), size = Size(pedW, pedH), style = Stroke(1.5f))
        } else {
            drawRect(
                color = concreteFill,
                topLeft = Offset(sLeft, sTop),
                size = Size(secSpanPx, thickPx)
            )
        }

        // Column above
        val colHpx = 40f
        val colLeft = sCenterX - colWpx / 2f
        drawRect(
            color = columnFill,
            topLeft = Offset(colLeft, sTop - colHpx),
            size = Size(colWpx, colHpx)
        )
        drawRect(
            color = columnStroke,
            topLeft = Offset(colLeft, sTop - colHpx),
            size = Size(colWpx, colHpx),
            style = Stroke(width = 1.5f)
        )
        // Column hatching
        drawHatchPattern(colLeft, sTop - colHpx, colWpx, colHpx, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))

        // Pedestal (if footing is much wider than column)
        if (safeLX > safeColW * 2.5) {
            val pedW = colWpx * 1.8f
            val pedH = 20f
            drawRect(
                color = Color(0xFF999999),
                topLeft = Offset(sCenterX - pedW / 2f, sTop - pedH),
                size = Size(pedW, pedH)
            )
            drawRect(
                color = concreteStroke,
                topLeft = Offset(sCenterX - pedW / 2f, sTop - pedH),
                size = Size(pedW, pedH),
                style = Stroke(width = 1f)
            )
        }

        // Main reinforcement (blue circles at bottom) using DrawingUtils
        val barCountSec = if (rebarXCount > 1) rebarXCount.coerceIn(3, 18) else 6
        val barStepSec = (secSpanPx - 16f) / (barCountSec - 1)
        for (i in 0 until barCountSec) {
            val bx = sLeft + 8f + i * barStepSec
            val by = sBottom - 5f
            drawRebarCircle(bx, by, rebarXDia.toFloat(), secScale / 2f, barXColor)
        }
        drawTextAnnotated("\u2460", sCenterX, sBottom + 12f, barXColor, 9f * density, center = true, bold = true)

        // Footing border
        drawRect(
            color = footingBorder,
            topLeft = Offset(sLeft, sTop),
            size = Size(secSpanPx, thickPx),
            style = Stroke(width = 2.5f)
        )

        // Column dowels and ties in section (only what the column data supports)
        run {
            val cdS = column ?: com.civileg.app.utils.ColumnStarterData()
            val vs = thickPx / thickMm.toFloat()
            val footYmm = cover + 2.0 * rebarXDia + cdS.barDiaMm / 2.0  // dowel foot rests on the top mesh layer
            val colLeftS = sCenterX - colWpx / 2f
            // No tie bars are drawn, so the dowel sits at the cover plus its own half diameter: tieD is the tie
            // allowance the inset used to carry, and it is zero now.
            val tieD = 0.0
            // The column's ties are not drawn: this engine does not design the column, so a tie bar here would be a
            // bar with no label and no row accounting for it. The CLEAR COVER line in the column view says in words
            // whose job the column is.
            var embedS = 0.0
            if (cdS.dowelsDefined) {
                val insetS = ((cover + tieD + cdS.barDiaMm / 2.0) * secScale).toFloat()
                val xL = colLeftS + insetS
                val xR = colLeftS + colWpx - insetS
                if (xR > xL) {
                    val footY = sBottom - (footYmm * vs).toFloat()
                    val topYs = sTop - colHpx + 4f
                    // Leg from HookGeometry: 12 db, the app's detailing convention. ECP 203-2025 gives no leg length.
                    val legWant = (com.civileg.app.domain.calculations.detailing.HookGeometry.legMm(cdS.barDiaMm) * secScale).toFloat()
                    val leg = min(legWant, (xL - sLeft - (cover * secScale).toFloat()).coerceAtLeast(0f))
                    val sw = cfg.strokeRebar
                    drawLine(C.AccentCyan, Offset(xL, topYs), Offset(xL, footY), strokeWidth = sw)
                    drawLine(C.AccentCyan, Offset(xL, footY), Offset(xL - leg, footY), strokeWidth = sw)
                    drawLine(C.AccentCyan, Offset(xR, topYs), Offset(xR, footY), strokeWidth = sw)
                    drawLine(C.AccentCyan, Offset(xR, footY), Offset(xR + leg, footY), strokeWidth = sw)
                    embedS = thickMm - footYmm
                }
            }
            val lapS: Double? = if (cdS.dowelsDefined && designCode != DesignCode.ECP && fyMpa > 0.0)
                com.civileg.app.utils.ElementDxfDrawings.Detailing.lsc(cdS.barDiaMm, fyMpa) else null
            fun f0(v: Double) = v.roundToInt().toString()
            val noteLines = buildList {
                add(if (cdS.dowelsDefined) "DOWELS ${cdS.barCount} dia ${f0(cdS.barDiaMm)}, HOOK 12 db, e=${f0(embedS)}" else "DOWELS: NOT DEFINED")
                add(
                    when {
                        !cdS.dowelsDefined -> "LAP / EMBEDMENT: NOT DEFINED"
                        lapLengthMm != null -> "LAP ls=${f0(lapLengthMm)} (${lapClause ?: "clause not stated"})"
                        lapS != null -> "LAP ls=${f0(lapS)} (SBC 25.5.5.1a)"
                        else -> "LAP: NOT DEFINED"
                    }
                )
                // The bond length the dowel needs against the depth this footing gives it. A footing too shallow for its
                // own dowels is a refusal, not a number the sheet leaves the reader to compare.
                if (dowelLengthMm != null && cdS.dowelsDefined && embedS < dowelLengthMm)
                    add("EMBEDMENT SHORT: the dowel bond length is ${f0(dowelLengthMm)} mm and this footing gives ${f0(embedS)} mm")
            }
            // The ties and the column height are no longer printed here. This engine designs the footing, not the column:
            // it holds no tie diameter, tie spacing or column height of its own, so a row for them could only ever say
            // NOT DEFINED, and a NOT DEFINED row in a drawing reads as something this app failed to compute rather than
            // as another member's job. The column section itself is drawn, and where its cover is concerned the panel
            // still says in words that the footing engine does not design the column.
            val nSize = cfg.annotationTextSmall
            val nX = min(sCenterX + colWpx / 2f + 14f, w - margin - 30f * nSize * 0.55f)
            noteLines.forEachIndexed { i, t ->
                drawTextAnnotated(t, nX, sTop - 8f - (noteLines.size - 1 - i) * nSize * 1.3f, C.AccentCyan, nSize)
            }
        }

        // Cover dimension
        val coverPx = (cover * secScale).toFloat().coerceIn(3f, 12f)
        drawLine(
            C.SafeGreen,
            Offset(sLeft + 20f, sBottom),
            Offset(sLeft + 20f, sBottom - coverPx),
            strokeWidth = 1f
        )
        drawTextAnnotated("c=${cover.toInt()}", sLeft + 38f, sBottom - coverPx / 2f + 3f, C.SafeGreen, 8f * density)

        // Critical section at d/2 from column face
        val d = safeThick - cover
        val dPxSec = (d * secScale).toFloat().coerceAtLeast(1f)
        val critOffset = dPxSec / 2f
        drawLine(
            critSectionColor,
            Offset(colLeft + colWpx + critOffset, sTop + 2f),
            Offset(colLeft + colWpx + critOffset, sBottom - 2f),
            strokeWidth = 1.2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))
        )
        drawTextAnnotated("d/2", colLeft + colWpx + critOffset + 10f, sTop + thickPx / 2f + 3f, critSectionColor, 7f * density)

        // Thickness dimension using DrawingUtils
        drawVerticalDimension(sTop, sBottom, sLeft + secSpanPx, "t=${safeThick.toInt()}", dimColor, cfg.valueLabelTextSize, offset = cfg.coverDimOffset)

        // ══════════════════════════════════════════════════════════
        //  SOIL PRESSURE DIAGRAM (Combined / Raft)
        // ══════════════════════════════════════════════════════════
        if (footingType == "Combined" || footingType == "Raft") {
            val prTop = pressureTop
            val prBottom = pressureBottom
            val prLeft = secLeft
            val prRight = prLeft + secSpanPx

            drawTextAnnotated("SOIL PRESSURE", prLeft, prTop - 4f, C.ExtensionGray, 9f * density, bold = true)

            // Use provided pressure values or compute from loads if available
            val maxP = if (soilPressureMax > 0) soilPressureMax.toFloat() else 250f
            val minP = if (soilPressureMin > 0) soilPressureMin.toFloat() else 120f
            val pressureScaleVal = if (maxP > 0) (pressureH - 20f) / maxP else 0f
            val maxBarH = maxP * pressureScaleVal
            val minBarH = minP * pressureScaleVal

            // Trapezoid fill
            val path = Path().apply {
                moveTo(prLeft, prBottom)
                lineTo(prLeft, prBottom - maxBarH)
                lineTo(prRight, prBottom - minBarH)
                lineTo(prRight, prBottom)
                close()
            }
            drawPath(path, color = pressureColor.copy(alpha = 0.3f))
            drawPath(path, color = pressureColor, style = Stroke(width = 1.5f))

            // Max / min labels
            drawTextAnnotated("q_max=${maxP.toInt()}", prLeft, prBottom - maxBarH - 4f, pressureColor, 8f * density)
            drawTextAnnotated("q_min=${minP.toInt()}", prRight, prBottom - minBarH - 4f, pressureColor, 8f * density, center = true)

            // Resultant arrow
            val resultantX = prLeft + secSpanPx * 0.55f
            val resultantH = (maxP + minP) / 2f * pressureScaleVal
            drawLine(
                C.WarningOrange,
                Offset(resultantX, prBottom),
                Offset(resultantX, prBottom - resultantH),
                strokeWidth = 2f
            )
            // Arrow head
            drawLine(
                C.WarningOrange,
                Offset(resultantX, prBottom - resultantH),
                Offset(resultantX - 3f, prBottom - resultantH + 5f),
                strokeWidth = 2f
            )
            drawLine(
                C.WarningOrange,
                Offset(resultantX, prBottom - resultantH),
                Offset(resultantX + 3f, prBottom - resultantH + 5f),
                strokeWidth = 2f
            )
            drawTextAnnotated("R", resultantX, prBottom - resultantH - 6f, C.WarningOrange, 9f * density, center = true, bold = true)
        }

        } // end section view

        // ── Section separator: section → table ────────────────
        if (viewMode == 0) {
            drawSectionSeparator(tblTop - h * 0.01f - cfg.sectionLabelTextSize * 0.6f, w, "REINFORCEMENT TABLE", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  REINFORCEMENT TABLE using DrawingUtils
        // ══════════════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 3) {
        val tblLeft = margin
        val tblRowH = maxOf(cfg.tableRowHeight, cfg.tableTextSize * 2.0f)
        val tblHeadH = maxOf(cfg.tableHeaderHeight, cfg.tableTextSize * 2.3f)
        val tblTopSafe = tblTop + cfg.sectionLabelTextSize * 0.8f
        val tblWidth = w - 2 * margin

        // Spacing is the designed centre-to-centre value passed by the caller. It used to be recomputed as length/(count-1) over the
        // wrong dimension (169 and 68 mm for a design of 100 mm), so without a designed value the cell reads "-" instead of a derived number.
        val xSpacing = rebarXSpacingMm?.toInt()?.toString() ?: "-"
        val ySpacing = rebarYSpacingMm?.toInt()?.toString() ?: "-"
        val barLengthX = lxMm.toInt()
        val barLengthY = lyMm.toInt()

        val headers = listOf("Mark", "Direction", "Dia (mm)", "Count", "Spacing (mm)", "Plan length (mm)")
        val colWidths = listOf(
            tblWidth * 0.08f, tblWidth * 0.18f, tblWidth * 0.14f,
            tblWidth * 0.14f, tblWidth * 0.20f, tblWidth * 0.26f
        )
        val rows = listOf(
            listOf("\u2460", "X-bottom", rebarXDia.toInt().toString(), rebarXCount.toString(), xSpacing, barLengthX.toString()),
            listOf("\u2461", "Y-bottom", rebarYDia.toInt().toString(), rebarYCount.toString(), ySpacing, barLengthY.toString())
        )

        drawReinforcementTable(
            x = tblLeft, y = tblTopSafe,
            colWidths = colWidths,
            headers = headers,
            rows = rows,
            rowHeight = tblRowH,
            headerHeight = tblHeadH,
            headerBg = tableHeaderBg,
            altRowBg = Color(0x1AFFFFFF),
            textColor = textColor,
            textSize = cfg.tableTextSize
        )
        drawTextAnnotated(
            "Plan length = footing plan dimension. Not a cutting length (no cover, laps, hooks or bends).",
            tblLeft, tblTopSafe + tblHeadH + 2 * tblRowH + cfg.annotationTextSmall * 1.6f,
            textColor, cfg.annotationTextSmall
        )
        } // end reinforcement table

        // ══════════════════════════════════════════════════════════
        //  DETAIL PANELS — COLUMN SECTION, DOWEL, EXCAVATION
        //  One panel per chip so a phone reads it at size. Every number is the footing's own or a value
        //  typed on the form; anything the app does not have prints NOT DEFINED with the reason beside it
        //  rather than a plausible substitute. The column is not designed by this app, so its cage is the
        //  typed input and its clear cover has no source here at all.
        // ══════════════════════════════════════════════════════════
        // One drawing of each panel, placed in a box: the chips give it the whole canvas, the sheet
        // gives it a third of the strip. Same code both ways, so the sheet cannot drift from the chips.
        fun DrawScope.drawFootingDetailPanel(
            mode: Int,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            textScale: Float
        ) {
            val pTop = top
            val pBottom = bottom
            val pLeft = left
            val pRight = right
            val pW = pRight - pLeft
            val pH = pBottom - pTop
            val cd = column
            val noteSize = cfg.annotationTextSmall * textScale
            val dimSize = cfg.dimTextSize * textScale
            val frame = C.ExtensionGray

            if (mode == 4) {
                // ── Column section: bars and ties as entered, cover stated as not defined.
                val side = minOf(pW * 0.50f, pH * 0.52f)
                val cx0 = pLeft + (pW - side) / 2f
                val cy0 = pTop + pH * 0.04f
                drawRect(color = columnFill, topLeft = Offset(cx0, cy0), size = Size(side, side))
                drawLine(frame, Offset(cx0, cy0), Offset(cx0 + side, cy0), cfg.strokeDefault * 1.4f)
                drawLine(frame, Offset(cx0 + side, cy0), Offset(cx0 + side, cy0 + side), cfg.strokeDefault * 1.4f)
                drawLine(frame, Offset(cx0 + side, cy0 + side), Offset(cx0, cy0 + side), cfg.strokeDefault * 1.4f)
                drawLine(frame, Offset(cx0, cy0 + side), Offset(cx0, cy0), cfg.strokeDefault * 1.4f)

                val tieInset = side * 0.11f
                val tLeft = cx0 + tieInset
                val tTop = cy0 + tieInset
                val tSide = side - 2f * tieInset
                drawLine(barYColor, Offset(tLeft, tTop), Offset(tLeft + tSide, tTop), cfg.strokeDefault * 0.9f)
                drawLine(barYColor, Offset(tLeft + tSide, tTop), Offset(tLeft + tSide, tTop + tSide), cfg.strokeDefault * 0.9f)
                drawLine(barYColor, Offset(tLeft + tSide, tTop + tSide), Offset(tLeft, tTop + tSide), cfg.strokeDefault * 0.9f)
                drawLine(barYColor, Offset(tLeft, tTop + tSide), Offset(tLeft, tTop), cfg.strokeDefault * 0.9f)

                val barN = cd?.barCount ?: 0
                val barR = maxOf(2.5f, side * 0.013f)
                if (barN >= 4) {
                    for (i in 0 until barN) {
                        val pos = (i.toFloat() / barN.toFloat()) * 4f
                        val seg = pos.toInt().coerceIn(0, 3)
                        val f = pos - seg
                        val bx: Float
                        val by: Float
                        when (seg) {
                            0 -> { bx = tLeft + tSide * f; by = tTop }
                            1 -> { bx = tLeft + tSide; by = tTop + tSide * f }
                            2 -> { bx = tLeft + tSide * (1f - f); by = tTop + tSide }
                            else -> { bx = tLeft; by = tTop + tSide * (1f - f) }
                        }
                        drawCircle(color = barXColor, radius = barR, center = Offset(bx, by))
                    }
                }

                drawTextAnnotated("COLUMN SECTION (TYP.)", pLeft, pBottom - noteSize * 4.6f, frame, cfg.sectionLabelTextSize, bold = true)
                val barsLine = if (cd != null && cd.dowelsDefined) "MAIN BARS: ${cd.barCount} phi ${cd.barDiaMm.toInt()}" else "MAIN BARS: NOT DEFINED"
                drawTextAnnotated(barsLine, pLeft, pBottom - noteSize * 3.2f, textColor, noteSize)
                // No ties row: the footing engine does not design the column's ties, and a NOT DEFINED line for them
                // claimed a quantity nobody computed. See the note beside the dowel panel above.
                drawTextAnnotated("CLEAR COVER: NOT DEFINED - the footing engine does not design the column", pLeft, pBottom - noteSize * 1.1f, C.WarningOrange, noteSize)
            }

            if (mode == 5) {
                // ── Starter bar (dowel): the bar, and its bond length when one was formed.
                val barX = pLeft + pW * 0.32f
                val topY = pTop + pH * 0.10f
                val footY = pTop + pH * 0.66f
                drawLine(frame, Offset(pLeft + pW * 0.06f, footY), Offset(pLeft + pW * 0.62f, footY), cfg.strokeDefault * 1.6f)
                drawTextAnnotated("FOOTING TOP", pLeft + pW * 0.06f, footY + noteSize * 1.4f, frame, noteSize)
                val diaPx = maxOf(3.5f, pW * 0.022f)
                drawLine(barXColor, Offset(barX, footY), Offset(barX, topY), diaPx)

                if (dowelLengthMm != null) {
                    drawLine(C.SafeGreen, Offset(barX - diaPx * 4f, topY), Offset(barX - diaPx * 4f, footY), cfg.strokeDefault * 0.9f)
                    drawTextAnnotated("Ld = ${dowelLengthMm.roundToInt()} mm", barX + diaPx * 5f, (topY + footY) / 2f, C.SafeGreen, dimSize, bold = true)
                    drawTextAnnotated(dowelClause ?: "", barX + diaPx * 5f, (topY + footY) / 2f + dimSize * 1.5f, frame, noteSize)
                } else {
                    drawTextAnnotated("Ld = NOT COMPUTED", barX + diaPx * 5f, (topY + footY) / 2f, C.WarningOrange, dimSize, bold = true)
                    drawTextAnnotated("no bond length is formed for this code and dowel", barX + diaPx * 5f, (topY + footY) / 2f + dimSize * 1.5f, frame, noteSize)
                }

                drawTextAnnotated("STARTER BAR (DOWEL) DETAIL", pLeft, pBottom - noteSize * 3.0f, frame, cfg.sectionLabelTextSize, bold = true)
                val dowelLine = if (cd != null && cd.dowelsDefined) "DOWEL: ${cd.barCount} phi ${cd.barDiaMm.toInt()}, same size as the column bars" else "DOWEL: NOT DEFINED"
                drawTextAnnotated(dowelLine, pLeft, pBottom - noteSize * 1.7f, textColor, noteSize)
            }

            if (mode == 6) {
                // ── Excavation, formwork and blinding: the three values exactly as typed on the form.
                //    The sheet does not derive one from another, because none of them is computed.
                val wsMm = workingSpaceM * 1000.0
                val exMm = excavationDepthM * 1000.0
                val blMm = blindingThicknessM * 1000.0
                val pitWmm = lxMm.toDouble() + 2.0 * wsMm
                val pitHmm = exMm + blMm + footingThickness
                val scl = minOf(pW / pitWmm.toFloat().coerceAtLeast(1f), (pH * 0.62f) / pitHmm.toFloat().coerceAtLeast(1f))
                val groundY = pTop + pH * 0.12f
                val pitW = pitWmm.toFloat() * scl
                val pitLeftX = pLeft + (pW - pitW) / 2f
                val pitRightX = pitLeftX + pitW
                val pitBottomY = groundY + pitHmm.toFloat() * scl
                val blH = blMm.toFloat() * scl
                val footH = footingThickness.toFloat() * scl
                val footW = lxMm.toFloat() * scl
                val footLeftX = pitLeftX + wsMm.toFloat() * scl
                val footTopY = pitBottomY - blH - footH

                drawRect(color = soilColor, topLeft = Offset(pitLeftX, groundY), size = Size(pitW, pitBottomY - groundY))
                drawRect(color = concreteFill, topLeft = Offset(footLeftX, footTopY), size = Size(footW, footH))
                if (blH > 0f) {
                    drawRect(color = C.ExtensionGray, topLeft = Offset(footLeftX, footTopY + footH), size = Size(footW, blH))
                }
                // ground line and formwork faces
                drawLine(frame, Offset(pLeft, groundY), Offset(pRight, groundY), cfg.strokeDefault * 1.2f)
                drawLine(barYColor, Offset(footLeftX, footTopY), Offset(footLeftX, groundY), cfg.strokeDefault * 0.9f)
                drawLine(barYColor, Offset(footLeftX + footW, footTopY), Offset(footLeftX + footW, groundY), cfg.strokeDefault * 0.9f)
                drawTextAnnotated("GROUND", pLeft, groundY - noteSize * 0.6f, frame, noteSize)
                drawTextAnnotated("FORMWORK", footLeftX + footW + noteSize * 0.5f, (footTopY + groundY) / 2f, barYColor, noteSize)

                drawTextAnnotated("EXCAVATION, FORMWORK AND BLINDING", pLeft, pBottom - noteSize * 4.4f, frame, cfg.sectionLabelTextSize, bold = true)
                val exLine = if (exMm > 0.0) "EXCAVATION DEPTH: ${exMm.roundToInt()} mm" else "EXCAVATION DEPTH: NOT DEFINED"
                val wsLine = if (wsMm > 0.0) "WORKING SPACE: ${wsMm.roundToInt()} mm each side" else "WORKING SPACE: NOT DEFINED"
                val blLine = if (blMm > 0.0) "BLINDING: ${blMm.roundToInt()} mm" else "BLINDING: NOT DEFINED"
                drawTextAnnotated(exLine, pLeft, pBottom - noteSize * 3.1f, textColor, noteSize)
                drawTextAnnotated(wsLine, pLeft, pBottom - noteSize * 2.1f, textColor, noteSize)
                drawTextAnnotated(blLine, pLeft, pBottom - noteSize * 1.1f, textColor, noteSize)
            }
        }

        if (viewMode in 4..6) {
            drawFootingDetailPanel(
                mode = viewMode,
                left = margin + 26f,
                top = hdrH + cfg.annotationTextSmall * 3.6f,
                right = w - margin,
                bottom = h - cfg.margin - cfg.annotationTextSmall * 4.0f,
                textScale = 1f
            )
        }

        if (viewMode == 0) {
            // The strip: three panels above the reinforcement table, a third of the width each. The text
            // scales with the box, so at phone width it is small by construction and the frame says whether
            // small is still legible; if it is not, the phone keeps the chips and the sheet keeps the strip.
            val gap = w * 0.012f
            val boxW = (w - 2f * margin - 2f * gap) / 3f
            for (i in 0 until 3) {
                val bx = margin + i * (boxW + gap)
                drawFootingDetailPanel(
                    mode = 4 + i,
                    left = bx,
                    top = stripTop,
                    right = bx + boxW,
                    bottom = stripTop + stripH,
                    textScale = 0.62f
                )
            }
        }

        // ── Result strip and title block (measured, Footing sheet only) ─────────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Footing Detail",
            designCode = codeStatus,
            right = w - cfg.margin * 0.3f,
            // The reinforcement table fills the bottom band, so the result box sits right above it.
            bottom = tblTop - cfg.margin * 0.3f,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f,
            color = textColor
        )
    }
}
