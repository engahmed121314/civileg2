package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import kotlin.math.*

// ============================================================================
// PROFESSIONAL SOIL-STRUCTURE INTERACTION DRAWING
// v2.0 — Comprehensive Multi-View Geotechnical & Structural Engineering Drawing
// Codes: ECP 203 / ECP 202 (Soil & Foundations), ACI 318, ASCE 7-16, SBC 303/304
// ============================================================================

/**
 * Professional Soil-Structure Interaction Engineering Drawing
 *
 * Renders:
 *  - viewMode 0 (All):       Elevation (Foundation + Soil Layers + Pressure) +
 *                            Plan (Footing + Eccentricity + Kern Zone) +
 *                            Boussinesq Stress Bulb / Settlement + Stability Table
 *  - viewMode 1 (Elevation): Detailed elevation with soil stratification, P & M loads,
 *                            contact pressure trapezoid/triangle, uplift indicator
 *  - viewMode 2 (Plan & Kern): Plan view with column, center of pressure, kern diamond,
 *                            e_x eccentricity and 100% compression vs partial uplift check
 *  - viewMode 3 (Stress Bulb): Boussinesq stress isobars (0.1q to 0.9q) beneath foundation
 *  - viewMode 4 (Table):     Complete Geotechnical Capacity & Stability Table with F.S.
 */
