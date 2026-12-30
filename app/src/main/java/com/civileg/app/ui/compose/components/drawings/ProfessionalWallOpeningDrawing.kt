package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

// ============================================================================
// WALL OPENING DRAWING
// Everything drawn here comes from the calc result or the user's inputs.
// Nothing decorative: no arching diagram, no diagonal corner bars, no sill bars,
// no development-length or bar-weight numbers (none has a code clause in the engine).
// Source of the design values: ECP 203 (see the "Source" column of the schedule).
// ============================================================================

/**
 * Wall opening drawing.
 *  - viewMode 0 (All):       Elevation + Section A-A + Schedule
 *  - viewMode 1 (Elevation): Wall elevation to scale
 *  - viewMode 2 (Section):   Lintel section A-A to scale
 *  - viewMode 3 (Table):     Reinforcement schedule
 *
 * [openingOffsetLeftMm] is the distance from the left end of the wall to the opening
 * (null = centered). [lintelDepthMm] is the wall strip above the opening. Stirrup and
 * mesh values of 0 mean the engine did not supply them and they are not drawn.
 */
@Composable
fun ProfessionalWallOpeningDrawing(
    wallHeightMm: Double,
    wallThicknessMm: Double,
    openingWidthMm: Double,
    openingHeightMm: Double,
    openingFromBaseMm: Double,
    wallLengthMm: Double,
    headerBarDia: Double,
    headerBarCount: Int,
    verticalBarDia: Double,
    cover: Double,
    openingOffsetLeftMm: Double? = null,
    stirrupDia: Double = 0.0,
    stirrupLegs: Int = 0,
    stirrupSpacing: Double = 0.0,
    /** Opening trim bars the engine reports (diameter, count per side); 0 means the engine reported none. */
    openingTrimDia: Double = 0.0,
    openingTrimCount: Int = 0,
    verticalMeshSpacing: Double = 0.0,
    /** اسم صف جدول 6-14 المستخدم (بالإنجليزية) كما يقرره المحرك، يُطبع بجانب رقم الجدول في صف W1. */
    verticalRowEn: String = "",
    horizontalMeshDia: Double = 0.0,
    horizontalMeshSpacing: Double = 0.0,
    /**
     * True when the face mesh is a deep beam's side reinforcement: the engine then designed it to the clause that
     * asks for it, on each face and in both directions at the clause's ratio, and the schedule says so beside the
     * table it also satisfies.
     */
    deepSideMesh: Boolean = false,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    InputGuard.positive("wallHeightMm", wallHeightMm)
    InputGuard.positive("wallThicknessMm", wallThicknessMm)
    InputGuard.positive("openingWidthMm", openingWidthMm)
    InputGuard.positive("openingHeightMm", openingHeightMm)
    InputGuard.positive("wallLengthMm", wallLengthMm)
    InputGuard.positive("cover", cover)

    val codeLabel = designCode.version
    val cfg = drawingDimensionsConfig()
    val sourced = designCode == DesignCode.ECP

    Canvas(modifier = modifier.fillMaxWidth().fillMaxSize()) {
        val W = size.width
        val H = size.height
        val C = DrawingColorDefaults
        val wallFill      = Color(0xFF4A4A4A)
        val wallStroke    = C.ConcreteTopGray
        val lintelFill    = Color(0xFF5E5E5E)
        val openingFill   = Color(0xFF1A1A2E)
        val openingStroke = Color(0xFF37474F)
        val barColor      = C.RebarBlue
        val stirrupColor  = C.StirrupPurple
        val dimColor      = C.DimensionWhite
        val hatchColor    = C.HatchColor
        val textColor     = C.DimensionWhite
        val sectionLine   = C.SectionLine

        val margin   = cfg.margin
        val headerH  = cfg.headerHeight + 10f
        val elevFrac = when (viewMode) { 1 -> 0.90f; 0 -> 0.46f; else -> 0.0f }
        val secFrac  = when (viewMode) { 2 -> 0.80f; 0 -> 0.26f; else -> 0.0f }
        val tblFrac  = when (viewMode) { 3 -> 0.90f; 0 -> 0.22f; else -> 0.0f }

        val elevTop    = headerH + 10f
        val elevBottom = elevTop + H * elevFrac
        val secTop     = if (viewMode == 0) elevBottom + H * 0.03f else headerH + 10f
        val secBottom  = secTop + H * secFrac
        val tblTop     = if (viewMode == 0) secBottom + H * 0.02f else headerH + 10f
        val tblBottom  = tblTop + H * tblFrac

        drawWallOpeningHeader(W, cfg, codeLabel, textColor)

        if (viewMode == 0) {
            drawSectionSeparator(elevBottom + H * 0.005f, W, "SECTION A-A", cfg)
            drawSectionSeparator(tblTop - H * 0.01f, W, "REINFORCEMENT SCHEDULE", cfg)
        } else if (viewMode == 1) {
            drawZoneLabel(margin, elevTop + 4f, "ELEVATION", cfg)
        } else if (viewMode == 2) {
            drawZoneLabel(margin, secTop + 4f, "SECTION A-A", cfg)
        } else if (viewMode == 3) {
            drawZoneLabel(margin, tblTop + 4f, "SCHEDULE", cfg)
        }

        val wH = wallHeightMm.coerceAtLeast(500.0)
        val wT = wallThicknessMm.coerceAtLeast(100.0)
        val oW = openingWidthMm.coerceAtLeast(200.0)
        val oH = openingHeightMm.coerceAtLeast(200.0)
        val wL = wallLengthMm.coerceAtLeast(1000.0)
        val base = openingFromBaseMm.coerceAtLeast(0.0).coerceAtMost(wH - oH - 100.0)
        val offsetMm = (openingOffsetLeftMm ?: ((wL - oW) / 2.0)).coerceIn(0.0, (wL - oW).coerceAtLeast(0.0))
        val lintelMm = (wH - base - oH).coerceAtLeast(1.0)

        // Scale: reserve a band under the wall for two dimension rows
        val dimBand = cfg.dimTextSize * 5.5f
        val availW = W - 6 * margin
        val availH = elevBottom - elevTop - 2 * margin - dimBand
        val scale = min(availW / wL.toFloat(), availH / wH.toFloat()) * 0.95f

        val wallW = wL.toFloat() * scale
        val wallH = wH.toFloat() * scale
        val wallLeft = (W - wallW) / 2f
        val wallTop = elevTop + margin
        val wallRight = wallLeft + wallW
        val wallBot = wallTop + wallH

        val openLeft = wallLeft + offsetMm.toFloat() * scale
        val openTop = wallTop + (wH - base - oH).toFloat() * scale
        val openW = oW.toFloat() * scale
        val openH = oH.toFloat() * scale
        val openRight = openLeft + openW
        val openBot = openTop + openH
        val coverPx = cover.toFloat() * scale

        // ── ELEVATION ──────────────────────────────────────────────────────
        if (viewMode == 0 || viewMode == 1) {
            val thick = cfg.strokeBold * 0.8f
            // wall panels
            drawRect(wallFill, Offset(wallLeft, wallTop), Size(openLeft - wallLeft, wallH))
            drawRect(wallFill, Offset(openRight, wallTop), Size(wallRight - openRight, wallH))
            drawRect(wallFill, Offset(openLeft, openBot), Size(openW, wallBot - openBot))
            drawHatchPattern(wallLeft, wallTop, openLeft - wallLeft, wallH, cfg.hatchSpacing, 45f, hatchColor)
            drawHatchPattern(openRight, wallTop, wallRight - openRight, wallH, cfg.hatchSpacing, 45f, hatchColor)
            drawHatchPattern(openLeft, openBot, openW, wallBot - openBot, cfg.hatchSpacing, 45f, hatchColor)
            // lintel strip (wall above the opening), no hatch so the bars read clearly
            drawRect(lintelFill, Offset(openLeft, wallTop), Size(openW, openTop - wallTop))
            // opening void
            drawRect(openingFill, Offset(openLeft, openTop), Size(openW, openH))
            drawRect(openingStroke, Offset(openLeft, openTop), Size(openW, openH),
                style = Stroke(width = thick, join = StrokeJoin.Miter))
            drawRect(wallStroke, Offset(wallLeft, wallTop), Size(wallW, wallH), style = Stroke(width = thick))

            // stirrups at the engine spacing over the opening width
            if (stirrupSpacing > 0.0) {
                val step = (stirrupSpacing * scale).toFloat().coerceAtLeast(3f)
                val top = wallTop + coverPx
                val bot = openTop - coverPx
                var sx = openLeft + coverPx
                while (sx <= openRight - coverPx + 0.1f) {
                    drawLine(stirrupColor, Offset(sx, top), Offset(sx, bot), cfg.strokeRebar * 0.5f)
                    sx += step
                }
            }
            // lintel bottom bars (engine count and diameter), one line across the opening
            if (headerBarCount > 0) {
                val barY = openTop - coverPx - ((stirrupDia + headerBarDia / 2.0) * scale).toFloat()
                drawLine(barColor, Offset(openLeft, barY), Offset(openRight, barY), cfg.strokeRebar * 1.2f, cap = StrokeCap.Butt)
            }

            // opening trim bars: the engine's diameter and count, one closed line per bar around the opening,
            // with the corner anchorage the schedule states. Drawn to a graphic size; no dimension is claimed.
            if (openingTrimCount > 0 && openingTrimDia > 0.0) {
                val barPx = (openingTrimDia * scale).toFloat().coerceAtLeast(cfg.strokeRebar)
                for (i in 0 until openingTrimCount) {
                    val inset = coverPx + barPx * (i + 0.5f)
                    drawRect(barColor,
                        Offset(openLeft - inset, openTop - inset),
                        Size(openW + 2f * inset, openH + 2f * inset),
                        style = Stroke(width = cfg.strokeRebar * 0.9f))
                }
                val hook = (barPx * 4f).coerceAtLeast(cfg.strokeRebar * 3f)
                val ci = coverPx + barPx * 0.5f
                for (sx in listOf(-1f, 1f)) {
                    for (sy in listOf(-1f, 1f)) {
                        val cx = if (sx < 0f) openLeft - ci else openRight + ci
                        val cy = if (sy < 0f) openTop - ci else openBot + ci
                        drawLine(barColor, Offset(cx, cy), Offset(cx + sx * hook, cy), cfg.strokeRebar * 0.9f)
                        drawLine(barColor, Offset(cx, cy), Offset(cx, cy + sy * hook), cfg.strokeRebar * 0.9f)
                    }
                }
                drawTextAnnotated("${openingTrimCount}T${openingTrimDia.toInt()} trim",
                    openLeft + openW / 2f, openTop + openH * 0.72f, barColor, cfg.annotationTextSmall, center = true)
            }

            // opening size, inside the void (not on any line)
            drawTextAnnotated("${oW.toInt()} x ${oH.toInt()}", openLeft + openW / 2f, openTop + openH / 2f,
                textColor, cfg.annotationTextSmall, center = true)

            // dimensions: row 1 offset (below wall), row 2 overall length, vertical on the right, base on the left
            val row1 = cfg.dimTextSize * 1.2f
            val row2 = cfg.dimTextSize * 3.4f
            if (openLeft - wallLeft > 40f) {
                drawHorizontalDimension(wallLeft, openLeft, wallBot, "${offsetMm.toInt()}",
                    dimColor, cfg.dimTextSize * 0.9f, row1, cfg)
            }
            drawHorizontalDimension(wallLeft, wallRight, wallBot, "L=${wL.toInt()}mm",
                dimColor, cfg.dimTextSize, row2, cfg)
            drawVerticalDimension(wallTop, wallBot, wallRight, "H=${wH.toInt()}mm",
                dimColor, cfg.dimTextSize, 24f, cfg)
            if (base > 50.0) {
                drawVerticalDimension(openBot, wallBot, wallLeft, "${base.toInt()}",
                    dimColor.copy(alpha = 0.8f), cfg.dimTextSize * 0.9f, -24f, cfg)
            }
            // section cut A-A through the middle of the opening, over the lintel only
            val cutX = openLeft + openW / 2f
            drawSectionCutLine(cutX, wallTop - 8f, cutX, openTop + 6f, "A", sectionLine, 11f, cfg.annotationTextSmall)
        }

        // ── SECTION A-A (lintel, to scale) ─────────────────────────────────
        if (viewMode == 0 || viewMode == 2) {
            val boxH = (secBottom - secTop) - 3f * margin
            val boxW = W * 0.34f
            val sc2 = min(boxW / wT.toFloat(), boxH / lintelMm.toFloat())
            val rw = wT.toFloat() * sc2
            val rh = lintelMm.toFloat() * sc2
            val rx = margin * 2f + (W * 0.40f - rw) / 2f
            val ry = secTop + margin
            drawRect(wallFill, Offset(rx, ry), Size(rw, rh))
            drawHatchPattern(rx, ry, rw, rh, cfg.hatchSpacing * 0.8f, 45f, hatchColor)
            drawRect(wallStroke, Offset(rx, ry), Size(rw, rh), style = Stroke(cfg.strokeBold * 0.8f))
            val cv = cover.toFloat() * sc2
            if (stirrupDia > 0.0) {
                drawRect(stirrupColor, Offset(rx + cv, ry + cv), Size(rw - 2 * cv, rh - 2 * cv),
                    style = Stroke(cfg.strokeRebar * 0.7f))
            }
            if (headerBarCount > 0) {
                val r = (headerBarDia / 2.0 * sc2).toFloat().coerceAtLeast(cfg.rebarMinRadius * 0.8f)
                val inset = cv + (stirrupDia * sc2).toFloat() + r
                val y = ry + rh - inset
                val x0 = rx + inset
                val x1 = rx + rw - inset
                for (i in 0 until headerBarCount) {
                    val x = if (headerBarCount == 1) (x0 + x1) / 2f else x0 + (x1 - x0) * i / (headerBarCount - 1)
                    drawCircle(barColor, r, Offset(x, y))
                }
            }
            drawHorizontalDimension(rx, rx + rw, ry + rh, "b=${wT.toInt()}mm", dimColor, cfg.dimTextSize * 0.9f, 14f, cfg)
            drawVerticalDimension(ry, ry + rh, rx + rw, "h=${lintelMm.toInt()}mm", dimColor, cfg.dimTextSize * 0.9f, 14f, cfg)
        }

        // ── SCHEDULE ───────────────────────────────────────────────────────
        if (viewMode == 0 || viewMode == 3) {
            val src = { text: String -> if (sourced) text else "-" }
            val rows = mutableListOf<List<String>>()
            if (headerBarCount > 0) {
                rows.add(listOf("L1", "Lintel bottom bars", "Ø${headerBarDia.toInt()}", "$headerBarCount",
                    src("ECP 203 Eq.4-1/4-9; Eq.6-30a")))
            }
            if (stirrupDia > 0.0 && stirrupSpacing > 0.0) {
                rows.add(listOf("S1", "Lintel stirrups", "Ø${stirrupDia.toInt()}", "$stirrupLegs legs @ ${stirrupSpacing.toInt()}",
                    src("Eq.4-34, Eq.4-40")))
            }
            if (openingTrimCount > 0 && openingTrimDia > 0.0) {
                rows.add(listOf("T1", "Opening trim bars, each side", "Ø${openingTrimDia.toInt()}",
                    "$openingTrimCount", src("")))
            }
            if (verticalMeshSpacing > 0.0) {
                rows.add(listOf("W1",
                    if (verticalRowEn.isEmpty()) "Wall vertical, each face"
                    else "Wall vertical, each face - $verticalRowEn" + (if (deepSideMesh) " (deep-beam side mesh)" else ""),
                    "Ø${verticalBarDia.toInt()}", "@ ${verticalMeshSpacing.toInt()}",
                    src(if (deepSideMesh) "Table 6-14, 4-2-5-2-4 item k" else "Table 6-14")))
            }
            if (horizontalMeshSpacing > 0.0) {
                rows.add(listOf("W2", if (deepSideMesh) "Wall horizontal, each face (deep-beam side mesh)"
                    else "Wall horizontal, each face", "Ø${horizontalMeshDia.toInt()}", "@ ${horizontalMeshSpacing.toInt()}",
                    src(if (deepSideMesh) "6-5-2-2-2, 4-2-5-2-4 item k" else "Clause 6-5-2-2-2")))
            }
            val tblLeft = margin
            val tblW = W - 2 * margin
            val colFr = listOf(0.07f, 0.26f, 0.08f, 0.17f, 0.42f)
            drawResponsiveReinforcementTable(
                x = tblLeft, y = tblTop + 6f,
                colWidths = colFr.map { it * tblW },
                headers = listOf("Mark", "Item", "Dia.", "No. / spacing", "Source"),
                rows = rows,
                cfg = cfg,
                headerBg = DrawingColorDefaults.TableHeaderBg,
                altRowBg = DrawingColorDefaults.TableRowAlt,
                textColor = textColor
            )
        }

        // ── Result box, north arrow, scale bar ─────────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Wall Opening Detail",
            designCode = codeLabel,
            right = W - margin * 0.3f,
            bottom = (if (viewMode == 0) tblTop else H) - margin * 0.3f,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f
        )
        drawScaleBar(
            x = margin, y = H - cfg.margin * 0.8f,
            scale = scale, realLengthMm = 1000f,
            cfg = cfg
        )
    }
}

// ============================================================================
// HEADER BAND
// ============================================================================

private fun DrawScope.drawWallOpeningHeader(
    W: Float, cfg: DrawingDimensionsConfig,
    codeLabel: String, textColor: Color
) {
    val hBg = Color(0xFF263238)
    drawRect(color = hBg, topLeft = Offset(0f, 0f), size = Size(W, cfg.headerHeight))
    drawTextAnnotated(
        "WALL OPENING  |  $codeLabel",
        W / 2f, cfg.headerHeight * 0.65f,
        textColor, cfg.headerTextSize, center = true, bold = true
    )
}
