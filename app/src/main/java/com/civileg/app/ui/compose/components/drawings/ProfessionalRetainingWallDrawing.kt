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
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// ============================================================================
// DRAWING-SPECIFIC COLORS
// (Shared colors from DrawingColors are used directly; only unique colors here)
// ============================================================================

private val SoilFill = Color(0x668D6E63)
private val PressureOrange = Color(0xFFFF5722)
private val GroundBrown = Color(0xFFA0522D)
private val BearingBlue = Color(0xFF2196F3)

// ============================================================================
// COMPOSABLE ENTRY POINT
// ============================================================================

/**
 * Professional Retaining Wall Engineering Drawing
 * Renders cross-section, earth pressure diagram, reinforcement detail,
 * stability checks, dimension lines, and reinforcement table.
 */
@Composable
fun ProfessionalRetainingWallDrawing(
    wallHeight: Double,
    wallTopThickness: Double,
    wallBottomThickness: Double,
    baseWidth: Double,
    baseThickness: Double,
    toeLength: Double,
    heelLength: Double,
    mainRebarDia: Double,
    mainRebarSpacing: Double,
    distRebarDia: Double,
    distRebarSpacing: Double,
    baseRebarDia: Double,
    baseRebarSpacing: Double,
    /** Whether the engine placed the stem's and the base's bars; false prints an em dash, not the constructor's defaults. */
    stemPlaceable: Boolean = true,
    basePlaceable: Boolean = true,
    /** The heel top steel the design produced. 0 = the result carried none, and the table row prints a dash rather
     *  than a number: the row used to print the stem distribution mesh, which is a different quantity. */
    heelRebarDia: Double = 0.0,
    heelRebarSpacing: Double = 0.0,
    cover: Double,
    backfillAngle: Double = 30.0,
    /** The design's own ka, from the result. Null = this caller holds no design result, and the diagram prints no
     *  coefficient rather than computing a second one of its own. */
    ka: Double? = null,
    hasKey: Boolean = false,
    keyDepth: Double = 0.0,
    fsOverturning: Double = 2.0,
    fsSliding: Double = 1.5,
    maxBearingPressure: Double = 0.0,
    /** The engine's sentence when no bearing pressure exists, null when the sheet has a stress to print. */
    bearingNote: String? = null,
    /** The bearing capacity the check row was given. Null = the result carried no Bearing row, and the drawing prints
     *  the pressure without a verdict rather than judging it against a capacity of its own. */
    allowableBearingPressure: Double? = null,
    viewMode: Int = 0,
    /** The limits the check table held this wall to. Null = the result carried no such row, and the drawing prints no
     *  verdict rather than grading against a number of its own. */
    overturningLimit: Double? = null,
    slidingLimit: Double? = null,
    /** The second vertical mesh on the face opposite the design steel (ECP 203 6-5-2-6). 0 = no second mesh. */
    innerRebarDia: Double = 0.0,
    innerRebarSpacing: Double = 0.0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    // Retaining wall dimensions must be positive; zero/NaN produces invalid geometry.
    // InputGuard raises IllegalArgumentException on invalid input (ADR-010).
    InputGuard.positive("wallHeight", wallHeight)
    InputGuard.positive("wallTopThickness", wallTopThickness)
    InputGuard.positive("wallBottomThickness", wallBottomThickness)
    InputGuard.positive("baseWidth", baseWidth)
    InputGuard.positive("baseThickness", baseThickness)
    InputGuard.positive("cover", cover)

    // ── Code-reference annotation ──────────────────────────────────────────
    // ECP 203: active Ka = tan²(45-φ/2), FS_ot ≥ 1.5, FS_sl ≥ 1.5
    // ACI 318:  Chapter 11 — cantilever retaining walls, factored earth pressure
    // SBC 304: adopts ACI provisions with SBC load factors on earth loads
    val codeLabel = designCode.version  // e.g. "ECP 203"
    // ── Responsive config ──────────────────────────────────────────────────
    val cfg = drawingDimensionsConfig()

    Canvas(
        modifier = modifier.fillMaxSize()
    ) {
        val cw = size.width
        val ch = size.height

        // ── Layout (adjusted per viewMode) ──
        val mainLeft = cfg.margin * 2f
        val mainRight = cw - cfg.margin * 2f
        val mainTop = cfg.margin
        val mainBottom = when (viewMode) {
            1 -> ch * 0.90f  // Section only: fill most of canvas
            else -> ch * 0.45f
        }

        // ── Scaling ──
        val totalH = wallHeight + baseThickness + (if (hasKey) keyDepth else 0.0)
        val scaleX = (mainRight - mainLeft) / baseWidth.toFloat()
        val scaleY = (mainBottom - mainTop) / totalH.toFloat()
        val scale = min(scaleX, scaleY) * 0.85f

        val drawH = wallHeight.toFloat() * scale
        val drawTopT = wallTopThickness.toFloat() * scale
        val drawBotT = wallBottomThickness.toFloat() * scale
        val drawBaseW = baseWidth.toFloat() * scale
        val drawBaseT = baseThickness.toFloat() * scale
        val drawToe = toeLength.toFloat() * scale
        val drawHeel = heelLength.toFloat() * scale
        val drawKeyD = keyDepth.toFloat() * scale
        val drawKeyW = drawBotT * 0.6f
        val coverPx = cover.toFloat() * scale
        val tanAngle = tan(Math.toRadians(backfillAngle)).toFloat()

        // ── Positioning ──
        // Stem front (toe-side) face is vertical and starts at the toe junction, so the stem
        // spans [toe, toe + stem base thickness] and the heel soil starts at its back face;
        // toe + tBase + heel then equals the base width, matching the engines.
        val baseLeft = mainLeft + (mainRight - mainLeft - drawBaseW) / 2f
        val stemTopLeftX = baseLeft + drawToe
        val baseRight = baseLeft + drawBaseW
        val stemTop = mainTop + cfg.margin * 0.5f
        val baseTop = stemTop + drawH
        val baseBottom = baseTop + drawBaseT

        // ── Combined section indicator ──
        if (viewMode == 0) {
            drawCombinedSectionLabel(
                y = cfg.margin * 0.5f,
                width = cw,
                sections = listOf("Section", "Pressure", "Reinforcement"),
                cfg = cfg
            )
        }

        // ── Draw layers ──
        // Zone 1: Wall Section (viewMode 0 or 1)
        if (viewMode == 0 || viewMode == 1) {
            drawZoneLabel(mainLeft, mainTop - cfg.margin * 0.3f, "WALL SECTION", cfg)
            // 1. Backfill soil
            drawBackfillSoil(baseRight, stemTop, drawHeel, drawH, tanAngle, cw, baseTop)

            // 2. Wall cross-section
            drawWallCrossSection(
                stemTopLeftX, stemTop, drawH, drawTopT, drawBotT,
                baseLeft, baseTop, drawBaseW, drawBaseT,
                drawToe, drawHeel, hasKey, drawKeyD, drawKeyW
            )

            // 5. Dimension lines (using shared DrawingUtils)
            drawDimensions(
                stemTopLeftX, stemTop, drawH, drawTopT, drawBotT,
                baseLeft, baseTop, baseBottom, drawBaseW, drawBaseT,
                drawToe, drawHeel, coverPx,
                wallHeight, wallTopThickness, wallBottomThickness,
                baseWidth, baseThickness, toeLength, heelLength, cover
            )
        }

        if (viewMode == 0) {
            drawSectionSeparator(
                y = mainBottom + cfg.margin * 0.5f,
                width = cw,
                label = "PRESSURE",
                cfg = cfg
            )
        }

        // Zone 2: Earth Pressure diagram (viewMode 0 or 2)
        if (viewMode == 0 || viewMode == 2) {
            drawZoneLabel(cw * 0.55f, mainTop - cfg.margin * 0.3f, "EARTH PRESSURE - SCHEMATIC", cfg)
            drawEarthPressureDiagram(
                stemTopLeftX, stemTop, drawH, drawTopT, drawBotT, ka
            )
        }

        if (viewMode == 0) {
            drawSectionSeparator(
                y = ch * 0.62f,
                width = cw,
                label = "REINFORCEMENT",
                cfg = cfg
            )
        }

        // Zone 3: Reinforcement + Stability + Table (viewMode 0 or 3)
        if (viewMode == 0 || viewMode == 3) {
            drawZoneLabel(mainLeft, ch * 0.62f + cfg.margin * 0.3f, "REINFORCEMENT", cfg)
            // 3. Reinforcement
            drawReinforcementDetail(
                stemTopLeftX, stemTop, drawH, drawTopT, drawBotT,
                baseLeft, baseTop, baseBottom, drawBaseW, drawBaseT,
                drawToe, drawHeel, coverPx, cover, scale,
                mainRebarDia, mainRebarSpacing,
                distRebarDia, distRebarSpacing,
                baseRebarDia, baseRebarSpacing,
                innerRebarDia, innerRebarSpacing
            )

            // 6. Stability checks visual
            drawStabilityChecks(
                ch, baseLeft, baseBottom, drawBaseW, drawBaseT, drawH,
                stemTop, wallHeight,
                fsOverturning, fsSliding, maxBearingPressure, allowableBearingPressure, bearingNote,
                overturningLimit, slidingLimit
            )

            // 7. Reinforcement table (using shared DrawingUtils)
            drawReinforcementTable(
                cw, ch, mainRebarDia, mainRebarSpacing,
                distRebarDia, distRebarSpacing,
                heelRebarDia, heelRebarSpacing,
                baseRebarDia, baseRebarSpacing, wallHeight,
                innerRebarDia, innerRebarSpacing,
                stemPlaceable, basePlaceable
            )
        }

        // ── Responsive title block ──
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Retaining Wall Detail",
            designCode = codeLabel,
            right = cw - cfg.margin,
            bottom = ch - cfg.margin,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f
        )
    }
}