@Composable
fun ProfessionalSoilStructureDrawing(
    foundationLengthMm: Double,
    foundationWidthMm: Double,
    foundationThicknessMm: Double,
    columnLoadKN: Double,
    momentKNm: Double,
    soilBearingCapacityKpa: Double,
    maxPressureKpa: Double,
    minPressureKpa: Double,
    averagePressureKpa: Double,
    overturningFS: Double,
    slidingFS: Double,
    bearingFS: Double,
    columnWidthMm: Double = 500.0,
    columnDepthMm: Double = 500.0,
    // No default depth: null means the user did not enter a groundwater level.
    // The elevation view renders no GWT line until a value is entered.
    waterTableDepthM: Double? = null,
    // The engine's own eccentricity, kern limit, contact state and verdict. A drawing does not form these: this one
    // divided the inputs itself and took L/6 from a length it had clamped for layout, so it could print "Safe" over
    // a design the report called unsafe. They are passed in, and the drawing prints them.
    eccentricityMm: Double = 0.0,
    kernLimitMm: Double = 0.0,
    fullContact: Boolean = false,
    bearingChecksPass: Boolean = false,
    // The English verdict. This drawing is the sheet, and the sheet is English: it used to take the engine's Arabic
    // verdict and split it on an Arabic comma to fit two lines, which put an Arabic literal in an export writer.
    verdictEn: String = "",
    viewMode: Int = 0,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── InputGuard ─────────────────────────────────────────────────────────
    InputGuard.positive("foundationLengthMm", foundationLengthMm)
    InputGuard.positive("foundationWidthMm", foundationWidthMm)
    InputGuard.positive("foundationThicknessMm", foundationThicknessMm)
    InputGuard.positive("columnLoadKN", columnLoadKN)
    InputGuard.positive("soilBearingCapacityKpa", soilBearingCapacityKpa)

    val cfg = drawingDimensionsConfig()

    Canvas(modifier = modifier.fillMaxWidth().fillMaxSize()) {
        // Too small to draw truthfully: omit rather than distort geometry.
        if (isDegenerateForDrawing()) return@Canvas
        val W = size.width
        val H = size.height

        // ── Color Palette from DrawingColorDefaults ───────────────────────
        val C = DrawingColorDefaults
        val concreteFill       = C.ConcreteFill
        val concreteStroke     = C.ConcreteTopGray
        val concreteLight      = Color(0xFF616161)
        val soilBrown          = C.SoilBrown
        val soilSandColor      = Color(0xFF795548)
        val soilClayColor      = Color(0xFF5D4037)
        val waterBlue          = C.WaterBlue
        val pressureColor      = Color(0xFF29B6F6)
        val allowableColor     = C.SafeGreen
        val unsafeColor        = C.UnsafeRed
        val warningColor       = C.WarningOrange
        val kernColor          = Color(0xFFAB47BC)
        val dimColor           = C.DimensionWhite
        val textColor          = C.DimensionWhite
        val gridColor          = C.GridLine

        // ── Layout dimensions (drawing-only; no check and no printed dimension reads these) ──
        val layoutL = foundationLengthMm.coerceAtLeast(600.0)
        val layoutW = foundationWidthMm.coerceAtLeast(600.0)
        val safeT = foundationThicknessMm.coerceAtLeast(200.0)
        val safeColW = columnWidthMm.coerceAtLeast(200.0)
        val safeColD = columnDepthMm.coerceAtLeast(200.0)

        // The layout clamp is a drawing value and nothing else: no check and no dimension reads it. `layoutL` scales
        // the geometry when a foundation is too small to draw; `foundationLengthMm` is the design.

        // ── Layout zones (viewMode-aware) ─────────────────────────────────
        val margin = cfg.margin
        val headerH = cfg.headerHeight + 10f

        // ── Header band ───────────────────────────────────────────────────
        drawSoilStructureHeader(W, cfg, textColor)

        // ── View Mode Routing ──────────────────────────────────────────────
        when (viewMode) {
            1 -> {
                // Elevation mode only: full canvas height
                drawZoneLabel(margin, headerH + 6f, "ELEVATION & SOIL STRATA", cfg)
                drawSoilStructureElevation(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    layoutL, layoutW, safeT, safeColW, safeColD,
                    columnLoadKN, momentKNm, eccentricityMm, fullContact,
                    soilBearingCapacityKpa, maxPressureKpa, minPressureKpa, averagePressureKpa,
                    waterTableDepthM,
                    concreteFill, concreteStroke, concreteLight,
                    soilBrown, soilSandColor, soilClayColor, waterBlue,
                    pressureColor, allowableColor, unsafeColor, warningColor,
                    dimColor, textColor, cfg,
                    foundationLengthMm, foundationThicknessMm
                )
            }
            2 -> {
                // Plan & Kern View: full canvas height
                drawZoneLabel(margin, headerH + 6f, "FOUNDATION PLAN & KERN ZONE", cfg)
                drawFoundationPlanKern(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    layoutL, layoutW, safeColW, safeColD,
                    eccentricityMm, kernLimitMm, fullContact, bearingChecksPass, verdictEn,
                    concreteFill, concreteStroke, kernColor, pressureColor,
                    dimColor, textColor, cfg,
                    foundationLengthMm, foundationWidthMm
                )
            }
            3 -> {
                // Stress Bulb & Settlement View
                drawZoneLabel(margin, headerH + 6f, "CONTACT PRESSURES", cfg)
                drawContactPressureSummary(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    maxPressureKpa, minPressureKpa, averagePressureKpa,
                    soilBearingCapacityKpa, eccentricityMm, kernLimitMm,
                    textColor, cfg
                )
            }
            4 -> {
                // Stability & Check Table View
                drawZoneLabel(margin, headerH + 6f, "GEOTECHNICAL STABILITY SCHEDULE", cfg)
                drawSoilStructureTable(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    maxPressureKpa, minPressureKpa, averagePressureKpa, soilBearingCapacityKpa,
                    columnLoadKN, momentKNm, layoutL,
                    overturningFS, slidingFS, bearingFS,
                    eccentricityMm, kernLimitMm, fullContact, bearingChecksPass,
                    textColor, cfg
                )
            }
            else -> {
                // viewMode 0 (All): Split into Top (Elevation & Plan side-by-side) + Bottom (Stress Bulb & Table)
                val topH = (H - headerH - margin) * 0.48f
                val botH = (H - headerH - margin) * 0.44f
                val topY = headerH + 10f
                val botY = topY + topH + 14f
                val halfW = (W - 3 * margin) / 2f

                drawSectionSeparator(botY - 7f, W, "SOIL MECHANICS & STABILITY ANALYSIS", cfg)

                // Top-Left: Elevation
                drawZoneLabel(margin, topY + 2f, "ELEVATION", cfg)
                drawSoilStructureElevation(
                    margin, topY + 12f, halfW, topH - 16f,
                    layoutL, layoutW, safeT, safeColW, safeColD,
                    columnLoadKN, momentKNm, eccentricityMm, fullContact,
                    soilBearingCapacityKpa, maxPressureKpa, minPressureKpa, averagePressureKpa,
                    waterTableDepthM,
                    concreteFill, concreteStroke, concreteLight,
                    soilBrown, soilSandColor, soilClayColor, waterBlue,
                    pressureColor, allowableColor, unsafeColor, warningColor,
                    dimColor, textColor, cfg,
                    foundationLengthMm, foundationThicknessMm
                )

                // Top-Right: Foundation Plan & Kern
                val planLeft = margin + halfW + margin
                drawZoneLabel(planLeft, topY + 2f, "KERN PLAN", cfg)
                drawFoundationPlanKern(
                    planLeft, topY + 12f, halfW, topH - 16f,
                    layoutL, layoutW, safeColW, safeColD,
                    eccentricityMm, kernLimitMm, fullContact, bearingChecksPass, verdictEn,
                    concreteFill, concreteStroke, kernColor, pressureColor,
                    dimColor, textColor, cfg,
                    foundationLengthMm, foundationWidthMm
                )

                // Bottom-Left: Stress Bulb
                drawZoneLabel(margin, botY + 2f, "PRESSURES", cfg)
                drawContactPressureSummary(
                    margin, botY + 12f, halfW, botH - 16f,
                    maxPressureKpa, minPressureKpa, averagePressureKpa,
                    soilBearingCapacityKpa, eccentricityMm, kernLimitMm,
                    textColor, cfg
                )

                // Bottom-Right: Stability Table
                val tblLeft = margin + halfW + margin
                drawZoneLabel(tblLeft, botY + 2f, "STABILITY", cfg)
                drawSoilStructureTable(
                    tblLeft, botY + 12f, halfW, botH - 16f,
                    maxPressureKpa, minPressureKpa, averagePressureKpa, soilBearingCapacityKpa,
                    columnLoadKN, momentKNm, layoutL,
                    overturningFS, slidingFS, bearingFS,
                    eccentricityMm, kernLimitMm, fullContact, bearingChecksPass,
                    textColor, cfg
                )
            }
        }

        // ── Responsive Title Block & Scale Bar ─────────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Soil-Structure Interaction",
            designCode = "Statics (code not applied)",
            right = W - margin * 0.3f,
            bottom = H - margin * 0.3f,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f
        )
        drawTextAnnotated("NTS", margin, H - cfg.margin * 0.8f, DrawingColorDefaults.DimensionWhite, cfg.annotationTextSmall)
    }
}

