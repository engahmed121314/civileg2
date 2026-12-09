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
import androidx.compose.ui.graphics.drawscope.Stroke
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.drawings.DrawingColorDefaults
import kotlin.math.*

/**
 * Professional Pile Foundation Engineering Drawing.
 * Renders:
 *  - Pile group plan view with spacing and cap outline
 *  - Pile cross-section with reinforcement
 *  - Side elevation showing pile embedded in soil with soil layers
 *  - Pile cap section with rebar
 *  - Reinforcement schedule table
 *
 * Uses shared [DrawingColors] and [DrawingUtils] extensions.
 */
@Composable
fun ProfessionalPileDrawing(
    pileDiameter: Double,          // mm
    pileLength: Double,            // m
    numberOfPiles: Int,
    pileSpacing: Double,           // mm
    pattern: String,               // "2x2", "3x3", etc.
    capWidth: Double,              // mm
    capLength: Double,             // mm
    capThickness: Double,          // mm
    columnWidth: Double,           // mm
    columnLength: Double,          // mm
    longitBars: Int,
    longitDia: Int,                // mm
    tiesDia: Int,                  // mm
    tiesSpacing: Int,              // mm
    capRebarDia: Int,              // mm
    capRebarCount: Int,
    soilType: String,
    /** Clear cover the pile section was detailed to, mm; 0 = not recorded, and then no bar ring is drawn. */
    cover: Double = 0.0,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    // Pile and cap dimensions must be positive; zero/NaN produces invalid geometry.
    // InputGuard raises IllegalArgumentException on invalid input (ADR-010).
    InputGuard.positive("pileDiameter", pileDiameter)
    InputGuard.positive("pileLength", pileLength)
    InputGuard.positive("pileSpacing", pileSpacing)
    InputGuard.positive("capWidth", capWidth)
    InputGuard.positive("capThickness", capThickness)
    // The cover comes off the result. A result that does not record one carries 0, and the section then draws
    // no bar ring: a ring placed at 75 mm would be a drawing of a cover nobody entered.
    InputGuard.nonNegative("cover", cover)

    // ── Code-reference annotation ──────────────────────────────────────────
    // ECP 203: pile capacity per ECP 202, shaft resistance fs
    // ACI 318:  Chapter 18 — soil-structure interaction, φ = 0.70
    // SBC 304: adopts ACI pile provisions with SBC SRS factors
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
        val C = DrawingColorDefaults

        // Color palette
        val concreteFill = Color(0xFF3D3D3D)
        val concreteStroke = Color(0xFF6B6B6B)
        val pileStroke = Color(0xFF9E9E9E)
        val capStroke = Color(0xFFBDBDBD)
        val rebarColor = C.RebarBlue
        val stirrupColor = C.StirrupPurple
        val dimColor = C.ExtensionGray
        val textColor = C.DimensionWhite
        val soilColor = C.SoilBrown
        val soilHatchColor = C.SoilBrown.copy(alpha = 0.7f)
        val waterColor = C.WaterBlue.copy(alpha = 0.3f)
        val bearingLayerColor = Color(0xFF5D4037)
        val safeColor = C.SafeGreen
        val unsafeColor = C.UnsafeRed
        val headerBg = Color(0x55333333)
        val columnFill = Color(0xFF555555)
        val columnStroke = Color(0xFF333333)
        val tableHeaderBg = Color(0x55333333)

        // ── Safety coercions ──────────────────────────────
        val safeDia = pileDiameter.coerceAtLeast(100.0)
        val safeSpacing = pileSpacing.coerceAtLeast(200.0)
        val safeCapW = capWidth.coerceAtLeast(300.0)
        val safeCapL = capLength.coerceAtLeast(300.0)
        val safeCapT = capThickness.coerceAtLeast(200.0)
        val safeColW = columnWidth.coerceAtLeast(100.0)
        val safeColL = columnLength.coerceAtLeast(100.0)

        // ── Parse pattern ─────────────────────────────────
        val (nCols, nRows) = try {
            val parts = pattern.lowercase().split("x")
            if (parts.size == 2) Pair(parts[0].trim().toInt().coerceAtLeast(1), parts[1].trim().toInt().coerceAtLeast(1))
            else when {
                numberOfPiles <= 1 -> Pair(1, 1)
                numberOfPiles <= 4 -> Pair(2, 2)
                numberOfPiles <= 6 -> Pair(3, 2)
                numberOfPiles <= 9 -> Pair(3, 3)
                else -> Pair(4, 4)
            }
        } catch (_: Exception) { Pair(2, 2) }

        val margin = cfg.margin
        val scale = 0.3f  // drawing scale factor for mm to px

        // ══════════════════════════════════════════════════
        // HEADER
        // ══════════════════════════════════════════════════
        drawRect(color = headerBg, topLeft = Offset(0f, 0f), size = Size(w, cfg.headerHeight))
        drawTextAnnotated(
            "PILE FOUNDATION DETAIL — $pattern (${numberOfPiles} piles)",
            w / 2f, cfg.headerHeight * 0.65f, textColor, cfg.headerTextSize, center = true, bold = true
        )

        // ── Layout zones (viewMode-aware) ─────────────────
        val planLeft: Float
        val planTop: Float
        val planMaxW: Float
        val planMaxH: Float

        val secLeft: Float
        val secTop: Float
        val secMaxSize: Float

        val elevTop: Float
        val elevLeft: Float
        val elevW: Float
        val elevH: Float

        val tblLeft: Float
        val tblTop: Float
        val tblW: Float

        val headerH = cfg.headerHeight + 12f
        val startTop = headerH + 16f

        when (viewMode) {
            1 -> { // Plan View
                planLeft = margin + 20f
                planTop = startTop + 10f
                planMaxW = w - 2 * margin - 40f
                planMaxH = h * 0.82f
                secLeft = 0f; secTop = 0f; secMaxSize = 0f
                elevTop = 0f; elevLeft = 0f; elevW = 0f; elevH = 0f
                tblLeft = 0f; tblTop = 0f; tblW = 0f
            }
            2 -> { // Section View
                planLeft = 0f; planTop = 0f; planMaxW = 0f; planMaxH = 0f
                secLeft = margin + 20f
                secTop = startTop + 10f
                secMaxSize = min(w - 2 * margin - 40f, h * 0.82f)
                elevTop = 0f; elevLeft = 0f; elevW = 0f; elevH = 0f
                tblLeft = 0f; tblTop = 0f; tblW = 0f
            }
            3 -> { // Elevation & Table View
                planLeft = 0f; planTop = 0f; planMaxW = 0f; planMaxH = 0f
                secLeft = 0f; secTop = 0f; secMaxSize = 0f
                elevTop = startTop + 10f
                elevLeft = margin + 20f
                elevW = w * 0.54f - (margin + 20f) - margin  // stop left of the table (tblLeft) with a gap
                elevH = h * 0.82f
                tblLeft = w * 0.54f
                tblTop = startTop + 10f
                tblW = w * 0.42f
            }
            else -> { // All (0)
                planLeft = margin + 40f
                planTop = startTop + 10f
                planMaxW = w * 0.52f - (margin + 40f) - margin  // stop left of the section (secLeft) with a gap
                planMaxH = h * 0.36f
                secLeft = w * 0.52f
                secTop = startTop + 10f
                secMaxSize = min(w * 0.44f, h * 0.36f)
                elevTop = planTop + planMaxH + 40f
                elevLeft = margin + 40f
                elevW = w * 0.52f - (margin + 40f) - margin  // stop left of the table (tblLeft) with a gap
                elevH = h * 0.42f
                tblLeft = w * 0.52f
                tblTop = elevTop
                tblW = w * 0.44f
            }
        }

        if (viewMode == 0) {
            // zone titles are drawn once per zone below (no combined/separator labels: they overprinted)
        } else if (viewMode == 1) {
            drawZoneLabel(margin, planTop + 4f, "PLAN VIEW", cfg)
        } else if (viewMode == 2) {
            drawZoneLabel(margin, secTop + 4f, "PILE CROSS-SECTION", cfg)
        } else if (viewMode == 3) {
            drawZoneLabel(margin, elevTop + 4f, "ELEVATION & SCHEDULE", cfg)
        }

        // ══════════════════════════════════════════════════
        // PLAN VIEW
        // ══════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 1) {
            drawTextAnnotated("PLAN", planLeft, planTop - 4f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            // Scale plan to fit
            val planScaleX = planMaxW / safeCapL
            val planScaleY = planMaxH / safeCapW
            val pScale = min(planScaleX, planScaleY) * 0.8f

            val capDrawL = (safeCapL * pScale).toFloat()
            val capDrawW = (safeCapW * pScale).toFloat()
            val pCenterX = (planLeft + planMaxW / 2f).toFloat()
            val pCenterY = (planTop + planMaxH / 2f + 4f).toFloat()
            val capLeft = pCenterX - capDrawL / 2f
            val capTop = pCenterY - capDrawW / 2f

            // Cap outline
            drawRect(
                color = concreteFill,
                topLeft = Offset(capLeft, capTop),
                size = Size(capDrawL, capDrawW)
            )
            drawHatchPattern(
                capLeft, capTop, capDrawL, capDrawW,
                spacing = 14f, angleDeg = 45f, color = Color(0x55AAAAAA)
            )
            drawRect(
                color = capStroke,
                topLeft = Offset(capLeft, capTop),
                size = Size(capDrawL, capDrawW),
                style = Stroke(width = 2.5f)
            )

            // Pile circles in plan
            val pileR = (safeDia / 2.0 * pScale).toFloat().coerceAtLeast(4f)
            for (r in 0 until nRows) {
                for (c in 0 until nCols) {
                    val px = capLeft + (if (nCols > 1) capDrawL * (c + 0.5f) / nCols else capDrawL / 2f)
                    val py = capTop + (if (nRows > 1) capDrawW * (r + 0.5f) / nRows else capDrawW / 2f)
                    drawCircle(color = Color(0xFF555555), radius = pileR, center = Offset(px, py))
                    drawCircle(color = pileStroke, radius = pileR, center = Offset(px, py), style = Stroke(width = 1.5f))
                    // Cross mark for pile
                    drawLine(Color(0xFF777777), Offset(px - pileR * 0.6f, py - pileR * 0.6f), Offset(px + pileR * 0.6f, py + pileR * 0.6f), 0.8f)
                    drawLine(Color(0xFF777777), Offset(px - pileR * 0.6f, py + pileR * 0.6f), Offset(px + pileR * 0.6f, py - pileR * 0.6f), 0.8f)
                }
            }

            // Column outline in plan
            val colDrawW = (safeColL * pScale).toFloat()
            val colDrawD = (safeColW * pScale).toFloat()
            drawRect(
                color = columnFill,
                topLeft = Offset(pCenterX - colDrawW / 2f, pCenterY - colDrawD / 2f),
                size = Size(colDrawW, colDrawD)
            )
            drawRect(
                color = columnStroke,
                topLeft = Offset(pCenterX - colDrawW / 2f, pCenterY - colDrawD / 2f),
                size = Size(colDrawW, colDrawD),
                style = Stroke(width = 1.5f)
            )
            drawHatchPattern(
                pCenterX - colDrawW / 2f, pCenterY - colDrawD / 2f,
                colDrawW, colDrawD, spacing = 5f, angleDeg = -45f, color = Color(0x66666666)
            )

            // Cap dimension lines
            // Dimension text is drawn here, off-centre: the centred helper text sat on the section markers A.
            drawHorizontalDimension(capLeft, capLeft + capDrawL, capTop - 2f, "", dimColor, cfg.valueLabelTextSize, offset = -12f)
            drawTextAnnotated("L=${safeCapL.toInt()}", capLeft + capDrawL * 0.25f, capTop - 2f - 12f - 4f, dimColor, cfg.valueLabelTextSize, center = true)
            drawVerticalDimension(capTop, capTop + capDrawW, capLeft - 2f, "W=${safeCapW.toInt()}", dimColor, cfg.valueLabelTextSize, offset = -14f)

            // Spacing dimension between two adjacent piles
            if (nCols > 1) {
                val p1x = capLeft + capDrawL * 0.5f / nCols
                val p2x = capLeft + capDrawL * 1.5f / nCols
                drawHorizontalDimension(p1x, p2x, capTop + capDrawW + 2f, "", dimColor, cfg.annotationTextSmall, offset = 10f)
                val sTxt = "s=${safeSpacing.toInt()}"
                drawTextAnnotated(sTxt, p1x - 8f - sTxt.length * cfg.annotationTextSmall * 0.55f, capTop + capDrawW + 2f + 10f + cfg.annotationTextSmall * 0.4f, dimColor, cfg.annotationTextSmall)
            }

            // Section cut line
            drawSectionCutLine(
                x1 = pCenterX, y1 = capTop - 10f,
                x2 = pCenterX, y2 = capTop + capDrawW + 2f,
                label = "A", color = C.SectionLine
            )
        }

        // ══════════════════════════════════════════════════
        // CROSS-SECTION VIEW
        // ══════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 2) {
            drawTextAnnotated("PILE SECTION", secLeft, secTop - 4f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            // Scale pile section to fit
            val secScale = ((secMaxSize * 0.6f) / safeDia).toFloat()
            val pileDrawR = (safeDia / 2.0 * secScale).toFloat().coerceAtLeast(20f)
            val pileCX = (secLeft + secMaxSize / 2f).toFloat()
            val pileCY = (secTop + secMaxSize / 2f + 8f).toFloat()

            // Pile circle (concrete)
            drawCircle(color = concreteFill, radius = pileDrawR, center = Offset(pileCX, pileCY))
            drawCircle(color = pileStroke, radius = pileDrawR, center = Offset(pileCX, pileCY), style = Stroke(width = 2f))

            // Concrete hatching (concentric circles)
            for (i in 1..3) {
                val hr = pileDrawR * (i / 4f)
                drawCircle(color = Color(0x33AAAAAA), radius = hr, center = Offset(pileCX, pileCY), style = Stroke(width = 0.5f))
            }

            // Longitudinal reinforcement bars, at the cover the design used.
            if (cover > 0.0) {
                val barDrawR = (longitDia / 2.0 * secScale).toFloat().coerceIn(2f, 6f)
                val coverPx = (cover * secScale).toFloat()
                val barCircleR = pileDrawR - coverPx
                for (i in 0 until longitBars) {
                    val angle = 2.0 * PI * i / longitBars
                    val bx = (pileCX + (barCircleR * cos(angle))).toFloat()
                    val by = (pileCY + (barCircleR * sin(angle))).toFloat()
                    drawRebarCircle(bx, by, longitDia.toFloat(), secScale * 0.5f, rebarColor)
                }

                // Ties (stirrup)
                val tieR = barCircleR + barDrawR + 2f
                drawCircle(color = stirrupColor, radius = tieR, center = Offset(pileCX, pileCY), style = Stroke(width = 1.2f))
            }

            // Diameter dimension
            drawHorizontalDimension(
                pileCX - pileDrawR, pileCX + pileDrawR, pileCY + pileDrawR + 2f,
                "Ø${safeDia.toInt()}", dimColor, cfg.dimTextSize, offset = 10f
            )

            // Rebar label: wrapped on 3 short lines and clamped inside the sheet
            // (one long line was cut at the page edge and the two lines overprinted)
            val lblSize = cfg.valueLabelTextSize
            val lblLines = listOf("${longitBars}Ø$longitDia", "ties Ø$tiesDia", "@$tiesSpacing")
            val lblW = lblLines.maxOf { it.length } * lblSize * 0.6f
            val lblX = min(pileCX + pileDrawR + 14f, w - margin * 0.5f - lblW)
            lblLines.forEachIndexed { i, t ->
                drawTextAnnotated(
                    t, lblX, pileCY - lblSize * 0.4f + i * lblSize * 1.3f,
                    if (i == 0) rebarColor else stirrupColor, lblSize, bold = (i == 0)
                )
            }
        }

        // ══════════════════════════════════════════════════
        // ELEVATION / SIDE VIEW
        // ══════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 3) {
            drawTextAnnotated("SECTION A-A", elevLeft, elevTop - 4f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            // Convert mm to meters to match pileLength (in meters)
            val capThickM = safeCapT / 1000.0
            val capLenM = safeCapL / 1000.0
            val colLenM = safeColL / 1000.0
            val pileDiaM = safeDia / 1000.0

            // Pile length to drawing height
            val pileDrawLength = (elevH - 60f) * 0.65f
            val elevScale = (pileDrawLength / pileLength).toFloat()

            val eCenterX = (elevLeft + elevW / 2f).toFloat()
            val groundY = (elevTop + 30f).toFloat()

            val capDrawH = (capThickM * elevScale).toFloat().coerceIn(12f, 35f)
            val capDrawW_elev = (capLenM * elevScale).toFloat().coerceInMin(30f, elevW * 0.65f)
            val colDrawW2 = (colLenM * elevScale).toFloat().coerceInMin(12f, capDrawW_elev * 0.6f)
            val pileDrawW = (pileDiaM * elevScale).toFloat().coerceIn(10f, 30f)

            val pileTopY = groundY + capDrawH
            val pileBottomY = pileTopY + pileDrawLength

            // Ground surface line
            drawLine(dimColor, Offset(elevLeft, groundY), Offset(elevLeft + elevW, groundY), 1.5f)
            drawTextAnnotated("GL ±0.00", elevLeft + 6f, groundY - 4f, dimColor, cfg.valueLabelTextSize)

            // Soil layers
            val soilLayerH = (pileBottomY - groundY) * 0.6f
            drawRect(
                color = soilColor.copy(alpha = 0.3f),
                topLeft = Offset(elevLeft, groundY),
                size = Size(elevW, soilLayerH)
            )
            drawHatchPattern(
                elevLeft, groundY, elevW, soilLayerH,
                spacing = 10f, angleDeg = -45f, color = soilHatchColor
            )
            drawTextAnnotated(soilType.uppercase(), elevLeft + 6f, groundY + soilLayerH / 2f - 4f, soilHatchColor, cfg.dimTextSize, bold = true)

            // Bearing layer
            drawRect(
                color = bearingLayerColor.copy(alpha = 0.4f),
                topLeft = Offset(elevLeft, groundY + soilLayerH),
                size = Size(elevW, pileBottomY - groundY - soilLayerH + 10f)
            )
            drawHatchPattern(
                elevLeft, groundY + soilLayerH, elevW, pileBottomY - groundY - soilLayerH + 10f,
                spacing = 6f, angleDeg = 30f, color = Color(0x885D4037)
            )
            // two short lines so the label stays left of the pile shaft
            drawTextAnnotated("BEARING", elevLeft + 6f, groundY + soilLayerH + 14f, bearingLayerColor, cfg.dimTextSize, bold = true)
            drawTextAnnotated("STRATUM", elevLeft + 6f, groundY + soilLayerH + 14f + cfg.dimTextSize * 1.2f, bearingLayerColor, cfg.dimTextSize, bold = true)

            // Pile body
            drawRect(
                color = concreteFill,
                topLeft = Offset(eCenterX - pileDrawW / 2f, pileTopY),
                size = Size(pileDrawW, pileBottomY - pileTopY)
            )
            drawRect(
                color = pileStroke,
                topLeft = Offset(eCenterX - pileDrawW / 2f, pileTopY),
                size = Size(pileDrawW, pileBottomY - pileTopY),
                style = Stroke(width = 2f)
            )

            // Pile tip (triangle)
            drawPath(
                path = Path().apply {
                    moveTo(eCenterX - pileDrawW / 2f, pileBottomY)
                    lineTo(eCenterX, pileBottomY + 8f)
                    lineTo(eCenterX + pileDrawW / 2f, pileBottomY)
                    close()
                },
                color = concreteFill
            )

            // Pile cap
            drawRect(
                color = concreteFill,
                topLeft = Offset(eCenterX - capDrawW_elev / 2f, pileTopY - capDrawH),
                size = Size(capDrawW_elev, capDrawH)
            )
            drawRect(
                color = capStroke,
                topLeft = Offset(eCenterX - capDrawW_elev / 2f, pileTopY - capDrawH),
                size = Size(capDrawW_elev, capDrawH),
                style = Stroke(width = 2.5f)
            )

            // Column on top of cap
            val colH = 28f
            drawRect(
                color = columnFill,
                topLeft = Offset(eCenterX - colDrawW2 / 2f, pileTopY - capDrawH - colH),
                size = Size(colDrawW2, colH)
            )
            drawRect(
                color = columnStroke,
                topLeft = Offset(eCenterX - colDrawW2 / 2f, pileTopY - capDrawH - colH),
                size = Size(colDrawW2, colH),
                style = Stroke(width = 1.5f)
            )
            drawHatchPattern(
                eCenterX - colDrawW2 / 2f, pileTopY - capDrawH - colH,
                colDrawW2, colH, spacing = 4f, angleDeg = -45f, color = Color(0x66666666)
            )

            // Rebar in pile (two lines)
            val rebarOffset = pileDrawW * 0.25f
            drawLine(rebarColor, Offset(eCenterX - rebarOffset, pileTopY), Offset(eCenterX - rebarOffset, pileBottomY - 4f), 1.2f)
            drawLine(rebarColor, Offset(eCenterX + rebarOffset, pileTopY), Offset(eCenterX + rebarOffset, pileBottomY - 4f), 1.2f)

            // Pile length dimension
            drawVerticalDimension(
                pileTopY, pileBottomY, eCenterX + pileDrawW / 2f + 4f,
                "L=${pileLength.toInt()}m", dimColor, cfg.valueLabelTextSize, offset = 14f
            )

            // Cap thickness dimension
            // dimension line outside the cap edge, text unrotated beside it (the rotated helper text sat on the cap and the pile)
            drawVerticalDimension(
                pileTopY - capDrawH, pileTopY, eCenterX + capDrawW_elev / 2f + 4f,
                "", dimColor, cfg.annotationTextSmall, offset = 12f
            )
            drawTextAnnotated(
                "${safeCapT.toInt()}", eCenterX + capDrawW_elev / 2f + 4f + 12f + 10f,
                pileTopY - capDrawH / 2f + cfg.annotationTextSmall * 0.35f, dimColor, cfg.annotationTextSmall
            )

            // Load arrow at top
            val arrowX = eCenterX
            val arrowTop = pileTopY - capDrawH - colH - 16f
            drawLine(unsafeColor, Offset(arrowX, arrowTop), Offset(arrowX, arrowTop + 14f), 2f)
            drawPath(
                path = Path().apply {
                    moveTo(arrowX, arrowTop + 14f)
                    lineTo(arrowX - 4f, arrowTop + 8f)
                    lineTo(arrowX + 4f, arrowTop + 8f)
                    close()
                },
                color = unsafeColor
            )
            drawTextAnnotated("P", arrowX, arrowTop - 4f, unsafeColor, cfg.valueLabelTextSize, center = true, bold = true)
        }

        // ══════════════════════════════════════════════════
        // REINFORCEMENT SCHEDULE TABLE
        // ══════════════════════════════════════════════════
        if (viewMode == 0 || viewMode == 3) {
            drawTextAnnotated("REINFORCEMENT SCHEDULE", tblLeft, tblTop - 4f, C.ExtensionGray, cfg.dimTextSize, bold = true)

            val headers = listOf("Mark", "Description", "Dia", "Qty", "Spacing")
            val colWidths = listOf(
                tblW * 0.12f, tblW * 0.38f, tblW * 0.13f,
                tblW * 0.11f, tblW * 0.26f
            )
            val rows = listOf(
                listOf("\u2460", "Pile Long. Bars", "Ø$longitDia", "$longitBars", "-"),
                listOf("\u2461", "Pile Ties", "Ø$tiesDia", "-", "@$tiesSpacing"),
                listOf("\u2462", "Cap Bottom X", "Ø$capRebarDia", "$capRebarCount", "@200"),
                listOf("\u2463", "Cap Bottom Y", "Ø$capRebarDia", "$capRebarCount", "@200")
            )

            // sizes follow the text size (text is density-scaled, cfg row heights are not)
            val tblText = cfg.tableTextSize * 0.8f
            drawReinforcementTable(
                x = tblLeft, y = tblTop + tblText * 0.6f,
                colWidths = colWidths,
                headers = headers,
                rows = rows,
                rowHeight = maxOf(cfg.tableRowHeight, tblText * 2.0f),
                headerHeight = maxOf(cfg.tableHeaderHeight, tblText * 2.2f),
                headerBg = tableHeaderBg,
                altRowBg = Color(0x1AFFFFFF),
                textColor = textColor,
                textSize = tblText
            )
        }

        // ── Responsive title block ─────────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Pile Detail",
            designCode = codeStatus,
            right = w - cfg.margin * 0.3f,
            bottom = h - cfg.margin * 0.3f,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f
        )
    }
}