// ============================================================================
// 1. BACKFILL SOIL
// ============================================================================

/**
 * The same drawing, from the argument set a caller assembled outside Compose.
 *
 * This overload exists so the arguments can be decided and asserted away from the Composable: [retainingWallDrawingArgs]
 * fills [RetainingWallDrawingArgs] from a design result, a test can call it, and this function does nothing but hand the
 * values on. It carries no key argument at all - the type it reads has no such field - so no caller of it can draw a
 * shear key the design did not produce.
 */
@Composable
fun ProfessionalRetainingWallDrawing(
    args: RetainingWallDrawingArgs,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    ProfessionalRetainingWallDrawing(
        wallHeight = args.wallHeight,
        wallTopThickness = args.wallTopThickness,
        wallBottomThickness = args.wallBottomThickness,
        baseWidth = args.baseWidth,
        baseThickness = args.baseThickness,
        toeLength = args.toeLength,
        heelLength = args.heelLength,
        mainRebarDia = args.mainRebarDia,
        mainRebarSpacing = args.mainRebarSpacing,
        distRebarDia = args.distRebarDia,
        distRebarSpacing = args.distRebarSpacing,
        baseRebarDia = args.baseRebarDia,
        baseRebarSpacing = args.baseRebarSpacing,
        stemPlaceable = args.stemPlaceable,
        basePlaceable = args.basePlaceable,
        cover = args.cover,
        backfillAngle = args.backfillAngle,
        ka = args.ka,
        fsOverturning = args.fsOverturning,
        fsSliding = args.fsSliding,
        maxBearingPressure = args.maxBearingPressure,
        bearingNote = args.bearingNote,
        allowableBearingPressure = args.allowableBearingPressure,
        viewMode = args.viewMode,
        overturningLimit = args.overturningLimit,
        slidingLimit = args.slidingLimit,
        innerRebarDia = args.innerRebarDia,
        innerRebarSpacing = args.innerRebarSpacing,
        heelRebarDia = args.heelRebarDia,
        heelRebarSpacing = args.heelRebarSpacing,
        designCode = args.designCode,
        resultSummary = resultSummary,
        modifier = modifier
    )
}