// ============================================================================
// 1. HEADER BAND
// ============================================================================

private fun DrawScope.drawSoilStructureHeader(
    W: Float, cfg: DrawingDimensionsConfig,
    textColor: Color
) {
    val hBg = Color(0xFF263238)
    drawRect(color = hBg, topLeft = Offset(0f, 0f), size = Size(W, cfg.headerHeight))
    drawTextAnnotated(
        "SOIL-STRUCTURE INTERACTION",
        W / 2f, cfg.headerHeight * 0.65f,
        textColor, cfg.headerTextSize, center = true, bold = true
    )
}

// ============================================================================
// 2. ELEVATION VIEW: FOUNDATION + SOIL STRATA + CONTACT PRESSURE
// ============================================================================

private fun DrawScope.drawSoilStructureElevation(
    left: Float, top: Float, width: Float, height: Float,
    layoutL: Double, layoutW: Double, safeT: Double, safeColW: Double, safeColD: Double,
    columnLoadKN: Double, momentKNm: Double, eccentricityMm: Double, fullContact: Boolean,
    soilBearingCapacityKpa: Double, maxPressureKpa: Double, minPressureKpa: Double, averagePressureKpa: Double,
    waterTableDepthM: Double?,
    concreteFill: Color, concreteStroke: Color, concreteLight: Color,
    soilBrown: Color, soilSandColor: Color, soilClayColor: Color, waterBlue: Color,
    pressureColor: Color, allowableColor: Color, unsafeColor: Color, warningColor: Color,
    dimColor: Color, textColor: Color, cfg: DrawingDimensionsConfig,
    // The design's own length and thickness, for the dimension strings. The layout values scale the picture; these
    // are what the sheet may print, because a dimension is a statement about the member.
    designLengthMm: Double, designThicknessMm: Double
) {
    // Degenerate zone (tiny/negative canvas while scrolling or off-screen): nothing safe to draw.
    if (width <= 0f || height <= 0f) return
    val scale = min(width / (layoutL * 1.35f).toFloat(), height / (safeT * 4.5f).toFloat())
    val drawL = (layoutL * scale).toFloat()
    val drawT = (safeT * scale).toFloat()
    val drawColW = (safeColW * scale).toFloat().coerceInMin(20f, drawL * 0.35f)
    val drawColH = drawT * 0.9f

    val footX = left + (width - drawL) / 2f
    val footY = top + drawColH + 20f
    val footBotY = footY + drawT

    // ── Ground level line ─────────────────────────────────────────────────
    val groundY = footY - 10f
    drawLine(
        color = Color(0xFFA1887F),
        start = Offset(left, groundY),
        end = Offset(left + width, groundY),
        strokeWidth = 2f
    )
    // Ground hatch (slant lines above ground)
    for (i in 0 until (width / 20f).toInt()) {
        val gx = left + i * 20f
        drawLine(Color(0xFFA1887F).copy(alpha = 0.5f),
            Offset(gx, groundY), Offset(gx - 8f, groundY - 6f), 1f)
    }
    drawTextAnnotated("G.L. ±0.00", left + 8f, groundY - 8f,
        textColor.copy(alpha = 0.7f), cfg.annotationTextSmall * 0.85f)

    // ── Soil Strata Layers (Below Foundation) ─────────────────────────────
    val stratum1Bot = footBotY + drawT * 1.2f
    val stratum2Bot = top + height - 30f

    // Stratum 1: Dense Sand / Gravel
    drawRect(
        color = soilSandColor.copy(alpha = 0.25f),
        topLeft = Offset(left, footBotY),
        size = Size(width, stratum1Bot - footBotY)
    )
    drawHatchPattern(left, footBotY, width, stratum1Bot - footBotY,
        cfg.hatchSpacing * 1.5f, 45f, soilSandColor.copy(alpha = 0.3f))

    // Stratum 2: Stiff Clay / Bedrock
    drawRect(
        color = soilClayColor.copy(alpha = 0.35f),
        topLeft = Offset(left, stratum1Bot),
        size = Size(width, stratum2Bot - stratum1Bot)
    )
    drawHatchPattern(left, stratum1Bot, width, stratum2Bot - stratum1Bot,
        cfg.hatchSpacing * 1.2f, -45f, soilClayColor.copy(alpha = 0.35f))

    // The strata fills are generic graphics with no borehole behind them: mark them schematic.
    drawTextAnnotated("Strata (schematic)", left + 8f, (footBotY + stratum1Bot) / 2f,
        textColor.copy(alpha = 0.6f), cfg.annotationTextSmall * 0.85f)
    drawTextAnnotated("Strata (schematic)", left + 8f, (stratum1Bot + stratum2Bot) / 2f,
        textColor.copy(alpha = 0.6f), cfg.annotationTextSmall * 0.85f)

    // ── Foundation Slab ───────────────────────────────────────────────────
    drawRect(color = concreteFill, topLeft = Offset(footX, footY), size = Size(drawL, drawT))
    drawHatchPattern(footX, footY, drawL, drawT, cfg.hatchSpacing, 45f, concreteStroke.copy(alpha = 0.5f))
    drawRect(color = concreteStroke, topLeft = Offset(footX, footY), size = Size(drawL, drawT),
        style = Stroke(cfg.strokeBold * 0.8f))

    // ── Column ────────────────────────────────────────────────────────────
    val colX = footX + (drawL - drawColW) / 2f
    val colY = footY - drawColH
    drawRect(color = concreteLight, topLeft = Offset(colX, colY), size = Size(drawColW, drawColH))
    drawRect(color = concreteStroke, topLeft = Offset(colX, colY), size = Size(drawColW, drawColH),
        style = Stroke(cfg.strokeBold * 0.8f))

    // ── Load Arrows (Axial Load P & Moment M) ─────────────────────────────
    val arrowLen = 28f
    val colCenterX = colX + drawColW / 2f
    // Downward axial load arrow
    drawLine(
        color = Color(0xFFFF5252),
        start = Offset(colCenterX, colY - arrowLen),
        end   = Offset(colCenterX, colY),
        strokeWidth = 3f, cap = StrokeCap.Round
    )
    // Arrowhead
    drawPath(Path().apply {
        moveTo(colCenterX, colY)
        lineTo(colCenterX - 5f, colY - 8f)
        lineTo(colCenterX + 5f, colY - 8f)
        close()
    }, color = Color(0xFFFF5252))
    drawTextAnnotated("P = ${columnLoadKN.toInt()} kN", colCenterX, colY - arrowLen - 6f,
        Color(0xFFFF5252), cfg.annotationTextSmall, center = true, bold = true)

    // Moment curved arrow (if M > 0)
    if (abs(momentKNm) > 0.1) {
        val arcR = drawColW * 0.6f
        val arcCenter = Offset(colCenterX + drawColW * 0.6f, colY - drawColH * 0.4f)
        val mPath = Path().apply {
            arcTo(
                androidx.compose.ui.geometry.Rect(
                    arcCenter.x - arcR, arcCenter.y - arcR,
                    arcCenter.x + arcR, arcCenter.y + arcR
                ),
                -120f, 150f, false
            )
        }
        drawPath(mPath, color = warningColor, style = Stroke(2.2f))
        drawTextAnnotated("M = ${momentKNm.toInt()} kN·m", arcCenter.x + arcR + 4f, arcCenter.y,
            warningColor, cfg.annotationTextSmall * 0.9f, bold = true)
    }

    // ── Contact Soil Pressure Diagram (Trapezoid / Triangle) ──────────────
    val maxPressureH = (height * 0.22f).coerceAtLeast(35f)
    val maxRatio = (maxPressureKpa / max(soilBearingCapacityKpa * 1.2, 1.0)).toFloat().coerceIn(0.1f, 1.0f)
    val pMaxDrawH = maxPressureH * maxRatio
    val pMinDrawH = (pMaxDrawH * (minPressureKpa / max(maxPressureKpa, 1.0))).toFloat()

    val pDiagY = footBotY + 4f
    val pPath = Path()
    val pFillPath = Path()

    if (fullContact && pMinDrawH >= 0f) {
        // Trapezoidal distribution
        pPath.moveTo(footX, pDiagY)
        pPath.lineTo(footX, pDiagY + pMaxDrawH)
        pPath.lineTo(footX + drawL, pDiagY + pMinDrawH)
        pPath.lineTo(footX + drawL, pDiagY)

        pFillPath.moveTo(footX, pDiagY)
        pFillPath.lineTo(footX, pDiagY + pMaxDrawH)
        pFillPath.lineTo(footX + drawL, pDiagY + pMinDrawH)
        pFillPath.lineTo(footX + drawL, pDiagY)
        pFillPath.close()

        drawPath(pFillPath, color = pressureColor.copy(alpha = 0.25f))
        drawPath(pPath, color = pressureColor, style = Stroke(2f))

        // Vertical pressure ordinates
        for (i in 0..6) {
            val fx = footX + drawL * (i / 6f)
            val fy = pDiagY + pMaxDrawH - (pMaxDrawH - pMinDrawH) * (i / 6f)
            drawLine(pressureColor.copy(alpha = 0.6f), Offset(fx, pDiagY), Offset(fx, fy), 1f)
            // Arrow pointing up to footing
            drawPath(Path().apply {
                moveTo(fx, pDiagY)
                lineTo(fx - 3f, pDiagY + 5f)
                lineTo(fx + 3f, pDiagY + 5f)
                close()
            }, color = pressureColor.copy(alpha = 0.6f))
        }
    } else {
        // Triangular distribution with uplift separation (e > L/6).
        // The contact length is 3(L/2 - e) and L is the DESIGN length: a footing under 600 mm is drawn at the layout
        // size, and forming this ratio on that size moved the separation point on the sheet for a design that had not
        // changed. The ratio is clamped below only so the triangle stays visible, and the clamp is a drawing value.
        val contactRatioDesign = 3.0 * (designLengthMm / 2.0 - eccentricityMm) / designLengthMm
        val contactRatioLayout = contactRatioDesign.toFloat().coerceIn(0.2f, 0.95f)
        val compDrawL = drawL * contactRatioLayout
        val sepX = footX + compDrawL

        pPath.moveTo(footX, pDiagY)
        pPath.lineTo(footX, pDiagY + pMaxDrawH)
        pPath.lineTo(sepX, pDiagY)

        pFillPath.moveTo(footX, pDiagY)
        pFillPath.lineTo(footX, pDiagY + pMaxDrawH)
        pFillPath.lineTo(sepX, pDiagY)
        pFillPath.close()

        drawPath(pFillPath, color = warningColor.copy(alpha = 0.3f))
        drawPath(pPath, color = warningColor, style = Stroke(2f))

        // Uplift / Separation dashed zone
        val dashSep = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
        drawLine(unsafeColor, Offset(sepX, pDiagY), Offset(footX + drawL, pDiagY), 2f, pathEffect = dashSep)
        drawTextAnnotated("Uplift (No Contact)", (sepX + footX + drawL) / 2f, pDiagY + 14f,
            unsafeColor, cfg.annotationTextSmall * 0.85f, center = true, bold = true)
    }

    // Allowable bearing capacity horizontal reference line
    val qAllDrawH = maxPressureH * (soilBearingCapacityKpa / max(soilBearingCapacityKpa * 1.2, 1.0)).toFloat()
    val dashAll = PathEffect.dashPathEffect(floatArrayOf(8f, 4f), 0f)
    drawLine(allowableColor, Offset(footX - 15f, pDiagY + qAllDrawH), Offset(footX + drawL + 15f, pDiagY + qAllDrawH),
        1.5f, pathEffect = dashAll)
    drawTextAnnotated("q_all = ${soilBearingCapacityKpa.toInt()} kPa", footX + drawL + 20f, pDiagY + qAllDrawH + 3f,
        allowableColor, cfg.annotationTextSmall * 0.85f, bold = true)

    // Values of q_max and q_min
    drawTextAnnotated("q_max = ${maxPressureKpa.toInt()} kPa",
        footX - 4f, pDiagY + pMaxDrawH + 14f,
        if (maxPressureKpa <= soilBearingCapacityKpa) allowableColor else unsafeColor,
        cfg.annotationTextSmall, bold = true)

    if (fullContact) {
        drawTextAnnotated("q_min = ${minPressureKpa.toInt()} kPa",
            footX + drawL - 10f, pDiagY + pMinDrawH + 14f,
            pressureColor, cfg.annotationTextSmall * 0.9f)
    }

    // The moment is entered as a magnitude and the engine takes its absolute value, so nothing on this page carries
    // which edge the resultant leans toward. The diagram draws q_max at the left edge and says so, rather than
    // implying a side it cannot know.
    drawTextAnnotated("q_max at the left edge; M entered as a magnitude",
        footX + drawL / 2f, pDiagY + pMaxDrawH + 42f,
        textColor, cfg.annotationTextSmall * 0.8f, center = true)

    // ── Dimensions ────────────────────────────────────────────────────────
    // Footing length (bottom)
    drawHorizontalDimension(
        footX, footX + drawL, pDiagY + pMaxDrawH + 24f,
        "L = ${designLengthMm.toInt()} mm", dimColor, cfg.dimTextSize * 0.85f, 16f, cfg
    )
    // Footing thickness (left)
    drawVerticalDimension(
        footY, footBotY, footX - 10f,
        "t = ${designThicknessMm.toInt()} mm", dimColor, cfg.dimTextSize * 0.85f, -20f, cfg
    )
}

