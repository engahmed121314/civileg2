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
 * Professional Combined Footing Engineering Drawing
 * Renders plan view (rectangular footing + two columns), section B-B
 * (longitudinal section with soil pressure trapezoid), soil pressure diagram,
 * and reinforcement table.
 *
 * ECP 203: Chapter 10 — combined footings, trapezoidal soil pressure
 * ACI 318:  Chapter 13 — two-column combined footings
 */
@Composable
fun ProfessionalCombinedFootingDrawing(
    footingLength: Double,
    footingWidth: Double,
    footingThickness: Double,
    col1X: Double,
    col1Width: Double,
    col1Depth: Double,
    col2X: Double,
    /**
     * The second column's size, mm, from the design result. 0 = the record does not state one, and the drawing prints
     * COLUMN 2 NOT RECORDED and draws no second column: it used to be handed column 1's size by both call sites, which
     * drew two identical columns for a footing whose columns are usually different.
     */
    col2Width: Double = 0.0,
    col2Depth: Double = 0.0,
    longBottomDia: Double,
    longBottomCount: Int,
    longTopDia: Double,
    longTopCount: Int,
    transBottomDia: Double,
    transBottomCount: Int,
    cover: Double,
    soilPressureMax: Double,
    soilPressureMin: Double,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    /** Why a row the drawing does not show is missing, printed under the table. A blank row reads as an omission. */
    refusalNotes: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    CanvasTextRecorder.path("ProfessionalCombinedFootingDrawing")
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    InputGuard.positive("footingLength", footingLength)
    InputGuard.positive("footingWidth", footingWidth)
    InputGuard.positive("footingThickness", footingThickness)
    InputGuard.positive("col1Width", col1Width)
    InputGuard.positive("col1Depth", col1Depth)
    // The second column is optional by record, not by design: 0 means the record states no second column, and the
    // drawing says so instead of drawing one it would have to borrow.
    val col2Recorded = col2Width > 0.0 && col2Depth > 0.0
    if (col2Recorded) {
        InputGuard.positive("col2Width", col2Width)
        InputGuard.positive("col2Depth", col2Depth)
    }
    InputGuard.positive("cover", cover)

    // ── Code-reference annotation ──────────────────────────────────────────
    val codeLabel = foundationCodeTitle(designCode)  // the code family the foundation engines cite on their steps
    val codeStatus = foundationCodeStatus(designCode)
    // ── Responsive config ──────────────────────────────────────────────────
    val cfg = drawingDimensionsConfig()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxSize()
    ) {
        // Too small to draw truthfully: omit rather than distort geometry.
        if (isDegenerateForDrawing()) return@Canvas
        val w = size.width
        val h = size.height

        // ── Safety checks ─────────────────────────────────────────
        val safeLen = footingLength.coerceAtLeast(1.0)
        val safeWid = footingWidth.coerceAtLeast(0.5)
        val safeThick = footingThickness.coerceAtLeast(300.0)
        val safeC1W = col1Width.coerceAtLeast(200.0)
        val safeC1D = col1Depth.coerceAtLeast(200.0)
        val safeC2W = col2Width.coerceAtLeast(200.0)
        val safeC2D = col2Depth.coerceAtLeast(200.0)
        // Normalize to mm
        val lenMm = if (safeLen < 50.0) safeLen * 1000.0 else safeLen
        val widMm = if (safeWid < 50.0) safeWid * 1000.0 else safeWid
        val thickMm = if (safeThick < 50.0) safeThick * 1000.0 else safeThick

        // ── Color Palette ──────────────────────────────────────────
        val C = DrawingColorDefaults
        val concreteFill = C.ConcreteFill
        val concreteStroke = C.ConcreteGray
        val colFill = Color(0xFF555555)
        val colStroke = Color(0xFF333333)
        val barLongColor = C.RebarBlue
        val barTransColor = C.TopRebarBlue
        val barTopColor = C.SafeGreen
        val dimColor = C.ExtensionGray
        val textColor = C.DimensionWhite
        val headerBg = Color(0x55333333)
        val tableHeaderBg = Color(0x55333333)
        val hatchColor = Color(0x55AAAAAA)
        val soilColor = C.SoilBrown
        val soilHatchColor = C.SoilBrown.copy(alpha = 0.7f)
        val pressureColor = C.UnsafeRed

        // ── Layout zones (viewMode-aware) ────────────────────────
        val margin = cfg.margin
        val planH = when (viewMode) { 1 -> h * 0.82f; 0 -> h * 0.33f; else -> h * 0.10f }
        val secH = when (viewMode) { 2 -> h * 0.45f; 0 -> h * cfg.sectionHeightFraction; else -> h * 0.10f }
        val pressH = when (viewMode) { 2 -> h * 0.20f; 0 -> h * 0.08f; else -> 0f }
        val tableH = when (viewMode) { 3 -> h * 0.88f; 0 -> h * cfg.tableHeightFraction; else -> h * 0.10f }

        val planTop = h * 0.05f
        val planBottom = planTop + planH
        val secTop = planBottom + h * 0.02f
        val secBottom = secTop + secH
        val pressTop = secBottom + h * 0.01f
        val pressBottom = pressTop + pressH
        val tblTop = if (viewMode == 0) pressBottom + h * 0.02f else secBottom + h * 0.02f

        // ══════════════════════════════════════════════════════════
        // HEADER
        // ══════════════════════════════════════════════════════════
        drawRect(color = headerBg, topLeft = Offset(0f, 0f), size = Size(w, cfg.headerHeight))
        drawTextAnnotated(
            "COMBINED FOOTING DETAIL — $codeLabel",
            w / 2f, cfg.headerHeight * 0.65f, textColor, cfg.headerTextSize, center = true, bold = true
        )

        // ── Responsive section separators & zone labels ───────
        if (viewMode == 0) {
            // (combined bracket label and separator pills removed: they overprinted the zone headings)
            drawSectionSeparator(planTop - h * 0.01f, w, "", cfg)
        } else if (viewMode == 1) {
            drawZoneLabel(margin, planTop + 4f, "PLAN", cfg)
        } else if (viewMode == 2) {
            drawZoneLabel(margin, secTop + 4f, "SECTION", cfg)
        } else if (viewMode == 3) {
            drawZoneLabel(margin, tblTop + 4f, "TABLE", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  PLAN VIEW — Rectangular footing + two columns
        // ══════════════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 1) {
            val planLeft = margin + 50f
            val planRight = w - margin
            val planW = planRight - planLeft
            val planDrawH = planBottom - planTop

            val scaleX = planW / lenMm.toFloat()
            val scaleY = planDrawH / widMm.toFloat()
            val scale = min(scaleX, scaleY) * 0.90f
            val drawLen = lenMm.toFloat() * scale
            val drawWid = widMm.toFloat() * scale

            val fLeft = planLeft + (planW - drawLen) / 2f
            val fTop = planTop + (planDrawH - drawWid) / 2f
            val fRight = fLeft + drawLen
            val fBottom = fTop + drawWid
            val fCenterY = fTop + drawWid / 2f

            // Footing body
            drawRect(color = concreteFill, topLeft = Offset(fLeft, fTop), size = Size(drawLen, drawWid))
            drawHatchPattern(fLeft, fTop, drawLen, drawWid, spacing = 16f, angleDeg = 45f, color = hatchColor)

            // ── Longitudinal reinforcement (bottom, vertical lines) ──
            if (longBottomCount > 1) {
                val barLeft = fLeft + (cover * scale).toFloat()
                val barRight = fRight - (cover * scale).toFloat()
                val step = (barRight - barLeft) / (longBottomCount - 1)
                for (i in 0 until longBottomCount) {
                    val bx = barLeft + i * step
                    drawLine(barLongColor, Offset(bx, fTop + 4f), Offset(bx, fBottom - 4f), strokeWidth = 1.6f)
                }
            }
            drawTextAnnotated("\u2460", fRight + 14f, fCenterY, barLongColor, cfg.valueLabelTextSize, bold = true)

            // ── Transverse reinforcement (bottom, horizontal lines) ──
            if (transBottomCount > 1) {
                val barTopY = fTop + (cover * scale).toFloat()
                val barBottomY = fBottom - (cover * scale).toFloat()
                val step = (barBottomY - barTopY) / (transBottomCount - 1)
                for (i in 0 until transBottomCount) {
                    val by = barTopY + i * step
                    drawLine(barTransColor, Offset(fLeft + 4f, by), Offset(fRight - 4f, by), strokeWidth = 1.0f)
                }
            }
            drawTextAnnotated("\u2461", fLeft - 14f, fBottom + 12f, barTransColor, cfg.valueLabelTextSize, bold = true)

            // ── Two columns ──────────────────────────────────────────
            val c1Norm = if (lenMm > 0) (col1X / lenMm).toFloat().coerceIn(0.05f, 0.95f) else 0.2f
            val c2Norm = if (lenMm > 0) (col2X / lenMm).toFloat().coerceIn(0.05f, 0.95f) else 0.8f

            val c1DrawW = (safeC1W * scale).toFloat()
            val c1DrawD = (safeC1D * scale).toFloat()
            val c1Left = fLeft + c1Norm * drawLen - c1DrawW / 2f
            val c1Top = fCenterY - c1DrawD / 2f

            val c2DrawW = (safeC2W * scale).toFloat()
            val c2DrawD = (safeC2D * scale).toFloat()
            val c2Left = fLeft + c2Norm * drawLen - c2DrawW / 2f
            val c2Top = fCenterY - c2DrawD / 2f

            // Column 1
            drawRect(color = colFill, topLeft = Offset(c1Left, c1Top), size = Size(c1DrawW, c1DrawD))
            drawRect(color = colStroke, topLeft = Offset(c1Left, c1Top), size = Size(c1DrawW, c1DrawD), style = Stroke(width = 1.5f))
            drawHatchPattern(c1Left, c1Top, c1DrawW, c1DrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
            drawTextAnnotated("C1", c1Left + c1DrawW / 2f, c1Top + c1DrawD / 2f + 3f, textColor, cfg.valueLabelTextSize, center = true, bold = true)

            // Column 2
            if (col2Recorded) {
                drawRect(color = colFill, topLeft = Offset(c2Left, c2Top), size = Size(c2DrawW, c2DrawD))
                drawRect(color = colStroke, topLeft = Offset(c2Left, c2Top), size = Size(c2DrawW, c2DrawD), style = Stroke(width = 1.5f))
                drawHatchPattern(c2Left, c2Top, c2DrawW, c2DrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
                drawTextAnnotated("C2", c2Left + c2DrawW / 2f, c2Top + c2DrawD / 2f + 3f, textColor, cfg.valueLabelTextSize, center = true, bold = true)
            } else {
                // The record carries no second column. A column drawn here would have to borrow column 1's size, which
                // is the number this drawing used to print as if the design had chosen it.
                drawTextAnnotated("C2 NOT RECORDED", c2Left, c2Top, C.UnsafeRed, cfg.annotationTextSmall, center = true, bold = true)
            }

            // Border
            drawRect(color = concreteStroke, topLeft = Offset(fLeft, fTop), size = Size(drawLen, drawWid), style = Stroke(width = 3f))

            // Dimensions
            drawHorizontalDimension(fLeft, fRight, fTop, "L=${lenMm.toInt()}", dimColor, cfg.dimTextSize, offset = -14f)
            drawVerticalDimension(fTop, fBottom, fLeft, "B=${widMm.toInt()}", dimColor, cfg.dimTextSize, offset = -14f)

            drawTextAnnotated("PLAN", fLeft + 20f, fBottom + 22f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            // Section cut line
            if (viewMode == 0) {
                drawSectionCutLine(
                    x1 = fLeft + drawLen / 2f, y1 = fTop - 20f,
                    x2 = fLeft + drawLen / 2f, y2 = fBottom + 6f,
                    label = "B", color = C.SectionLine
                )
            }
        } // end plan view

        // ── Section separator: plan → section ─────────────────
        if (viewMode == 0) {
            drawSectionSeparator(secTop - h * 0.01f, w, "", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  SECTION B-B — Longitudinal section through footing
        // ══════════════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 2) {
            val secLeft = margin + 90f
            val secRight = w - margin
            val maxSecW = secRight - secLeft - 120f

            drawTextAnnotated("SECTION B-B", secLeft - 50f, secTop + 4f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            val secScale = maxSecW / lenMm.toFloat()
            val secSpanPx = maxSecW
            val thickPx = (thickMm * secScale).toFloat().coerceIn(30f, 100f)
            val sLeft = secLeft + 60f
            val sTop = secTop + (secH - thickPx) / 2f + 8f
            val sBottom = sTop + thickPx
            val sRight = sLeft + secSpanPx

            // Soil below footing
            val soilBottom = min(sBottom + 20f, secTop + secH - 10f)
            val soilDepth = (soilBottom - sBottom).coerceAtLeast(0f)
            drawRect(color = soilColor.copy(alpha = 0.4f), topLeft = Offset(sLeft - 10f, sBottom), size = Size(secSpanPx + 20f, soilDepth))
            drawHatchPattern(sLeft - 10f, sBottom, secSpanPx + 20f, soilDepth, spacing = 8f, angleDeg = -45f, color = soilHatchColor)

            // Footing concrete
            drawRect(color = concreteFill, topLeft = Offset(sLeft, sTop), size = Size(secSpanPx, thickPx))
            drawHatchPattern(sLeft, sTop, secSpanPx, thickPx, spacing = 10f, angleDeg = 45f, color = hatchColor)

            // Column 1 above footing
            val c1xNorm = if (lenMm > 0) (col1X / lenMm).toFloat().coerceIn(0.05f, 0.95f) else 0.2f
            val c2xNorm = if (lenMm > 0) (col2X / lenMm).toFloat().coerceIn(0.05f, 0.95f) else 0.8f

            val c1Wpx = (safeC1W * secScale).toFloat().coerceInMin(15f, secSpanPx * 0.15f)
            val c2Wpx = (safeC2W * secScale).toFloat().coerceInMin(15f, secSpanPx * 0.15f)
            val colHpx = 45f

            // Column 1
            val c1Left = sLeft + c1xNorm * secSpanPx - c1Wpx / 2f
            drawRect(color = colFill, topLeft = Offset(c1Left, sTop - colHpx), size = Size(c1Wpx, colHpx))
            drawRect(color = colStroke, topLeft = Offset(c1Left, sTop - colHpx), size = Size(c1Wpx, colHpx), style = Stroke(width = 1.5f))
            drawHatchPattern(c1Left, sTop - colHpx, c1Wpx, colHpx, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
            drawTextAnnotated("C1", c1Left + c1Wpx / 2f, sTop - colHpx / 2f + 3f, textColor, cfg.annotationTextSmall, center = true)

            // Column 2
            val c2Left = sLeft + c2xNorm * secSpanPx - c2Wpx / 2f
            if (col2Recorded) {
                drawRect(color = colFill, topLeft = Offset(c2Left, sTop - colHpx), size = Size(c2Wpx, colHpx))
                drawRect(color = colStroke, topLeft = Offset(c2Left, sTop - colHpx), size = Size(c2Wpx, colHpx), style = Stroke(width = 1.5f))
                drawHatchPattern(c2Left, sTop - colHpx, c2Wpx, colHpx, spacing = 5f, angleDeg = -45f, color = Color(0x66666666))
                drawTextAnnotated("C2", c2Left + c2Wpx / 2f, sTop - colHpx / 2f + 3f, textColor, cfg.annotationTextSmall, center = true)
            } else {
                drawTextAnnotated("C2 NOT RECORDED", c2Left, sTop - colHpx / 2f + 3f, C.UnsafeRed, cfg.annotationTextSmall, center = true)
            }

            // Bottom reinforcement
            val barCountSec = longBottomCount.coerceIn(3, 18)
            val barStepSec = (secSpanPx - 16f) / (barCountSec - 1)
            for (i in 0 until barCountSec) {
                val bx = sLeft + 8f + i * barStepSec
                drawRebarCircle(bx, sBottom - 5f, longBottomDia.toFloat(), secScale / 2f, barLongColor)
            }
            drawTextAnnotated("\u2460", sLeft + secSpanPx / 2f, sBottom + 12f, barLongColor, cfg.dimTextSize, center = true, bold = true)

            // Top reinforcement (if any)
            if (longTopCount > 0) {
                // The engine's own bar count, no clamp (a clamp drew bars the design does not have).
                val topBarCount = longTopCount
                val topStep = if (topBarCount > 1) (secSpanPx - 16f) / (topBarCount - 1) else 0f
                for (i in 0 until topBarCount) {
                    val bx = if (topBarCount > 1) sLeft + 8f + i * topStep else sLeft + secSpanPx / 2f
                    drawRebarCircle(bx, sTop + 5f, longTopDia.toFloat(), secScale / 2f, barTopColor)
                }
                drawTextAnnotated("\u2462", sLeft + secSpanPx / 2f, sTop - 8f, barTopColor, cfg.dimTextSize, center = true, bold = true)
            }

            // Footing border
            drawRect(color = concreteStroke, topLeft = Offset(sLeft, sTop), size = Size(secSpanPx, thickPx), style = Stroke(width = 2.5f))

            // Thickness dimension
            // line only; the value is drawn unrotated beside it (the helper's rotated text sat on the line)
            drawVerticalDimension(sTop, sBottom, sRight, "", dimColor, cfg.valueLabelTextSize, offset = 10f)
            drawTextAnnotated("t=${safeThick.toInt()}", sRight + 10f + 8f, (sTop + sBottom) / 2f + cfg.valueLabelTextSize * 0.35f, dimColor, cfg.valueLabelTextSize)

            // Cover
            val coverPx = (cover * secScale).toFloat().coerceIn(3f, 10f)
            drawLine(C.SafeGreen, Offset(sLeft + 15f, sBottom), Offset(sLeft + 15f, sBottom - coverPx), strokeWidth = 1f)
            // left of the section, clear of the first bars and the bubble
            drawTextAnnotated("c=${cover.toInt()}", sLeft - 10f - cfg.annotationTextSmall * 3.2f, sBottom - coverPx / 2f + 3f, C.SafeGreen, cfg.annotationTextSmall)

            // ══════════════════════════════════════════════════════════
            //  SOIL PRESSURE DIAGRAM (Trapezoidal)
            // ══════════════════════════════════════════════════════════
            val prTop = pressTop
            val prBottom = pressBottom
            if (prBottom > prTop + 10f) {
                val prLeft = sLeft
                val prRight = sRight

                drawTextAnnotated("SOIL PRESSURE", prLeft, prTop - 2f, C.ExtensionGray, cfg.valueLabelTextSize, bold = true)

                val maxP = if (soilPressureMax > 0) soilPressureMax.toFloat() else 250f
                val minP = if (soilPressureMin > 0) soilPressureMin.toFloat() else 120f
                // leave room under the heading for the q_max label
                val pressureScaleVal = if (maxP > 0) (pressH - 12f - cfg.valueLabelTextSize * 2f).coerceAtLeast(4f) / maxP else 0f
                val maxBarH = maxP * pressureScaleVal
                val minBarH = minP * pressureScaleVal

                // Trapezoid
                val path = Path().apply {
                    moveTo(prLeft, prBottom)
                    lineTo(prLeft, prBottom - maxBarH)
                    lineTo(prRight, prBottom - minBarH)
                    lineTo(prRight, prBottom)
                    close()
                }
                drawPath(path, color = pressureColor.copy(alpha = 0.3f))
                drawPath(path, color = pressureColor, style = Stroke(width = 1.5f))

                drawTextAnnotated("q_max=${maxP.toInt()}", prLeft + 5f, prBottom - maxBarH - 4f, pressureColor, cfg.valueLabelTextSize)
                drawTextAnnotated("q_min=${minP.toInt()}", prRight - 5f, prBottom - minBarH - 4f, pressureColor, cfg.valueLabelTextSize, center = true)

                // Resultant
                val resultantX = prLeft + secSpanPx * 0.5f
                val resultantH = (maxP + minP) / 2f * pressureScaleVal
                drawLine(C.WarningOrange, Offset(resultantX, prBottom), Offset(resultantX, prBottom - resultantH), strokeWidth = 2f)
                drawLine(C.WarningOrange, Offset(resultantX, prBottom - resultantH), Offset(resultantX - 3f, prBottom - resultantH + 5f), strokeWidth = 2f)
                drawLine(C.WarningOrange, Offset(resultantX, prBottom - resultantH), Offset(resultantX + 3f, prBottom - resultantH + 5f), strokeWidth = 2f)
                drawTextAnnotated("R", resultantX, prBottom - resultantH - 6f, C.WarningOrange, cfg.dimTextSize, center = true, bold = true)
            }
        } // end section view

        // ── Section separator: section → table ────────────────
        if (viewMode == 0) {
            drawSectionSeparator(tblTop - h * 0.01f, w, "REINFORCEMENT TABLE", cfg)
        }

        // ══════════════════════════════════════════════════════════
        //  REINFORCEMENT TABLE
        // ══════════════════════════════════════════════════════════
        // ── Responsive title block ─────────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Combined Footing Detail",
            designCode = codeStatus,
            right = w - cfg.margin * 0.3f,
            bottom = h - cfg.margin * 0.3f,
            cfg = cfg
        )
        if (viewMode == 0 || viewMode == 3) {
            val tblLeft = margin
            // the sheet block sits bottom-right: when the table would run under it, the table stops at the block's left edge
            val tblRows = 2 + (if (longTopCount > 0) 1 else 0)
            val tblBottomEst = tblTop + cfg.sectionLabelTextSize * 0.8f + maxOf(cfg.tableHeaderHeight, cfg.tableTextSize * 2.3f) + tblRows * maxOf(cfg.tableRowHeight, cfg.tableTextSize * 2.0f)
            val tblWidth = if (tblBottomEst > blockTopLeft.y && blockTopLeft.x > margin * 3) blockTopLeft.x - margin * 2 else w - 2 * margin

            // Centre spacing of n bars laid cover to cover: (dimension - 2 cover) / (n - 1), the same span the length column uses. The old
            // dimension / (n - 1) over-stated it (131 mm for 17 bars over 2100 mm where the design is 125 mm, i.e. less steel than required).
            fun spanSpacing(dimMm: Double, n: Int): Int = if (n > 1) ((dimMm - 2.0 * cover) / (n - 1)).toInt() else (dimMm - 2.0 * cover).toInt()
            val longSpacing = spanSpacing(widMm, longBottomCount)
            val transSpacing = spanSpacing(lenMm, transBottomCount)
            val topSpacing = spanSpacing(widMm, longTopCount)

            // "Cut" is the fabrication length the sheet's own schedule prints: the bar's path with its 90 degree bend
            // deductions taken off, from the same Detailing.cutLength the DXF panel uses. "Len." stays the design length
            // (cover to cover), because that is what the design states and what the bar's anchorage is judged on; the two
            // are printed side by side rather than one replacing the other, and the note under the table says which is which.
            val headers = listOf("No.", "Dir.", "Dia", "Qty", "Spc", "Len. mm", "Cut mm")  // short headers: the table is narrowed beside the sheet block; Dia, Spc, Len and Cut are in mm
            // Seven columns over the same width: the six that were there keep their proportions and the new one takes
            // the remainder, so the table still fits whatever width the sheet block leaves it.
            val colWidths = listOf(
                tblWidth * 0.08f, tblWidth * cfg.tableHeightFraction, tblWidth * 0.14f,
                tblWidth * 0.14f, tblWidth * 0.20f, tblWidth * cfg.tableHeightFraction
            ).map { it * 0.86f } + (tblWidth * 0.14f)
            val topLenMm = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lenMm, cover)
            val topHookMm = com.civileg.app.domain.calculations.utils.CombinedTopBar.hookMm(longTopDia, footingThickness, cover)
            val topLengthText = topLenMm.toInt().toString() + if (topHookMm > 0.0) "+" + topHookMm.toInt() else ""
            // The cut length of a bar: the path the sheet draws, less its bend deductions. One helper, so the screen and
            // the exported sheet cannot print two different cutting lengths for the same bar.
            fun cutMmOf(straightMm: Double, hookMm: Double, diaMm: Double): Int {
                val path = if (hookMm > 0.0) listOf(0.0 to 0.0, straightMm to 0.0, straightMm to -hookMm)
                else listOf(0.0 to 0.0, straightMm to 0.0)
                return com.civileg.app.utils.ElementDxfDrawings.Detailing.cutLength(path, diaMm).toInt()
            }
            val longBotStraight = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lenMm, cover)
            val transBotStraight = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(widMm, cover)
            val rows = buildList {
                add(listOf("\u2460", "Long.bot", longBottomDia.toInt().toString(), longBottomCount.toString(), longSpacing.toString(), longBotStraight.toInt().toString(), cutMmOf(longBotStraight, 0.0, longBottomDia).toString()))
                add(listOf("\u2461", "Trans.bot", transBottomDia.toInt().toString(), transBottomCount.toString(), transSpacing.toString(), transBotStraight.toInt().toString(), cutMmOf(transBotStraight, 0.0, transBottomDia).toString()))
                if (longTopCount > 0) {
                    // cover to cover + one hook: CombinedTopBar sources both, so the cut follows the hook it states.
                    add(listOf("\u2462", "Long.top", longTopDia.toInt().toString(), longTopCount.toString(), topSpacing.toString(), topLengthText, cutMmOf(topLenMm, topHookMm, longTopDia).toString()))
                }
            }

            // sizes follow the text size (text is density-scaled, cfg row heights are not)
            val tblRowH = maxOf(cfg.tableRowHeight, cfg.tableTextSize * 2.0f)
            val tblHeadH = maxOf(cfg.tableHeaderHeight, cfg.tableTextSize * 2.3f)
            drawReinforcementTable(
                x = tblLeft, y = tblTop + cfg.sectionLabelTextSize * 0.8f,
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
            // One note block under the table, starting below the rows that are drawn whichever rows those are: the top-row
            // source statement and the sentences for the rows the design does not hold share it, so a design with no top
            // row still prints its sentence where the table ends.
            val noteStartY = tblTop + cfg.sectionLabelTextSize * 0.8f + tblHeadH + rows.size * tblRowH + cfg.tableTextSize * 1.6f
            // wrap to the table width so the notes never run under the sheet block (about 0.52 em per character)
            val maxChars = maxOf(12, (tblWidth / (cfg.tableTextSize * 0.52f)).toInt())
            var noteY = noteStartY
            // Two length columns are two different facts, and a table that prints both without saying which is which
            // invites the reader to take the wrong one to the cutter.
            wrapNote(
                "Len. is the bar cover to cover, the length the design states. Cut. is that path with its 90 degree bend " +
                    "deductions taken off, as the exported sheet's schedule prints it; it excludes the bend arc, so it is " +
                    "not a fabrication length on its own.",
                maxChars
            ).forEach { line ->
                drawTextAnnotated(line, tblLeft, noteY, textColor, cfg.tableTextSize)
                noteY += cfg.tableTextSize * 1.3f
            }
            if (longTopCount > 0) {
                // Source and bend statement for the top length (same text family as the PDF footnote and the DXF sheet).
                // The table number prints only on an ECP design: the title above already names the
                // selected code, and an ECP table under an ACI title names the wrong page.
                val topLengthSource = if (designCode == DesignCode.ECP) "Src: ECP 203 Table 4-7; the design reference."
                    else "Src: -; the design reference."
                val noteLines = wrapNote("\u2462 = cover to cover + one 90\u00b0 hook (12\u03c6, length after the +), no cut-off. $topLengthSource No bend arc; not for fabrication.", maxChars)
                noteLines.forEach { line ->
                    drawTextAnnotated(line, tblLeft, noteY, textColor, cfg.tableTextSize)
                    noteY += cfg.tableTextSize * 1.3f
                }
            }
            // A row the design does not hold is stated here, under the table that would have carried it: the screen is
            // read before the PDF, and a blank line reads as an omission rather than as a fact about the design.
            if (!col2Recorded) {
                wrapNote(
                    "COLUMN 2: SIZE NOT RECORDED IN THIS DESIGN. No second column is drawn: the footing was designed on one " +
                        "column's dimensions and a drawing cannot say which one the second column has.",
                    maxChars
                ).forEach { line ->
                    drawTextAnnotated(line, tblLeft, noteY, textColor, cfg.tableTextSize)
                    noteY += cfg.tableTextSize * 1.3f
                }
            }
            refusalNotes.forEach { note ->
                wrapNote(note, maxChars).forEach { line ->
                    drawTextAnnotated(line, tblLeft, noteY, textColor, cfg.tableTextSize)
                    noteY += cfg.tableTextSize * 1.3f
                }
            }
        } // end reinforcement table

        drawNorthArrow(
            x = w - cfg.margin * 2.5f,  // above the sheet block, right of the table (it used to sit on the last table cell)
            y = blockTopLeft.y - cfg.annotationTextSmall * 2.4f,
            size = cfg.annotationTextSmall * 1.4f
        )
    }
}

/* wrapNote lives beside the sheet block text, in DrawingResultSummary.kt. */