private fun DrawScope.drawBackfillSoil(
    baseRight: Float, stemTop: Float,
    drawHeel: Float, drawH: Float,
    tanAngle: Float, cw: Float, baseTop: Float
) {
    // Soil behind the wall
    val soilLeft = baseRight - drawHeel
    val soilRight = cw - 20f
    val soilTop = stemTop
    val soilBottom = baseTop

    // Angled backfill surface
    val surfaceDrop = (soilRight - soilLeft) * tanAngle
    val soilPath = Path().apply {
        moveTo(soilLeft, soilTop)
        lineTo(soilRight, soilTop + surfaceDrop)
        lineTo(soilRight, soilBottom)
        lineTo(soilLeft, soilBottom)
        close()
    }
    drawPath(path = soilPath, color = SoilFill)

    // Soil hatching using shared drawHatchPattern approach
    val nc = drawContext.canvas.nativeCanvas
    nc.save()
    nc.clipPath(android.graphics.Path().apply {
        moveTo(soilLeft, soilTop)
        lineTo(soilRight, soilTop + surfaceDrop)
        lineTo(soilRight, soilBottom)
        lineTo(soilLeft, soilBottom)
        close()
    })
    var hx = soilLeft - 200f
    while (hx < soilRight + 200f) {
        nc.drawLine(
            hx, soilTop - 50f, hx + 50f, soilBottom + 50f,
            android.graphics.Paint().apply {
                color = DrawingColorDefaults.SoilBrown.toArgb()
                strokeWidth = 1.2f
            }
        )
        hx += 14f
    }
    nc.restore()

    // Retained soil level line
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f)
    drawLine(
        color = GroundBrown, start = Offset(soilLeft - 30f, soilTop),
        end = Offset(soilRight + 10f, soilTop + surfaceDrop),
        strokeWidth = 2f, pathEffect = dashEffect
    )
    drawTextAnnotated("Ground Level", soilRight - 100f, soilTop + surfaceDrop - 8f, GroundBrown, 14f)
}

// ============================================================================
// 2. WALL CROSS-SECTION
// ============================================================================