// ============================================================================
// 3. PLAN VIEW & KERN (MIDDLE THIRD) DIAMOND ZONE
// ============================================================================

private fun DrawScope.drawFoundationPlanKern(
    left: Float, top: Float, width: Float, height: Float,
    layoutL: Double, layoutW: Double, safeColW: Double, safeColD: Double,
    eccentricityMm: Double, kernLimitMm: Double, fullContact: Boolean,
    // The engine's English verdict and its bearing flag: the plan states the report's conclusion, it does not form one.
    bearingChecksPass: Boolean, verdictEn: String,
    concreteFill: Color, concreteStroke: Color, kernColor: Color, pressureColor: Color,
    dimColor: Color, textColor: Color, cfg: DrawingDimensionsConfig,
    designLengthMm: Double, designWidthMm: Double
) {
    // Degenerate zone (tiny/negative canvas while scrolling or off-screen): nothing safe to draw.
    if (width <= 0f || height <= 0f) return
    val scale = min((width * 0.85f) / layoutL.toFloat(), (height * 0.75f) / layoutW.toFloat())
    val drawL = (layoutL * scale).toFloat()
    val drawW = (layoutW * scale).toFloat()
    val drawColW = (safeColW * scale).toFloat().coerceAtLeast(15f)
    val drawColD = (safeColD * scale).toFloat().coerceAtLeast(15f)

    val planX = left + (width - drawL) / 2f
    val planY = top + (height - drawW) / 2f - 10f
    val centerX = planX + drawL / 2f
    val centerY = planY + drawW / 2f

    // ── Foundation boundary ───────────────────────────────────────────────
    drawRect(color = concreteFill, topLeft = Offset(planX, planY), size = Size(drawL, drawW))
    drawHatchPattern(planX, planY, drawL, drawW, cfg.hatchSpacing * 1.5f, 45f, concreteStroke.copy(alpha = 0.3f))
    drawRect(color = concreteStroke, topLeft = Offset(planX, planY), size = Size(drawL, drawW),
        style = Stroke(cfg.strokeBold * 0.8f))

    // ── Centerlines ───────────────────────────────────────────────────────
    val dashCL = PathEffect.dashPathEffect(floatArrayOf(12f, 4f, 3f, 4f), 0f)
    drawLine(DrawingColorDefaults.CenterLine, Offset(planX - 15f, centerY), Offset(planX + drawL + 15f, centerY),
        1f, pathEffect = dashCL)
    drawLine(DrawingColorDefaults.CenterLine, Offset(centerX, planY - 15f), Offset(centerX, planY + drawW + 15f),
        1f, pathEffect = dashCL)

    // ── Kern (Diamond Middle Third Zone) ──────────────────────────────────
    // The horizontal half-width is the engine's L/6 in mm, scaled with the plan: the boundary this drawing shows is
    // the one the check uses, so a footing drawn at the layout size cannot show a kern the design does not have.
    // The vertical half-width is W/6 and no check reads it, so it is formed from the design's width for the shape.
    val kernLx = (kernLimitMm * scale).toFloat()
    val kernWy = (designWidthMm / 6.0 * scale).toFloat()

    val kernPath = Path().apply {
        moveTo(centerX, centerY - kernWy) // Top
        lineTo(centerX + kernLx, centerY) // Right
        lineTo(centerX, centerY + kernWy) // Bottom
        lineTo(centerX - kernLx, centerY) // Left
        close()
    }
    drawPath(kernPath, color = kernColor.copy(alpha = 0.25f))
    drawPath(kernPath, color = kernColor, style = Stroke(1.8f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 3f), 0f)))

    drawTextAnnotated("Kern Zone (e ≤ L/6 = ${kernLimitMm.toInt()} mm)", centerX, centerY - kernWy - 8f,
        kernColor, cfg.annotationTextSmall * 0.85f, center = true, bold = true)

    // ── Column Outline ────────────────────────────────────────────────────
    val colLeft = centerX - drawColW / 2f
    val colTop  = centerY - drawColD / 2f
    drawRect(color = Color(0xFF546E7A), topLeft = Offset(colLeft, colTop), size = Size(drawColW, drawColD))
    drawRect(color = concreteStroke, topLeft = Offset(colLeft, colTop), size = Size(drawColW, drawColD),
        style = Stroke(1.5f))

    // ── Center of Pressure (Point of resultant force P) ───────────────────
    val eDrawX = (eccentricityMm * scale).toFloat()
    val pressurePtX = centerX + eDrawX
    val pressurePtY = centerY

    // Draw eccentricity dimension bracket
    if (abs(eccentricityMm) > 1.0) {
        val bY = centerY - drawColD / 2f - 14f
        drawLine(pressureColor, Offset(centerX, bY), Offset(pressurePtX, bY), 1.2f)
        drawLine(pressureColor.copy(alpha = 0.5f), Offset(centerX, centerY), Offset(centerX, bY), 0.8f)
        drawLine(pressureColor.copy(alpha = 0.5f), Offset(pressurePtX, centerY), Offset(pressurePtX, bY), 0.8f)
        drawTextAnnotated("e = ${eccentricityMm.toInt()} mm", (centerX + pressurePtX) / 2f, bY - 4f,
            pressureColor, cfg.annotationTextSmall * 0.85f, center = true, bold = true)
    }

    // Point of Action mark
    val ptColor = if (fullContact) DrawingColorDefaults.SafeGreen else DrawingColorDefaults.UnsafeRed
    drawCircle(color = ptColor, radius = 6f, center = Offset(pressurePtX, pressurePtY))
    drawCircle(color = Color.White, radius = 2f, center = Offset(pressurePtX, pressurePtY))

    // The kern limit dimensioned on the drawing, so e can be read against it on the sheet rather than in the list.
    drawHorizontalDimension(centerX, centerX + kernLx, centerY + drawColD / 2f + 26f,
        "L/6 = ${kernLimitMm.toInt()} mm", kernColor, cfg.dimTextSize * 0.8f, 12f, cfg)

    // Status label: the engine's own verdict, in the report's words. The drawing used to phrase a conclusion here
    // ("100% Bearing Area in Compression (Safe)"), which could read Safe over a design the report called unsafe.
    val statusColor = if (bearingChecksPass) DrawingColorDefaults.SafeGreen else DrawingColorDefaults.UnsafeRed
    // The verdict sentence is long, and this zone can be half the sheet wide: split it at its own colon onto two
    // centred lines. The words, their order and their punctuation are untouched; only the line break is ours. The
    // colon is the English verdict's own punctuation - the sentence reads "Not safe: ..." or "The ... checks passed
    // only; ..." - so the break needs no character that belongs to another language.
    val verdictLines = if (verdictEn.length > 30) verdictEn.split(": ", limit = 2).let {
        if (it.size == 2) listOf(it[0] + ":", it[1]) else listOf(verdictEn)
    } else listOf(verdictEn)
    verdictLines.forEachIndexed { i, line ->
        drawTextAnnotated(line, centerX, planY + drawW + 24f + i * cfg.annotationTextSmall * 1.15f,
            statusColor, cfg.annotationTextSmall, center = true, bold = true)
    }

    // ── Dimensions ────────────────────────────────────────────────────────
    drawHorizontalDimension(planX, planX + drawL, planY + drawW + 4f,
        "L = ${designLengthMm.toInt()} mm", dimColor, cfg.dimTextSize * 0.85f, 14f, cfg)
    drawVerticalDimension(planY, planY + drawW, planX + drawL + 6f,
        "B = ${designWidthMm.toInt()} mm", dimColor, cfg.dimTextSize * 0.85f, 18f, cfg)
}

// ============================================================================
// 4. BOUSSINESQ STRESS BULB & SETTLEMENT PROFILE
// ============================================================================

private fun DrawScope.drawContactPressureSummary(
    left: Float, top: Float, width: Float, height: Float,
    maxPressureKpa: Double, minPressureKpa: Double, averagePressureKpa: Double,
    soilBearingCapacityKpa: Double, eccentricityMm: Double, kernLimitMm: Double,
    textColor: Color, cfg: DrawingDimensionsConfig
) {
    if (width <= 0f || height <= 0f) return
    val lines = listOf(
        "q_avg = P/A = ${String.format("%.1f", averagePressureKpa)} kPa",
        "q_max = ${String.format("%.1f", maxPressureKpa)} kPa",
        "q_min = ${String.format("%.1f", minPressureKpa)} kPa",
        "q_allow = ${String.format("%.1f", soilBearingCapacityKpa)} kPa",
        "e = M/P = ${String.format("%.0f", eccentricityMm)} mm",
        "L/6 = ${String.format("%.0f", kernLimitMm)} mm"
    )
    val step = cfg.annotationTextSmall * 1.8f
    lines.forEachIndexed { i, t ->
        val y = top + cfg.sectionLabelTextSize * 1.6f + step * i
        if (y < top + height) {
            drawTextAnnotated(t, left + 10f, y, textColor, cfg.annotationTextSmall, bold = i == 1)
        }
    }
}