private fun DrawScope.drawWallCrossSection(
    stemLeft: Float, stemTop: Float, drawH: Float,
    drawTopT: Float, drawBotT: Float,
    baseLeft: Float, baseTop: Float,
    drawBaseW: Float, drawBaseT: Float,
    drawToe: Float, drawHeel: Float,
    hasKey: Boolean, drawKeyD: Float, drawKeyW: Float
) {
    val dimWhite = DrawingColorDefaults.DimensionWhite

    // ── Base slab ──
    drawRect(color = DrawingColorDefaults.ConcreteGray,
        topLeft = Offset(baseLeft, baseTop),
        size = Size(drawBaseW, drawBaseT))
    drawRect(color = dimWhite.copy(alpha = 0.5f),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(drawBaseW, drawBaseT),
        style = Stroke(width = 1.5f))
    // Use shared drawHatchPattern for rectangular base
    drawHatchPattern(baseLeft, baseTop, drawBaseW, drawBaseT,
        spacing = 18f, angleDeg = 45f, color = DrawingColorDefaults.HatchColor)

    // 3D top shading on base
    drawRect(
        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(DrawingColorDefaults.ConcreteTopGray, DrawingColorDefaults.ConcreteGray)
        ),
        topLeft = Offset(baseLeft, baseTop),
        size = Size(drawBaseW, drawBaseT * 0.3f)
    )

    // ── Stem (trapezoidal) ──
    val stemPath = Path().apply {
        moveTo(stemLeft, stemTop)
        lineTo(stemLeft + drawTopT, stemTop)
        lineTo(stemLeft + drawBotT, stemTop + drawH)
        lineTo(stemLeft, stemTop + drawH)
        close()
    }
    drawPath(path = stemPath, color = DrawingColorDefaults.ConcreteGray)
    drawPath(path = stemPath, color = dimWhite.copy(alpha = 0.5f),
        style = Stroke(width = 1.5f))
    // Hatch for trapezoidal shape (uses clipPath - cannot use rect-based drawHatchPattern)
    drawConcreteHatchPath(stemPath)

    // 3D shading on stem
    drawPath(
        path = stemPath,
        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
            colors = listOf(DrawingColorDefaults.ConcreteSideGray, DrawingColorDefaults.ConcreteTopGray, DrawingColorDefaults.ConcreteSideGray)
        )
    )
    // Re-draw outline
    drawPath(path = stemPath, color = dimWhite.copy(alpha = 0.5f),
        style = Stroke(width = 1.5f))

    // ── Key (if present) ──
    if (hasKey && drawKeyD > 0) {
        val keyLeft = baseLeft + drawBaseW * 0.35f
        val keyPath = Path().apply {
            moveTo(keyLeft, baseTop + drawBaseT)
            lineTo(keyLeft + drawKeyW, baseTop + drawBaseT)
            lineTo(keyLeft + drawKeyW, baseTop + drawBaseT + drawKeyD)
            lineTo(keyLeft, baseTop + drawBaseT + drawKeyD)
            close()
        }
        drawPath(path = keyPath, color = DrawingColorDefaults.ConcreteSideGray)
        drawPath(path = keyPath, color = dimWhite.copy(alpha = 0.5f),
            style = Stroke(width = 1.5f))
    }

    // ── Ground line in front ──
    val groundY = baseTop + drawBaseT
    drawLine(color = GroundBrown,
        start = Offset(baseLeft - 40f, groundY),
        end = Offset(baseLeft + drawToe + 20f, groundY),
        strokeWidth = 2f)
}

// ============================================================================
// 3. REINFORCEMENT DETAIL
// ============================================================================

private fun DrawScope.drawReinforcementDetail(
    stemLeft: Float, stemTop: Float, drawH: Float,
    drawTopT: Float, drawBotT: Float,
    baseLeft: Float, baseTop: Float, baseBottom: Float,
    drawBaseW: Float, drawBaseT: Float,
    drawToe: Float, drawHeel: Float,
    coverPx: Float, coverC: Double, scale: Float,
    mainRebarDia: Double, mainRebarSpacing: Double,
    distRebarDia: Double, distRebarSpacing: Double,
    baseRebarDia: Double, baseRebarSpacing: Double,
    innerRebarDia: Double, innerRebarSpacing: Double
) {
    val stemBottom = stemTop + drawH

    // ── Main vertical bars in stem (back face — tension side) ──
    val vSpacingPx = max(mainRebarSpacing.toFloat() * scale, 18f)
    var vy = stemTop + coverPx + 8f
    while (vy < stemBottom - coverPx) {
        // Calculate wall thickness at this height (linear interpolation)
        val frac = (vy - stemTop) / drawH
        val localT = drawTopT + (drawBotT - drawTopT) * frac
        val barX = stemLeft + localT - coverPx

        drawLine(
            color = DrawingColorDefaults.RebarBlue,
            start = Offset(barX, vy),
            end = Offset(barX, min(vy + vSpacingPx * 0.7f, stemBottom - coverPx)),
            strokeWidth = 2.5f
        )
        vy += vSpacingPx
    }

    // ── Second vertical mesh (front face): ECP 203 6-5-2-6's second face, its own bar and spacing ──
    if (innerRebarSpacing > 0.0) {
        val iSpacingPx = max(innerRebarSpacing.toFloat() * scale, 18f)
        var iy = stemTop + coverPx + 8f
        while (iy < stemBottom - coverPx) {
            val frac = (iy - stemTop) / drawH
            val localT = drawTopT + (drawBotT - drawTopT) * frac
            drawLine(
                color = DrawingColorDefaults.RebarBlue.copy(alpha = 0.7f),
                start = Offset(stemLeft + coverPx, iy),
                end = Offset(stemLeft + coverPx, min(iy + iSpacingPx * 0.7f, stemBottom - coverPx)),
                strokeWidth = 2.0f
            )
            iy += iSpacingPx
        }
    }

    // ── Horizontal distribution bars (front face, lighter) ──
    // Nothing to draw when the design produced no distribution mesh: a zero spacing would otherwise pack bars at the
    // 18 px floor, which is a mesh the design never asked for.
    val hSpacingPx = max(distRebarSpacing.toFloat() * scale, 18f)
    var hx = stemTop + coverPx
    while (distRebarSpacing > 0.0 && hx < stemBottom - coverPx) {
        val frac = (hx - stemTop) / drawH
        val localT = drawTopT + (drawBotT - drawTopT) * frac
        drawLine(
            color = DrawingColorDefaults.TopRebarBlue,
            start = Offset(stemLeft + coverPx, hx),
            end = Offset(stemLeft + localT - coverPx, hx),
            strokeWidth = 1.5f
        )
        hx += hSpacingPx
    }

    // ── Base bottom bars (blue) — full width tension side ──
    val bSpacingPx = max(baseRebarSpacing.toFloat() * scale, 18f)
    var bx = baseLeft + coverPx
    while (bx < baseLeft + drawBaseW - coverPx) {
        drawLine(
            color = DrawingColorDefaults.RebarBlue,
            start = Offset(bx, baseBottom - coverPx),
            end = Offset(min(bx + bSpacingPx * 0.7f, baseLeft + drawBaseW - coverPx), baseBottom - coverPx),
            strokeWidth = 2.5f
        )
        bx += bSpacingPx
    }

    // ── Base top bars (red) — near stem ──
    val stemBaseRight = stemLeft + drawBotT
    var tx = stemBaseRight - coverPx - 30f
    while (tx > baseLeft + coverPx) {
        drawLine(
            color = DrawingColorDefaults.SecondaryRed,
            start = Offset(tx, baseTop + coverPx),
            end = Offset(min(tx + 15f, stemBaseRight - coverPx), baseTop + coverPx),
            strokeWidth = 2f
        )
        tx -= 20f
    }

    // ── Cover dimension indicators ──
    // Stem back cover
    drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.6f),
        start = Offset(stemLeft + drawBotT - coverPx, stemTop + drawH - 10f),
        end = Offset(stemLeft + drawBotT, stemTop + drawH - 10f), strokeWidth = 0.8f)
    drawTextAnnotated("${(coverC * 1000).toInt()}mm", stemLeft + drawBotT - coverPx - 20f,
        stemTop + drawH - 6f, DrawingColorDefaults.ExtensionGray, 11f)
}

// ============================================================================
// 4. EARTH PRESSURE DIAGRAM
// ============================================================================

private fun DrawScope.drawEarthPressureDiagram(
    stemLeft: Float, stemTop: Float, drawH: Float,
    drawTopT: Float, drawBotT: Float, ka: Double?
) {
    val stemBackX = stemLeft + drawBotT
    val diagramW = 40f
    val diagramX = min(stemBackX + 5f, size.width - 120f)

    // The coefficient the design ran with, carried from the result. This drew its own Rankine ka from the backfill
    // angle with a 0.25 floor, which is a second definition of the same number and disagreed with the engine for any
    // angle above about 20 degrees. Null means the caller holds no result, and then no coefficient is printed.

    // Triangular active earth pressure
    val pressurePath = Path().apply {
        moveTo(diagramX, stemTop)
        lineTo(diagramX + diagramW, stemTop + drawH)
        lineTo(diagramX, stemTop + drawH)
        close()
    }
    drawPath(path = pressurePath, color = PressureOrange.copy(alpha = 0.25f))
    drawPath(path = pressurePath, color = PressureOrange, style = Stroke(width = 1.5f))

    // No resultant arrow and no zero at the top. The arrow sat at a fixed 2H/3, which is where the resultant of a
    // dry triangular pressure with no surcharge would be - and the page defaults to a 10 kPa surcharge and can carry
    // water, both of which move it. The "0" asserted a zero intensity at the top for the same reason. A schematic
    // with no numbers on it is honest; a schematic with the wrong ones is a diagram of a different wall. The layered
    // diagram, drawn from the design's own components and water table, is on the DXF sheet.
    drawTextAnnotated("Active", diagramX + diagramW + 9f, stemTop + drawH / 2f, PressureOrange, 14f)
    if (ka != null) {
        drawTextAnnotated("Ka = ${"%.2f".format(ka)}", diagramX + 5f, stemTop + drawH + 40f,
            PressureOrange, 13f)
    }

}

// ============================================================================
// 5. DIMENSION LINES (using shared DrawingUtils)
// ============================================================================