// ============================================================================
// 5. STABILITY & CAPACITY SUMMARY TABLE
// ============================================================================

private fun DrawScope.drawSoilStructureTable(
    left: Float, top: Float, width: Float, height: Float,
    maxPressureKpa: Double, minPressureKpa: Double, averagePressureKpa: Double, soilBearingCapacityKpa: Double,
    columnLoadKN: Double, momentKNm: Double, layoutL: Double,
    overturningFS: Double, slidingFS: Double, bearingFS: Double,
    eccentricityMm: Double, kernLimitMm: Double, fullContact: Boolean,
    // The engine's bearing verdict. This schedule used to compare q_max with q_allow itself, so it could disagree
    // with the report beside it.
    bearingChecksPass: Boolean,
    textColor: Color, cfg: DrawingDimensionsConfig
) {
    // Degenerate zone (tiny/negative canvas while scrolling or off-screen): nothing safe to draw.
    if (width <= 0f || height <= 0f) return
    fun fs(v: Double) = if (v.isInfinite()) "—" else "%.2f".format(v)

    val headers = listOf("Check", "Demand", "Limit", "F.S.", "Status")
    val rows = mutableListOf(
        listOf("Bearing q_max (kPa)", String.format("%.1f", maxPressureKpa), String.format("%.1f", soilBearingCapacityKpa),
            "%.2f".format(bearingFS), if (bearingChecksPass) "SAFE ✓" else "FAIL ✗"),
        listOf("Overturning M, PL/2 (kN·m)", String.format("%.0f", abs(momentKNm)), String.format("%.0f", columnLoadKN * layoutL / 2000.0),
            fs(overturningFS), "—")
    )
    if (!slidingFS.isInfinite()) {
        rows.add(listOf("Sliding", "H", "P·tanφ", fs(slidingFS), "—"))
    }
    rows.add(listOf("Kern e, L/6 (mm)", "${eccentricityMm.toInt()}", "${kernLimitMm.toInt()}",
        "—", if (fullContact) "SAFE ✓" else "FAIL ✗"))
    rows.add(listOf("Overall stability", "—", "—", "—",
        if (bearingChecksPass && fullContact) "INCOMPLETE" else "FAIL ✗"))

    val colFracs = listOf(0.40f, 0.17f, 0.17f, 0.13f, 0.13f)
    val colWidths = colFracs.map { it * width }

    drawResponsiveReinforcementTable(
        x = left, y = top + cfg.sectionLabelTextSize * 1.4f,
        colWidths = colWidths,
        headers = headers,
        rows = rows,
        cfg = cfg,
        headerBg = DrawingColorDefaults.TableHeaderBg,
        altRowBg = DrawingColorDefaults.TableRowAlt,
        textColor = textColor
    )
}