private fun DrawScope.drawDimensions(
    stemLeft: Float, stemTop: Float, drawH: Float,
    drawTopT: Float, drawBotT: Float,
    baseLeft: Float, baseTop: Float, baseBottom: Float,
    drawBaseW: Float, drawBaseT: Float,
    drawToe: Float, drawHeel: Float, coverPx: Float,
    wallHeight: Double, wallTopThickness: Double, wallBottomThickness: Double,
    baseWidth: Double, baseThickness: Double, toeLength: Double, heelLength: Double, cover: Double
) {
    val dimColor = DrawingColorDefaults.DimensionWhite
    val dimTextSize = 13f

    // Wall height (left side, vertical)
    drawVerticalDimension(
        y1 = stemTop, y2 = stemTop + drawH,
        x = stemLeft, text = "H=${wallHeight.toInt()}m",
        color = dimColor, textSize = dimTextSize, offset = 30f
    )

    // Top thickness (above stem, horizontal)
    drawHorizontalDimension(
        x1 = stemLeft, x2 = stemLeft + drawTopT,
        y = stemTop, text = "t\u2081=${"%.0f".format(wallTopThickness * 100)}cm",
        color = dimColor, textSize = dimTextSize, offset = 18f
    )

    // Bottom thickness (at base level, horizontal)
    drawHorizontalDimension(
        x1 = stemLeft, x2 = stemLeft + drawBotT,
        y = baseTop, text = "t\u2082=${"%.0f".format(wallBottomThickness * 100)}cm",
        color = dimColor, textSize = dimTextSize, offset = 8f
    )

    // Base width (below base, horizontal)
    drawHorizontalDimension(
        x1 = baseLeft, x2 = baseLeft + drawBaseW,
        y = baseBottom, text = "B=${"%.1f".format(baseWidth)}m",
        color = dimColor, textSize = dimTextSize, offset = 18f
    )

    // Toe length (below base, second row)
    drawHorizontalDimension(
        x1 = baseLeft, x2 = baseLeft + drawToe,
        y = baseBottom, text = "Toe=${"%.1f".format(toeLength)}m",
        color = dimColor, textSize = dimTextSize * 0.9f, offset = 38f
    )

    // Heel length (below base, second row)
    drawHorizontalDimension(
        x1 = baseLeft + drawBaseW - drawHeel, x2 = baseLeft + drawBaseW,
        y = baseBottom, text = "Heel=${"%.1f".format(heelLength)}m",
        color = dimColor, textSize = dimTextSize * 0.9f, offset = 38f
    )

    // Base thickness (right side, vertical)
    drawVerticalDimension(
        y1 = baseTop, y2 = baseBottom,
        x = baseLeft + drawBaseW, text = "tb=${"%.0f".format(baseThickness * 100)}cm",
        color = dimColor, textSize = dimTextSize, offset = 25f
    )
}

// ============================================================================
// 6. STABILITY CHECKS VISUAL
// ============================================================================

private fun DrawScope.drawStabilityChecks(
    ch: Float, baseLeft: Float, baseBottom: Float, drawBaseW: Float, drawBaseT: Float,
    drawH: Float, stemTop: Float, wallHeight: Double,
    fsOverturning: Double, fsSliding: Double,
    maxBearingPressure: Double, allowableBearingPressure: Double?, bearingNote: String? = null,
    overturningLimit: Double?, slidingLimit: Double?
) {
    val checkX = 20f
    val checkY = ch * 0.50f
    val lineH = 22f
    val dimWhite = DrawingColorDefaults.DimensionWhite

    // One number, one verdict: the factors are graded against the limits the check table used, not against a literal
    // here, and a limit the result did not carry leaves the check unstated rather than passed against 1.5.
    val otPass = overturningLimit != null && fsOverturning >= overturningLimit
    val slidePass = slidingLimit != null && fsSliding >= slidingLimit
    // One number, one verdict: the capacity is the one the caller was given - the row the check table compares against -
    // and this drawing holds no default of its own. No capacity means no verdict: the pressure is printed and the check
    // is left unstated rather than passed against a number nobody chose.
    val bearingPass = allowableBearingPressure != null &&
        maxBearingPressure <= allowableBearingPressure && maxBearingPressure > 0

    // Title
    drawTextAnnotated("STABILITY CHECKS", checkX, checkY, dimWhite, 17f)
    // F.S. Overturning
    val otColor = when {
        overturningLimit == null -> dimWhite
        otPass -> DrawingColorDefaults.SafeGreen
        else -> DrawingColorDefaults.UnsafeRed
    }
    drawTextAnnotated("F.S.(O.T.) = ${"%.2f".format(fsOverturning)}", checkX, checkY + lineH, otColor, 15f)
    drawTextAnnotated(
        when {
            overturningLimit == null -> "NO LIMIT"
            otPass -> "✓ OK"
            else -> "✗ FAIL"
        },
        checkX + 160f, checkY + lineH, otColor, 14f
    )

    // Sliding check
    val slideColor = when {
        slidingLimit == null -> dimWhite
        slidePass -> DrawingColorDefaults.SafeGreen
        else -> DrawingColorDefaults.UnsafeRed
    }
    drawTextAnnotated("F.S.(Slide) = ${"%.2f".format(fsSliding)}", checkX, checkY + lineH * 2, slideColor, 15f)
    drawTextAnnotated(
        when {
            slidingLimit == null -> "NO LIMIT"
            slidePass -> "✓ OK"
            else -> "✗ FAIL"
        },
        checkX + 160f, checkY + lineH * 2, slideColor, 14f
    )

    // Bearing check
    val bpColor = when {
        allowableBearingPressure == null -> dimWhite
        bearingPass -> DrawingColorDefaults.SafeGreen
        else -> DrawingColorDefaults.UnsafeRed
    }
    // With the resultant outside the base there is no pressure to print, so the sheet prints no number: the row
    // states that it is not computed. A figure here would be the one the page's own row refuses to give.
    if (bearingNote != null) {
        drawTextAnnotated("σ_max: not computed (no equilibrium)", checkX, checkY + lineH * 3, bpColor, 15f)
        drawTextAnnotated("WALL OVERTURNS", checkX + 300f, checkY + lineH * 3, bpColor, 14f)
    } else {
        drawTextAnnotated("σ_max = ${"%.1f".format(maxBearingPressure)} kPa", checkX, checkY + lineH * 3, bpColor, 15f)
        drawTextAnnotated(
            when {
                allowableBearingPressure == null -> "NO CAPACITY"
                bearingPass -> "✓ OK"
                else -> "✗ FAIL"
            },
            checkX + 160f, checkY + lineH * 3, bpColor, 14f
        )
    }

    // Bearing pressure diagram under base (trapezoidal)
    val bpLeft = baseLeft + drawBaseW * 0.05f
    val bpRight = baseLeft + drawBaseW * 0.95f
    val bpBaseY = ch * 0.62f
    val bpMaxH = 20f
    val bpMinH = 6f

    // Trapezoidal pressure
    val bpPath = Path().apply {
        moveTo(bpLeft, bpBaseY)
        lineTo(bpRight, bpBaseY)
        lineTo(bpRight, bpBaseY + bpMaxH)
        lineTo(bpLeft, bpBaseY + bpMinH)
        close()
    }
    drawPath(path = bpPath, color = BearingBlue.copy(alpha = 0.25f))
    drawPath(path = bpPath, color = BearingBlue, style = Stroke(width = 1f))

    // Labels
    drawTextAnnotated("σ_min", bpLeft - 8f, bpBaseY + bpMinH + 14f, BearingBlue.copy(alpha = 0.7f), 10f)
    drawTextAnnotated("σ_max", bpRight - 12f, bpBaseY + bpMaxH + 14f, BearingBlue.copy(alpha = 0.7f), 10f)
}

// ============================================================================
// 7. REINFORCEMENT TABLE (using shared DrawingUtils)
// ============================================================================

private fun DrawScope.drawReinforcementTable(
    cw: Float, ch: Float,
    mainRebarDia: Double, mainRebarSpacing: Double,
    distRebarDia: Double, distRebarSpacing: Double,
    baseRebarDia: Double, baseRebarSpacing: Double,
    heelRebarDia: Double, heelRebarSpacing: Double,
    wallHeight: Double,
    innerRebarDia: Double = 0.0, innerRebarSpacing: Double = 0.0,
    /** False = the engine refused this row, so the cell prints an em dash instead of the bar's default numbers. */
    stemPlaceable: Boolean = true, basePlaceable: Boolean = true
) {
    val tableLeft = 16f
    // One row taller when the wall carries a second vertical mesh (ECP 203 6-5-2-6), so the extra row still fits
    // inside the sheet instead of running off the bottom edge.
    val tableTop = if (innerRebarSpacing > 0.0) ch * 0.755f else ch * 0.80f
    val tableW = cw - 32f
    val rowH = 22f
    val headerH = 28f
    val colWidths = floatArrayOf(
        tableW * 0.20f,  // Direction
        tableW * 0.22f,  // Location
        tableW * 0.14f,  // Dia
        tableW * 0.22f,  // Spacing
        tableW * 0.22f   // Length
    )

    // Title
    drawTextAnnotated("REINFORCEMENT SCHEDULE", tableLeft, tableTop - 6f, DrawingColorDefaults.DimensionWhite, 20f)

    // Header
    drawRect(color = DrawingColorDefaults.TableHeaderBg, topLeft = Offset(tableLeft, tableTop),
        size = Size(tableW, headerH))
    val headers = arrayOf("Direction", "Location", "Dia.", "Spacing", "Length")
    var cx = tableLeft
    for (i in headers.indices) {
        drawTextAnnotated(headers[i], cx + 6f, tableTop + headerH / 2f + 6f,
            DrawingColorDefaults.DimensionWhite, 15f)
        cx += colWidths[i]
    }

    // Separator
    drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.3f),
        start = Offset(tableLeft, tableTop + headerH),
        end = Offset(tableLeft + tableW, tableTop + headerH), strokeWidth = 0.5f)

    // Row 1: Main vertical stem bars
    val r1Y = tableTop + headerH
    drawRect(color = DrawingColorDefaults.TableRowAlt, topLeft = Offset(tableLeft, r1Y), size = Size(tableW, rowH))
    val row1 = arrayOf("Vertical (Main)", "Soil Side", retainingWallBarDiaLabel(mainRebarDia, stemPlaceable),
        retainingWallBarSpacingLabel(mainRebarSpacing, stemPlaceable), "H+Ld")
    cx = tableLeft
    for (i in row1.indices) {
        drawTextAnnotated(row1[i], cx + 6f, r1Y + rowH / 2f + 5f, DrawingColorDefaults.RebarBlue, 13f)
        cx += colWidths[i]
    }
    drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.2f),
        start = Offset(tableLeft, r1Y + rowH),
        end = Offset(tableLeft + tableW, r1Y + rowH), strokeWidth = 0.5f)

    // Row 2: second vertical mesh (ECP 203 6-5-2-6), present only when the engine designed one
    var r2Base = r1Y + rowH
    if (innerRebarSpacing > 0.0) {
        val riY = r1Y + rowH
        val rowInner = arrayOf("Vertical (Inner)", "Front face", "Ø${(innerRebarDia * 1000).toInt()}",
            "@${(innerRebarSpacing * 1000).toInt()}mm", "H")
        cx = tableLeft
        for (i in rowInner.indices) {
            drawTextAnnotated(rowInner[i], cx + 6f, riY + rowH / 2f + 5f,
                DrawingColorDefaults.RebarBlue.copy(alpha = 0.7f), 13f)
            cx += colWidths[i]
        }
        drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.2f),
            start = Offset(tableLeft, riY + rowH),
            end = Offset(tableLeft + tableW, riY + rowH), strokeWidth = 0.5f)
        r2Base = riY + rowH
    }

    // A mesh the design did not produce prints as a dash, never as a number: this row used to print the fixed
    // 10 @ 200 the screen passed, which was a cage nothing had computed.
    val distDiaLabel = if (distRebarDia > 0.0) "Ø${(distRebarDia * 1000).toInt()}" else "—"
    val distSpacingLabel = if (distRebarSpacing > 0.0) "@${(distRebarSpacing * 1000).toInt()}mm" else "—"
    // The heel top steel is its own designed quantity, not the distribution mesh: measured on the page's own
    // geometry it is 5 dia 12 at H=3, 5 dia 14 at H=4, 5 dia 16 at H=5 and 5 dia 18 at H=6, against a distribution
    // mesh one bar larger at every height. A schedule row is what someone orders bar by bar.
    val heelDiaLabel = if (heelRebarDia > 0.0) "Ø${(heelRebarDia * 1000).toInt()}" else "—"
    val heelSpacingLabel = if (heelRebarSpacing > 0.0) "@${(heelRebarSpacing * 1000).toInt()}mm" else "—"
    // Horizontal distribution bars, on each face (6-5-2-6-2)
    val r2Y = r2Base
    val row2 = arrayOf("Horizontal (Dist.)", "Both faces", distDiaLabel,
        distSpacingLabel, "L")
    cx = tableLeft
    for (i in row2.indices) {
        drawTextAnnotated(row2[i], cx + 6f, r2Y + rowH / 2f + 5f, DrawingColorDefaults.TopRebarBlue, 13f)
        cx += colWidths[i]
    }
    drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.2f),
        start = Offset(tableLeft, r2Y + rowH),
        end = Offset(tableLeft + tableW, r2Y + rowH), strokeWidth = 0.5f)

    // Row 3: Base bottom bars
    val r3Y = r2Y + rowH
    drawRect(color = DrawingColorDefaults.TableRowAlt, topLeft = Offset(tableLeft, r3Y), size = Size(tableW, rowH))
    val row3 = arrayOf("Horiz. (Base)", "Bottom", retainingWallBarDiaLabel(baseRebarDia, basePlaceable),
        retainingWallBarSpacingLabel(baseRebarSpacing, basePlaceable), "B")
    cx = tableLeft
    for (i in row3.indices) {
        drawTextAnnotated(row3[i], cx + 6f, r3Y + rowH / 2f + 5f, DrawingColorDefaults.RebarBlue.copy(alpha = 0.8f), 13f)
        cx += colWidths[i]
    }
    drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.2f),
        start = Offset(tableLeft, r3Y + rowH),
        end = Offset(tableLeft + tableW, r3Y + rowH), strokeWidth = 0.5f)

    // Row 4: Base top bars near stem
    val r4Y = r3Y + rowH
    val row4 = arrayOf("Horiz. (Base)", "Top", heelDiaLabel,
        heelSpacingLabel, "Heel")
    cx = tableLeft
    for (i in row4.indices) {
        drawTextAnnotated(row4[i], cx + 6f, r4Y + rowH / 2f + 5f, DrawingColorDefaults.SecondaryRed, 13f)
        cx += colWidths[i]
    }

    // Column separators
    var sepX = tableLeft
    for (i in 0 until colWidths.size - 1) {
        sepX += colWidths[i]
        drawLine(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.15f),
            start = Offset(sepX, tableTop),
            end = Offset(sepX, r4Y + rowH), strokeWidth = 0.5f)
    }

    // Table border
    drawRect(color = DrawingColorDefaults.ExtensionGray.copy(alpha = 0.4f),
        topLeft = Offset(tableLeft, tableTop),
        size = Size(tableW, headerH + rowH * 4),
        style = Stroke(width = 1f))
}

// ============================================================================
// SHARED HELPERS (drawing-specific, not available in DrawingUtils)
// ============================================================================

/**
 * Hatching for non-rectangular paths (e.g., trapezoidal stem).
 * Uses native canvas clipPath — needed because [DrawScope.drawHatchPattern]
 * only supports rectangular areas.
 */
private fun DrawScope.drawConcreteHatchPath(path: Path) {
    val bounds = path.getBounds()
    val nc = drawContext.canvas.nativeCanvas
    nc.save()
    val androidPath = android.graphics.Path()
    path.asAndroidPath().let { androidPath.set(it) }
    nc.clipPath(androidPath)
    var i = bounds.left - bounds.height
    while (i < bounds.right + bounds.height) {
        nc.drawLine(
            i, bounds.top, i + bounds.height, bounds.bottom,
            android.graphics.Paint().apply {
                color = DrawingColorDefaults.HatchColor.toArgb()
                strokeWidth = 0.6f
            }
        )
        i += 18f
    }
    nc.restore()
}
