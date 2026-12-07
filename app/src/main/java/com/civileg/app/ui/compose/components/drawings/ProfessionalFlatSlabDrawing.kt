package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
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
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.BbsEntry
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.RebarResult
import kotlin.math.*

// ============================================================================
// PROFESSIONAL FLAT SLAB ENGINEERING DRAWING
// v2.0 — Comprehensive Multi-View Flat Slab Detailing
// Codes: ECP 203 Ch. 6, ACI 318 Ch. 8 and 13, SBC 304. No edition year is stated here or printed on the
// sheet: the clause numbers on the sheet are the ones read from the pages we hold.
// ============================================================================

/**
 * Professional Flat Slab Engineering Drawing
 *
 * Renders:
 *  - viewMode 0 (All):         Plan + Section A-A (Column Strip / Drop) +
 *                              Section B-B (Middle Strip) + BBS Schedule Table
 *  - viewMode 1 (Plan View):   Full panel plan with column & middle strip boundaries,
 *                              drop panels, columns, punching shear bo perimeter,
 *                              top and bottom reinforcement tags, and dimensions
 *  - viewMode 2 (Section A-A): Column strip cross-section showing slab thickness,
 *                              drop panel depth, column stub, top negative rebar
 *                              curtailment (0.3 Ln), bottom positive rebar, punching cone
 *  - viewMode 3 (Section B-B): Middle strip cross-section showing continuous bottom rebar,
 *                              curtailed top rebar (0.22 Ln), spacer chairs
 *  - viewMode 4 (BBS Table):   Full Bar Bending Schedule with bar marks, shapes,
 *                              diameters, counts, lengths, and total steel weight
 */
/** Conservative width estimate (0.62 x size per char) so long labels shrink to fit instead of overprinting. */
private fun fitTextSize(text: String, baseSize: Float, maxWidth: Float): Float {
    val est = text.length * baseSize * 0.62f
    return if (est > maxWidth && est > 0f) baseSize * maxWidth / est else baseSize
}

/** Keep a centered label fully inside [minX, maxX]; pair with fitTextSize so the half-width never exceeds the region. */
private fun clampedCenter(text: String, size: Float, cx: Float, minX: Float, maxX: Float): Float {
    val half = text.length * size * 0.62f / 2f
    return if (minX + half > maxX - half) (minX + maxX) / 2f else cx.coerceIn(minX + half, maxX - half)
}

/** drawZoneLabel draws its badge from y down to y + annotationTextSmall*1.5 + margin*0.2; content must clear that. */
private fun zoneLabelBadgeHeight(cfg: DrawingDimensionsConfig): Float =
    cfg.annotationTextSmall * 1.5f + cfg.margin * 0.2f

@Composable
fun ProfessionalFlatSlabDrawing(
    lx: Double,            // m
    ly: Double,            // m
    slabThickness: Double, // mm
    columnWidth: Double,   // mm
    columnDepth: Double,   // mm
    dropSizeX: Double = 0.0,
    dropSizeY: Double = 0.0,
    dropThickness: Double = 0.0, // mm (additional thickness below slab, e.g. 50-100mm)
    colStripWidthX: Double = 0.0,
    colStripWidthY: Double = 0.0,
    punchingPerimeter: Double = 0.0, // mm, engine value; 0 falls back to the h/2 sketch
    colTopRebar: RebarResult,
    colBotRebar: RebarResult,
    midTopRebar: RebarResult,
    midBotRebar: RebarResult,
    // Y-direction strips. Null when the engine computed nothing for that strip: the callout is then absent,
    // never a repeat of the X-direction bars, because the two directions carry different moments.
    colTopRebarY: RebarResult?,
    colBotRebarY: RebarResult?,
    midTopRebarY: RebarResult?,
    midBotRebarY: RebarResult?,
    // The punching studs the engine designed, when it designed any. Null = none designed, and the plan shows none.
    punchingReinforcement: RebarResult?,
    // The sheet's one verdict, from the same summary the status strip reads. Required: a sheet with no status
    // is a sheet nobody assessed, and a default here would print a verdict nothing computed.
    sheetStatus: SheetStatus,
    // Design notes values. Null means the case has no value for that line, and the line is left out rather than
    // filled with a default: a note is a statement about this design, not a form with blanks.
    fcu: Double?,
    fy: Double?,
    cover: Double?,
    panelType: PanelType = PanelType.INTERIOR,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    resultSummary: DrawingResultSummary? = null,
    // Real schedule rows from BbsGenerator.generateFlatSlabBbs (same source as the PDF report);
    // empty = withheld or unavailable, and the BBS view says so instead of drawing estimates.
    bbsEntries: List<BbsEntry> = emptyList(),
    modifier: Modifier = Modifier
) {
    // ── InputGuard ─────────────────────────────────────────────────────────
    InputGuard.positive("lx", lx)
    InputGuard.positive("ly", ly)
    InputGuard.positive("slabThickness", slabThickness)
    InputGuard.positive("columnWidth", columnWidth)
    InputGuard.positive("columnDepth", columnDepth)

    // Code label: the code, and no year. Ahmed's rule for every sheet in the app is that no year is printed;
    // what a clause number needs is a page behind it, not an edition in front of it.
    val codeLabel = when (designCode) {
        DesignCode.ECP -> "ECP 203"
        DesignCode.SBC -> "SBC 304"
        DesignCode.ACI -> "ACI 318 (from SBC 304 text)"
        else -> designCode.version
    }
    val cfg = drawingDimensionsConfig()

    Canvas(modifier = modifier.fillMaxSize()) {
        // Too small to draw truthfully: omit rather than distort geometry.
        if (isDegenerateForDrawing()) return@Canvas
        val W = size.width
        val H = size.height

        // ── Color Palette ──────────────────────────────────────────────────
        val C = DrawingColorDefaults
        val bgDark          = Color(0xFF1A1A2E)
        val panelFill       = Color(0xFF242438)
        val panelStroke     = Color(0xFF546E7A)
        val columnFill      = Color(0xFF78909C)
        val columnStroke    = Color(0xFFB0BEC5)
        val dropFill        = Color(0xFF37474F)
        val dropStroke      = Color(0xFF78909C)
        val colStripColor   = Color(0xFF2E7D32)
        val midStripColor   = Color(0xFF1565C0)
        val topBarColor     = C.SecondaryRed
        val botBarColor     = C.RebarBlue
        val dimColor        = C.DimensionWhite
        val textColor       = C.DimensionWhite
        val shearPerimColor = C.WarningOrange
        val gridColor       = C.GridLine

        val safeDropThick = if (dropThickness > 10.0) dropThickness else if (dropSizeX > 0.0) slabThickness * 0.25 else 0.0

        val margin = cfg.margin
        val headerH = cfg.headerHeight + 10f

        // ── Header band ────────────────────────────────────────────────────
        drawFlatSlabHeader(W, cfg, codeLabel, panelType, sheetStatus, textColor)

        // ── Routing by viewMode ────────────────────────────────────────────
        when (viewMode) {
            1 -> {
                // Plan View Only
                drawZoneLabel(margin, headerH + 6f, "PANEL PLAN & STRIPS", cfg)
                drawFlatSlabPlanView(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    lx, ly, slabThickness, columnWidth, columnDepth,
                    dropSizeX, dropSizeY, colStripWidthX, colStripWidthY, punchingPerimeter, panelType,
                    colTopRebar, colBotRebar, midTopRebar, midBotRebar,
                    colTopRebarY, colBotRebarY, midTopRebarY, midBotRebarY, punchingReinforcement,
                    panelFill, panelStroke, columnFill, columnStroke,
                    dropFill, dropStroke, colStripColor, midStripColor,
                    topBarColor, botBarColor, shearPerimColor, dimColor, textColor, gridColor,
                    cfg
                )
            }
            2 -> {
                // Section A-A: Column Strip & Drop Panel
                drawZoneLabel(margin, headerH + 6f, "SECTION A-A: COLUMN STRIP & DROP PANEL", cfg)
                drawFlatSlabSectionAA(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    lx, slabThickness, columnWidth, dropSizeX, safeDropThick,
                    colTopRebar, colBotRebar,
                    panelFill, panelStroke, columnFill, columnStroke,
                    dropFill, dropStroke, topBarColor, botBarColor, shearPerimColor,
                    dimColor, textColor, cfg, designCode
                )
            }
            3 -> {
                // Section B-B: Middle Strip
                drawZoneLabel(margin, headerH + 6f, "SECTION B-B: MIDDLE STRIP", cfg)
                drawFlatSlabSectionBB(
                    margin, headerH + 16f, W - 2 * margin, H - headerH - margin * 2.5f,
                    lx, slabThickness, columnWidth,
                    midTopRebar, midBotRebar,
                    panelFill, panelStroke, columnFill, columnStroke,
                    topBarColor, botBarColor, dimColor, textColor, cfg, designCode
                )
            }
            4 -> {
                // BBS Schedule Table View
                // The table starts below the zone-label badge; its y is the badge top, not its baseline.
                val labelY = headerH + 6f
                drawZoneLabel(margin, labelY, "BAR BENDING SCHEDULE (BBS)", cfg)
                val tblTop = labelY + zoneLabelBadgeHeight(cfg) + 6f
                drawFlatSlabBBSTable(
                    margin, tblTop, W - 2 * margin, H - tblTop - margin * 2.5f - 12f,
                    lx, ly, slabThickness, columnWidth, columnDepth,
                    colTopRebar, colBotRebar, midTopRebar, midBotRebar,
                    topBarColor, botBarColor, dimColor, textColor, cfg, bbsEntries
                )
            }
            5 -> {
                // Design notes: method, materials, geometry and the punching statement, all read from the inputs
                // and the result. Its own view rather than a band across the plan: adding a band would move the
                // plan, the sections and the schedule, and this sheet's geometry is not what this row is fixing.
                drawZoneLabel(margin, headerH + 6f, "DESIGN NOTES", cfg)
                val notesTop = headerH + 16f
                drawFlatSlabDesignNotes(
                    margin, notesTop, W - 2 * margin, H - notesTop - margin * 2.5f,
                    codeLabel, designCode, panelType, fcu, fy, cover,
                    slabThickness, safeDropThick.toDouble(),
                    colStripWidthX, colStripWidthY,
                    textColor, cfg
                )
            }
            else -> {
                // viewMode 0 (All): Multi-view layout
                val topH = (H - headerH - margin) * 0.46f
                val botH = (H - headerH - margin) * 0.44f
                val topY = headerH + 10f
                val botY = topY + topH + 14f
                val halfW = (W - 3 * margin) / 2f

                drawSectionSeparator(botY - 7f, W, "SECTIONS & BBS REINFORCEMENT SCHEDULE", cfg)

                // Top-Left: Plan View
                drawZoneLabel(margin, topY + 2f, "PLAN", cfg)
                drawFlatSlabPlanView(
                    margin, topY + 12f, halfW, topH - 16f,
                    lx, ly, slabThickness, columnWidth, columnDepth,
                    dropSizeX, dropSizeY, colStripWidthX, colStripWidthY, punchingPerimeter, panelType,
                    colTopRebar, colBotRebar, midTopRebar, midBotRebar,
                    colTopRebarY, colBotRebarY, midTopRebarY, midBotRebarY, punchingReinforcement,
                    panelFill, panelStroke, columnFill, columnStroke,
                    dropFill, dropStroke, colStripColor, midStripColor,
                    topBarColor, botBarColor, shearPerimColor, dimColor, textColor, gridColor,
                    cfg
                )

                // Top-Right: Section A-A (Column Strip)
                val secLeft = margin + halfW + margin
                drawZoneLabel(secLeft, topY + 2f, "SECTION A-A (COL STRIP)", cfg)
                drawFlatSlabSectionAA(
                    secLeft, topY + 12f, halfW, topH - 16f,
                    lx, slabThickness, columnWidth, dropSizeX, safeDropThick,
                    colTopRebar, colBotRebar,
                    panelFill, panelStroke, columnFill, columnStroke,
                    dropFill, dropStroke, topBarColor, botBarColor, shearPerimColor,
                    dimColor, textColor, cfg, designCode
                )

                // Bottom-Left: Section B-B (Middle Strip)
                drawZoneLabel(margin, botY + 2f, "SECTION B-B (MID STRIP)", cfg)
                drawFlatSlabSectionBB(
                    margin, botY + 12f, halfW, botH - 16f,
                    lx, slabThickness, columnWidth,
                    midTopRebar, midBotRebar,
                    panelFill, panelStroke, columnFill, columnStroke,
                    topBarColor, botBarColor, dimColor, textColor, cfg, designCode
                )

                // Bottom-Right: BBS Schedule Table, below its zone-label badge
                val tblLeft = margin + halfW + margin
                val bbsLabelY = botY + 2f
                drawZoneLabel(tblLeft, bbsLabelY, "BBS SCHEDULE", cfg)
                val bbsTop = bbsLabelY + zoneLabelBadgeHeight(cfg) + 6f
                drawFlatSlabBBSTable(
                    tblLeft, bbsTop, halfW, botY + botH - bbsTop - 6f,
                    lx, ly, slabThickness, columnWidth, columnDepth,
                    colTopRebar, colBotRebar, midTopRebar, midBotRebar,
                    topBarColor, botBarColor, dimColor, textColor, cfg, bbsEntries
                )
            }
        }

        // ── Responsive Title Block & Annotations ───────────────────────────
        val blockTopLeft = drawMeasuredSheetBlock(
            summary = resultSummary,
            drawingTitle = "Flat Slab Detailing",
            designCode = codeLabel,
            right = W - margin * 0.3f,
            bottom = H - margin * 0.3f,
            cfg = cfg
        )
        drawNorthArrow(
            x = blockTopLeft.x - cfg.annotationTextSmall * 2.6f,
            y = blockTopLeft.y + cfg.annotationTextSmall * 2.2f,
            size = cfg.annotationTextSmall * 1.4f
        )
        drawScaleBar(
            x = margin, y = H - cfg.margin * 0.8f,
            scale = 0.05f, realLengthMm = 1000f,
            cfg = cfg
        )
    }
}

// ============================================================================
// 1b. DESIGN NOTES
// ============================================================================

/**
 * The method line names the method the engine implements and the clause it implements it under.
 *
 * ECP: read from the page. The clause 6-2-5-5 heading in the book reads
 * "التحليل الفرضي (Empirical analysis) للبلاطات المسطحة المعرضة لأحمال منتظمة التوزيع" - the empirical analysis of
 * flat slabs under uniformly distributed loads - and the clauses either side of it on the following page are
 * 6-2-5-6 and 6-2-5-7, which fixes its place in the sequence. The method the engine computes and the number the
 * book prints agree. The line carries no edition: no year is printed on a sheet.
 *
 * SBC 304-CR-18 and ACI 318-14: both engines implement 318-14 8.10, which the held SBC text prints as
 * "8.10 - Direct design method" (sbc304.txt, chapter 8 contents and the clause heading). On 318-14 the name is
 * accurate, so the line prints the name and the clause together.
 *
 * No designMethod input appears here: the screen's DDM/EFM selector does not change what the engine computes,
 * and a line that echoed the selector would describe a choice the calculation did not take.
 */
private fun flatSlabMethodLine(designCode: DesignCode): String? = when (designCode) {
    DesignCode.ECP -> "EMPIRICAL METHOD (6-2-5-5)"
    DesignCode.SBC -> "DIRECT DESIGN METHOD (ACI 318 8.10, AS REPRODUCED IN SBC 304)"
    DesignCode.ACI -> "DIRECT DESIGN METHOD (ACI 318 8.10)"
    else -> null
}

/**
 * The design notes block. Every value comes from the inputs or the result; a value that does not exist for this
 * case removes its line instead of printing a default.
 */
private fun DrawScope.drawFlatSlabDesignNotes(
    left: Float, top: Float, width: Float, height: Float,
    codeLabel: String,
    designCode: DesignCode,
    panelType: PanelType,
    fcu: Double?, fy: Double?, cover: Double?,
    slabThickness: Double, dropThickness: Double,
    stripWidthX: Double, stripWidthY: Double,
    textColor: Color,
    cfg: DrawingDimensionsConfig
) {
    val us = java.util.Locale.US
    val notes = mutableListOf<String>()
    notes += "CODE: $codeLabel"
    flatSlabMethodLine(designCode)?.let { notes += "METHOD: $it" }
    if (fcu != null && fy != null && cover != null) {
        notes += String.format(us, "MATERIALS: fcu = %.0f MPa; fy = %.0f MPa; COVER = %.0f mm", fcu, fy, cover)
    } else if (fcu != null && fy != null) {
        notes += String.format(us, "MATERIALS: fcu = %.0f MPa; fy = %.0f MPa", fcu, fy)
    } else if (fcu != null) {
        notes += String.format(us, "MATERIALS: fcu = %.0f MPa", fcu)
    } else if (fy != null) {
        notes += String.format(us, "MATERIALS: fy = %.0f MPa", fy)
    }
    notes += if (dropThickness > 0.0) {
        String.format(us, "SLAB: %.0f mm; DROP PANEL: %.0f mm", slabThickness, dropThickness)
    } else {
        String.format(us, "SLAB: %.0f mm; NO DROP PANEL IN THIS DESIGN", slabThickness)
    }
    notes += "PANEL: ${panelType.displayName}"
    if (stripWidthX > 0.0 && stripWidthY > 0.0) {
        notes += String.format(us, "COLUMN STRIP WIDTHS: X = %.0f mm, Y = %.0f mm", stripWidthX, stripWidthY)
    }

    val lineH = cfg.annotationTextSmall * 1.45f
    val maxChars = (width / (cfg.annotationTextSmall * 0.58f)).toInt().coerceAtLeast(24)
    val wrapped = mutableListOf<String>()
    notes.forEach { n ->
        var cur = ""
        n.split(' ').forEach { w ->
            if (cur.isNotEmpty() && cur.length + 1 + w.length > maxChars) { wrapped += cur; cur = w }
            else cur = if (cur.isEmpty()) w else "$cur $w"
        }
        if (cur.isNotEmpty()) wrapped += cur
    }
    val shown = wrapped.take((height / lineH).toInt().coerceAtLeast(0))
    shown.forEachIndexed { i, line ->
        drawTextAnnotated(line, left, top + lineH * (i + 1), textColor, cfg.annotationTextSmall,
            center = false, bold = i == 0 || line.startsWith("METHOD:"))
    }
}

// ============================================================================
// 1. HEADER BAND
// ============================================================================

private fun DrawScope.drawFlatSlabHeader(
    W: Float, cfg: DrawingDimensionsConfig,
    codeLabel: String, panelType: PanelType, sheetStatus: SheetStatus,
    textColor: Color
) {
    val hBg = Color(0xFF263238)
    drawRect(color = hBg, topLeft = Offset(0f, 0f), size = Size(W, cfg.headerHeight))
    // displayName already ends in "Panel"; shrink the title if it would clip the canvas edges.
    val title = "FLAT SLAB STRUCTURAL DETAIL — ${panelType.displayName.uppercase()}  |  $codeLabel"
    val titleSize = run {
        val est = title.length * cfg.headerTextSize * 0.62f
        if (est > W * 0.94f) cfg.headerTextSize * (W * 0.94f) / est else cfg.headerTextSize
    }
    drawTextAnnotated(title, W / 2f, cfg.headerHeight * 0.45f, textColor, titleSize, center = true, bold = true)
    // Subtitle
    // One statement of the sheet's state, from the summary. The method line lives in the design notes block,
    // where it names the empirical method the engine implements and its clause; the header carries the verdict.
    val statusClr = DrawingColorDefaults.forStatus(sheetStatus)
    drawTextAnnotated(
        "STATUS: ${sheetStatus.text}",
        W / 2f, cfg.headerHeight * 0.94f,
        statusClr, cfg.annotationTextSmall * 0.85f, center = true, bold = true
    )
}

// ============================================================================
// 2. PLAN VIEW: COLUMNS, STRIPS, DROP PANELS, REBAR CALLOUTS
// ============================================================================

private fun DrawScope.drawFlatSlabPlanView(
    left: Float, top: Float, width: Float, height: Float,
    lx: Double, ly: Double, slabThickness: Double, columnWidth: Double, columnDepth: Double,
    dropSizeX: Double, dropSizeY: Double, colStripWidthX: Double, colStripWidthY: Double,
    punchingPerimeter: Double, panelType: PanelType,
    colTopRebar: RebarResult, colBotRebar: RebarResult,
    midTopRebar: RebarResult, midBotRebar: RebarResult,
    colTopRebarY: RebarResult?, colBotRebarY: RebarResult?,
    midTopRebarY: RebarResult?, midBotRebarY: RebarResult?,
    punchingReinforcement: RebarResult?,
    panelFill: Color, panelStroke: Color, columnFill: Color, columnStroke: Color,
    dropFill: Color, dropStroke: Color, colStripColor: Color, midStripColor: Color,
    topBarColor: Color, botBarColor: Color, shearPerimColor: Color,
    dimColor: Color, textColor: Color, gridColor: Color,
    cfg: DrawingDimensionsConfig
) {
    val pad = 35f
    val avW = width - 2 * pad
    val avH = height - 2 * pad

    val panelAspect = lx / ly
    val areaAspect = avW / avH
    val panelW: Float
    val panelH: Float
    if (panelAspect > areaAspect) {
        panelW = avW
        panelH = (avW / panelAspect).toFloat()
    } else {
        panelH = avH
        panelW = (avH * panelAspect).toFloat()
    }
    val panelX = left + pad + (avW - panelW) / 2f
    val panelY = top + pad + (avH - panelH) / 2f

    val scaleX = panelW / lx.toFloat()
    val scaleY = panelH / ly.toFloat()

    val colWPx = (columnWidth / 1000.0 * scaleX).toFloat().coerceInMin(12f, panelW * 0.25f)
    val colDPx = (columnDepth / 1000.0 * scaleY).toFloat().coerceInMin(12f, panelH * 0.25f)
    val dropXPx = (dropSizeX / 1000.0 * scaleX).toFloat()
    val dropYPx = (dropSizeY / 1000.0 * scaleY).toFloat()

    // The designed column sits per panelType (edge/corner: its centreline lies on the panel edge,
    // the same convention as the DXF sheet). Strip bands centre on the column axis, clipped to the
    // panel. CS-X bars run along X, so the CS-X band's width is measured ALONG Y (and CS-Y along X).
    val colCx = when (panelType) {
        PanelType.INTERIOR -> panelX + panelW / 2f
        PanelType.EDGE, PanelType.CORNER -> panelX
    }
    val colCy = when (panelType) {
        PanelType.INTERIOR, PanelType.EDGE -> panelY + panelH / 2f
        PanelType.CORNER -> panelY
    }
    val cStripXBandPx = if (colStripWidthX > 0) (colStripWidthX / 1000.0 * scaleY).toFloat() else panelH * 0.5f
    val cStripYBandPx = if (colStripWidthY > 0) (colStripWidthY / 1000.0 * scaleX).toFloat() else panelW * 0.5f

    // Panel background
    drawRect(color = panelFill, topLeft = Offset(panelX, panelY), size = Size(panelW, panelH))
    drawRect(color = panelStroke, topLeft = Offset(panelX, panelY), size = Size(panelW, panelH),
        style = Stroke(2f))

    // ── Strip boundaries (dashed), centred on the column axis ─────────────
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f)

    // CS-X band: horizontal, width measured along Y
    val csTopY = (colCy - cStripXBandPx / 2f).coerceAtLeast(panelY)
    val csBotY = (colCy + cStripXBandPx / 2f).coerceAtMost(panelY + panelH)
    if (csTopY > panelY + 1f) drawLine(colStripColor, Offset(panelX, csTopY), Offset(panelX + panelW, csTopY), 1.5f, pathEffect = dash)
    if (csBotY < panelY + panelH - 1f) drawLine(colStripColor, Offset(panelX, csBotY), Offset(panelX + panelW, csBotY), 1.5f, pathEffect = dash)

    // CS-Y band: vertical, width measured along X
    val csLeftX = (colCx - cStripYBandPx / 2f).coerceAtLeast(panelX)
    val csRightX = (colCx + cStripYBandPx / 2f).coerceAtMost(panelX + panelW)
    if (csLeftX > panelX + 1f) drawLine(colStripColor, Offset(csLeftX, panelY), Offset(csLeftX, panelY + panelH), 1.5f, pathEffect = dash)
    if (csRightX < panelX + panelW - 1f) drawLine(colStripColor, Offset(csRightX, panelY), Offset(csRightX, panelY + panelH), 1.5f, pathEffect = dash)

    // Strip labels, inside their bands. The width comes from the engine; with no width there is no number.
    val csxLabel = if (colStripWidthX > 0) String.format(java.util.Locale.US, "Column Strip X (%.0f)", colStripWidthX) else "Column Strip X"
    val csyLabel = if (colStripWidthY > 0) String.format(java.util.Locale.US, "Column Strip Y (%.0f)", colStripWidthY) else "Column Strip Y"
    drawTextAnnotated(csxLabel, panelX + 6f, csTopY + 12f,
        colStripColor, cfg.annotationTextSmall * 0.85f, center = false, bold = true)
    drawTextAnnotated(csyLabel, csLeftX + 4f, panelY + 14f,
        colStripColor, cfg.annotationTextSmall * 0.85f, center = false, bold = true)
    drawTextAnnotated("Mid Strip", panelX + panelW - 30f, panelY + panelH - 10f,
        midStripColor, cfg.annotationTextSmall * 0.85f, center = true)

    // ── Drop panel (if present), centred on the column ────────────────────
    if (dropXPx > 0 && dropYPx > 0) {
        val dropX = colCx - dropXPx / 2f
        val dropY = colCy - dropYPx / 2f
        drawRect(color = dropFill, topLeft = Offset(dropX, dropY), size = Size(dropXPx, dropYPx))
        drawRect(color = dropStroke, topLeft = Offset(dropX, dropY), size = Size(dropXPx, dropYPx),
            style = Stroke(1.5f))
        drawTextAnnotated("Drop Panel", dropX + dropXPx / 2f, dropY + 12f,
            textColor, cfg.annotationTextSmall * 0.75f, center = true)
    }

    // ── Punching shear critical perimeter (d/2 from the column face) ───────
    // Engine perimeter when supplied (bo = 2(cw+cd) + 8 x off), else the h/2 sketch.
    val offMm = if (punchingPerimeter > 2.0 * (columnWidth + columnDepth))
        (punchingPerimeter - 2.0 * (columnWidth + columnDepth)) / 8.0 else slabThickness * 0.5
    val dOffsetX = (offMm / 1000.0 * scaleX).toFloat().coerceIn(6f, 25f)
    val dOffsetY = (offMm / 1000.0 * scaleY).toFloat().coerceIn(6f, 25f)
    val punchW = colWPx + 2 * dOffsetX
    val punchH = colDPx + 2 * dOffsetY
    val punchX = colCx - punchW / 2f
    val punchY = colCy - punchH / 2f

    drawRect(color = shearPerimColor, topLeft = Offset(punchX, punchY), size = Size(punchW, punchH),
        style = Stroke(1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 3f), 0f)))
    drawTextAnnotated("bo (d/2)", punchX + punchW + 4f, punchY + punchH / 2f,
        shearPerimColor, cfg.annotationTextSmall * 0.8f, bold = true)

    // ── The designed column, in position per panelType ────────────────────
    val colPos = Offset(colCx - colWPx / 2f, colCy - colDPx / 2f)
    drawRect(color = columnFill, topLeft = colPos, size = Size(colWPx, colDPx))
    drawRect(color = columnStroke, topLeft = colPos, size = Size(colWPx, colDPx), style = Stroke(1.5f))
    drawLine(columnStroke, Offset(colPos.x, colPos.y), Offset(colPos.x + colWPx, colPos.y + colDPx), 1f)
    drawLine(columnStroke, Offset(colPos.x + colWPx, colPos.y), Offset(colPos.x, colPos.y + colDPx), 1f)
    drawTextAnnotated(
        String.format(java.util.Locale.US, "C1: %.0f x %.0f", columnWidth, columnDepth),
        colPos.x + colWPx / 2f, colPos.y + colDPx + 12f,
        columnStroke, cfg.annotationTextSmall * 0.8f, center = true, bold = true
    )

    // ── Axes through the column, with the edge distances they leave ───────
    val axisDash = PathEffect.dashPathEffect(floatArrayOf(12f, 4f, 3f, 4f), 0f)
    drawLine(gridColor, Offset(colCx, panelY), Offset(colCx, panelY + panelH), 1f, pathEffect = axisDash)
    drawLine(gridColor, Offset(panelX, colCy), Offset(panelX + panelW, colCy), 1f, pathEffect = axisDash)
    // Edge distance is column face to panel edge: arithmetic on the inputs, printed at each axis end.
    val edgeX = (lx * 1000.0 - columnWidth) / 2.0
    val edgeY = (ly * 1000.0 - columnDepth) / 2.0
    drawTextAnnotated(String.format(java.util.Locale.US, "%.0f", edgeX), colCx, panelY - 3f,
        dimColor, cfg.annotationTextSmall * 0.75f, center = true)
    drawTextAnnotated(String.format(java.util.Locale.US, "%.0f", edgeY), panelX + 14f, colCy - 4f,
        dimColor, cfg.annotationTextSmall * 0.75f, center = false)

    // ── Punching studs, schematic ring at the perimeter ───────────────────
    // Count, diameter and spacing come from the engine; the positions are an even distribution round the bo
    // rectangle, which is schematic and its callout says so rather than claiming to be the real layout.
    val studs = punchingReinforcement
    if (studs != null && studs.bars > 0 && studs.diameter > 0 && studs.spacing > 0) {
        val n = studs.bars.coerceAtMost(60)
        val r = (studs.diameter / 1000.0 * scaleX).toFloat().coerceIn(1.5f, 4f)
        val ringX = punchX - r * 2f
        val ringY = punchY - r * 2f
        val ringW = punchW + r * 4f
        val ringH = punchH + r * 4f
        for (i in 0 until n) {
            val t2 = i.toFloat() / n * 4f
            val sx: Float
            val sy: Float
            when {
                t2 < 1f -> { sx = ringX + ringW * t2; sy = ringY }
                t2 < 2f -> { sx = ringX + ringW; sy = ringY + ringH * (t2 - 1f) }
                t2 < 3f -> { sx = ringX + ringW - ringW * (t2 - 2f); sy = ringY + ringH }
                else -> { sx = ringX; sy = ringY + ringH - ringH * (t2 - 3f) }
            }
            drawCircle(shearPerimColor, radius = r, center = Offset(sx, sy))
        }
    }

    // ── One callout per strip, direction and face: eight in all ─────────────
    // The three that were here named one direction only and left the reader to assume the other matched it.
    // The two directions carry different moments, so each gets its own line, and a strip the engine did not
    // design simply has no callout.
    fun barTag(r: RebarResult?): String? =
        if (r == null || r.bars <= 0 || r.diameter <= 0) null else r.barString

    // Clear spans, the distance a bottom bar runs between column faces. Arithmetic on the inputs, the same
    // quantity the dimension lines print.
    val clearX = lx * 1000.0 - columnWidth
    val clearY = ly * 1000.0 - columnDepth
    fun over(f: Double) = if (f > 0) String.format(java.util.Locale.US, " OVER %.0f mm", f) else ""

    val tagSz = cfg.annotationTextSmall * 0.78f
    val tagLineH = tagSz * 1.35f

    val xTags = listOf(
        barTag(colTopRebar)?.let { "CS-X TOP: $it" to topBarColor },
        barTag(colBotRebar)?.let { "CS-X BOT: $it${over(clearX)}" to botBarColor },
        barTag(midTopRebar)?.let { "MS-X TOP: $it" to topBarColor },
        barTag(midBotRebar)?.let { "MS-X BOT: $it${over(clearX)}" to botBarColor }
    ).filterNotNull()
    xTags.forEachIndexed { i, (t, c) ->
        drawTextAnnotated(t, panelX + 8f, panelY + 12f + i * tagLineH, c, tagSz, center = false, bold = true)
    }

    val yTags = listOf(
        barTag(colTopRebarY)?.let { "CS-Y TOP: $it" to topBarColor },
        barTag(colBotRebarY)?.let { "CS-Y BOT: $it${over(clearY)}" to botBarColor },
        barTag(midTopRebarY)?.let { "MS-Y TOP: $it" to topBarColor },
        barTag(midBotRebarY)?.let { "MS-Y BOT: $it${over(clearY)}" to botBarColor }
    ).filterNotNull()
    yTags.forEachIndexed { i, (t, c) ->
        drawTextAnnotated(t, panelX + panelW - 8f - t.length * tagSz * 0.55f, panelY + panelH - 10f - i * tagLineH, c, tagSz, center = false, bold = true)
    }

    // The studs callout sits here rather than beside the ring: it needs the callout size and the number of Y
    // callouts above it, and a local cannot be read before it is declared. The ring itself is drawn above.
    if (studs != null && studs.bars > 0 && studs.diameter > 0 && studs.spacing > 0) {
        drawTextAnnotated(
            String.format(java.util.Locale.US, "STUDS (SCHEMATIC): %d bars phi %.0f @ %.0f", studs.bars, studs.diameter, studs.spacing),
            panelX + 8f, panelY + panelH - 10f - (yTags.size + 1) * tagLineH,
            shearPerimColor, tagSz, center = false, bold = true
        )
    }

    // ── Dimensions ────────────────────────────────────────────────────────
    drawHorizontalDimension(panelX, panelX + panelW, panelY + panelH + 4f,
        "Lx = ${String.format("%.2f", lx)} m", dimColor, cfg.dimTextSize * 0.85f, 14f, cfg)
    drawVerticalDimension(panelY, panelY + panelH, panelX + panelW + 6f,
        "Ly = ${String.format("%.2f", ly)} m", dimColor, cfg.dimTextSize * 0.85f, 18f, cfg)
}

// ============================================================================
// 3. SECTION A-A: COLUMN STRIP & DROP PANEL SECTION
// ============================================================================

private fun DrawScope.drawFlatSlabSectionAA(
    left: Float, top: Float, width: Float, height: Float,
    lx: Double, slabThickness: Double, columnWidth: Double, dropSizeX: Double, dropThickness: Double,
    colTopRebar: RebarResult, colBotRebar: RebarResult,
    panelFill: Color, panelStroke: Color, columnFill: Color, columnStroke: Color,
    dropFill: Color, dropStroke: Color, topBarColor: Color, botBarColor: Color, shearPerimColor: Color,
    dimColor: Color, textColor: Color, cfg: DrawingDimensionsConfig, designCode: DesignCode
) {
    val pad = 30f
    val avW = width - 2 * pad
    val secScale = (avW / lx.toFloat()).coerceAtLeast(30f)

    val spanPx = (lx * secScale).toFloat().coerceAtMost(avW)
    val totalThickMm = slabThickness + dropThickness
    val thickScale = ((height * 0.35f) / totalThickMm.toFloat()).coerceAtLeast(0.1f)

    val slabThickPx = (slabThickness * thickScale).toFloat().coerceIn(18f, 50f)
    val dropThickPx = (dropThickness * thickScale).toFloat().coerceIn(8f, 30f)

    val secL = left + pad + (avW - spanPx) / 2f
    val secY = top + height * 0.35f
    val secR = secL + spanPx

    val colWPx = (columnWidth / 1000.0 * secScale).toFloat().coerceIn(25f, 60f)
    val dropWPx = if (dropSizeX > 0) (dropSizeX / 1000.0 * secScale).toFloat().coerceInMin(colWPx * 1.5f, spanPx * 0.45f) else 0f

    // ── Continuous Slab Body ──────────────────────────────────────────────
    drawRect(color = panelFill, topLeft = Offset(secL, secY), size = Size(spanPx, slabThickPx))
    drawHatchPattern(secL, secY, spanPx, slabThickPx, cfg.hatchSpacing, 45f, panelStroke.copy(alpha = 0.4f))

    // ── Drop Panel at Left & Right Column Supports ────────────────────────
    if (dropWPx > 0 && dropThickPx > 0) {
        // Left drop panel (centered at secL + colWPx/2)
        val lDropX = secL - dropWPx * 0.2f
        drawRect(color = dropFill, topLeft = Offset(lDropX, secY + slabThickPx), size = Size(dropWPx, dropThickPx))
        drawRect(color = dropStroke, topLeft = Offset(lDropX, secY + slabThickPx), size = Size(dropWPx, dropThickPx),
            style = Stroke(1.5f))

        // Right drop panel
        val rDropX = secR - dropWPx * 0.8f
        drawRect(color = dropFill, topLeft = Offset(rDropX, secY + slabThickPx), size = Size(dropWPx, dropThickPx))
        drawRect(color = dropStroke, topLeft = Offset(rDropX, secY + slabThickPx), size = Size(dropWPx, dropThickPx),
            style = Stroke(1.5f))
    }

    // ── Columns below slab ────────────────────────────────────────────────
    val colBelowH = height * 0.25f
    val colBelowTop = secY + slabThickPx + (if (dropWPx > 0) dropThickPx else 0f)

    // Left column
    drawRect(color = columnFill, topLeft = Offset(secL, colBelowTop), size = Size(colWPx, colBelowH))
    drawRect(color = columnStroke, topLeft = Offset(secL, colBelowTop), size = Size(colWPx, colBelowH),
        style = Stroke(1.5f))

    // Right column
    drawRect(color = columnFill, topLeft = Offset(secR - colWPx, colBelowTop), size = Size(colWPx, colBelowH))
    drawRect(color = columnStroke, topLeft = Offset(secR - colWPx, colBelowTop), size = Size(colWPx, colBelowH),
        style = Stroke(1.5f))

    // ── Column stubs above slab ───────────────────────────────────────────
    val colAboveH = height * 0.15f
    drawRect(color = columnFill, topLeft = Offset(secL, secY - colAboveH), size = Size(colWPx, colAboveH))
    drawRect(color = columnStroke, topLeft = Offset(secL, secY - colAboveH), size = Size(colWPx, colAboveH),
        style = Stroke(1.5f))
    drawRect(color = columnFill, topLeft = Offset(secR - colWPx, secY - colAboveH), size = Size(colWPx, colAboveH))
    drawRect(color = columnStroke, topLeft = Offset(secR - colWPx, secY - colAboveH), size = Size(colWPx, colAboveH),
        style = Stroke(1.5f))

    // Slab outline
    drawRect(color = panelStroke, topLeft = Offset(secL, secY), size = Size(spanPx, slabThickPx),
        style = Stroke(2f))

    // ── Punching Shear 45° Cone (Dashed) ──────────────────────────────────
    val coneL = Path().apply {
        moveTo(secL + colWPx, colBelowTop)
        lineTo(secL + colWPx + slabThickPx, secY)
    }
    drawPath(coneL, color = shearPerimColor, style = Stroke(1.5f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 3f), 0f)))
    drawTextAnnotated("45° Shear Cone", secL + colWPx + slabThickPx + 4f, secY + slabThickPx + 14f,
        shearPerimColor, cfg.annotationTextSmall * 0.75f, bold = true)

    // ── Top Negative Reinforcement (over columns, curtailed at 0.3 Ln) ────
    val lnPx = spanPx - colWPx
    val curtailPx = lnPx * 0.30f // the design reference (no drop): column-strip top bars extend 0.30 Ln from the column face
    val topRebarY = secY + 6f

    // With a drop panel the top-bar extension is not established (the design reference): draw the bar over the drop only, no length claim.
    val topExtPx = if (dropWPx > 0f) (dropWPx - colWPx).coerceAtLeast(0f) / 2f else curtailPx
    // Left negative steel
    drawLine(color = topBarColor, start = Offset(secL - 10f, topRebarY), end = Offset(secL + colWPx + topExtPx, topRebarY),
        strokeWidth = 3f, cap = StrokeCap.Round)
    // 90° hook at left end
    drawLine(color = topBarColor, start = Offset(secL - 10f, topRebarY), end = Offset(secL - 10f, topRebarY + 10f),
        strokeWidth = 3f, cap = StrokeCap.Round)

    // Right negative steel
    drawLine(color = topBarColor, start = Offset(secR - colWPx - topExtPx, topRebarY), end = Offset(secR + 10f, topRebarY),
        strokeWidth = 3f, cap = StrokeCap.Round)
    drawLine(color = topBarColor, start = Offset(secR + 10f, topRebarY), end = Offset(secR + 10f, topRebarY + 10f),
        strokeWidth = 3f, cap = StrokeCap.Round)

    val topSteelTxt = "Top Steel: ${colTopRebar.barString}" + (if (dropWPx <= 0f) " (0.30 Ln)" else " (extension not established)")
    val topSteelSize = fitTextSize(topSteelTxt, cfg.annotationTextSmall * 0.85f, width - 8f)
    drawTextAnnotated(topSteelTxt, clampedCenter(topSteelTxt, topSteelSize, secL + colWPx + curtailPx / 2f, left + 4f, left + width - 4f), topRebarY - 8f,
        topBarColor, topSteelSize, center = true, bold = true)

    // ── Bottom Positive Reinforcement (continuous through midspan) ────────
    val botRebarY = secY + slabThickPx - 6f
    // the design reference: 0.5 As runs continuous, the other 0.5 As is bent up at 0.125 L from each column
    drawLine(color = botBarColor, start = Offset(secL + colWPx * 0.5f, botRebarY), end = Offset(secR - colWPx * 0.5f, botRebarY),
        strokeWidth = 3f, cap = StrokeCap.Round)
    if (dropWPx <= 0f) run {   // detail is the no-drop case; with a drop the column strip has its own detail
        val bendX = spanPx * 0.125f
        val y2 = botRebarY - 5f
        val yUp = secY + slabThickPx * 0.35f
        drawLine(color = botBarColor, start = Offset(secL + bendX, y2), end = Offset(secR - bendX, y2), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(color = botBarColor, start = Offset(secL + bendX, y2), end = Offset(secL + bendX - 8f, yUp), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(color = botBarColor, start = Offset(secR - bendX, y2), end = Offset(secR - bendX + 8f, yUp), strokeWidth = 3f, cap = StrokeCap.Round)
    }
    if (dropWPx > 0f) {
        // the design reference (with drop): at least 0.5 As of the column-strip bottom steel as U-bars in the drop at each column;
        // at least two bottom bars must pass through the column core.
        val uTop = botRebarY - 4f
        val uBot = botRebarY + 4f
        listOf(secL, secR - dropWPx * 0.8f).forEach { x0 ->
            val x1 = x0 + dropWPx * 0.8f
            drawLine(color = botBarColor, start = Offset(x0, uTop), end = Offset(x0, uBot), strokeWidth = 3f, cap = StrokeCap.Round)
            drawLine(color = botBarColor, start = Offset(x0, uBot), end = Offset(x1, uBot), strokeWidth = 3f, cap = StrokeCap.Round)
            drawLine(color = botBarColor, start = Offset(x1, uBot), end = Offset(x1, uTop), strokeWidth = 3f, cap = StrokeCap.Round)
        }
    }
    val botSteelTxt = "Bot Steel: ${colBotRebar.barString}" + (if (dropWPx <= 0f) " (0.5 As cont. + 0.5 As bent at 0.125 L)" else " (min 0.5 As as U-bars at column; min. 2 bars through column)")
    val botSteelSize = fitTextSize(botSteelTxt, cfg.annotationTextSmall * 0.85f, width - 8f)
    drawTextAnnotated(botSteelTxt, clampedCenter(botSteelTxt, botSteelSize, secL + spanPx / 2f, left + 4f, left + width - 4f), botRebarY + 12f,
        botBarColor, botSteelSize, center = true, bold = true)

    // ── Dimensions ────────────────────────────────────────────────────────
    drawHorizontalDimension(secL, secR, colBelowTop + colBelowH + 4f,
        "L = ${String.format("%.2f", lx)} m", dimColor, cfg.dimTextSize * 0.85f, 14f, cfg)
    drawVerticalDimension(secY, secY + slabThickPx, secR + 8f,
        "ts=${slabThickness.toInt()}mm", dimColor, cfg.dimTextSize * 0.85f, 16f, cfg)
    if (dropThickness > 10.0) {
        drawVerticalDimension(secY + slabThickPx, secY + slabThickPx + dropThickPx, secR + 8f,
            "td=${dropThickness.toInt()}mm", dimColor, cfg.dimTextSize * 0.75f, 32f, cfg)
    }
}

// ============================================================================
// 4. SECTION B-B: MIDDLE STRIP SECTION
// ============================================================================

private fun DrawScope.drawFlatSlabSectionBB(
    left: Float, top: Float, width: Float, height: Float,
    lx: Double, slabThickness: Double, columnWidth: Double,
    midTopRebar: RebarResult, midBotRebar: RebarResult,
    panelFill: Color, panelStroke: Color, columnFill: Color, columnStroke: Color,
    topBarColor: Color, botBarColor: Color, dimColor: Color, textColor: Color,
    cfg: DrawingDimensionsConfig, designCode: DesignCode
) {
    val pad = 30f
    val avW = width - 2 * pad
    val spanPx = avW.coerceAtMost(width - 60f)
    val thickScale = ((height * 0.35f) / slabThickness.toFloat()).coerceAtLeast(0.1f)
    val slabThickPx = (slabThickness * thickScale).toFloat().coerceIn(18f, 50f)

    val secL = left + pad
    val secY = top + height * 0.40f
    val secR = secL + spanPx

    // Slab body
    drawRect(color = panelFill, topLeft = Offset(secL, secY), size = Size(spanPx, slabThickPx))
    drawHatchPattern(secL, secY, spanPx, slabThickPx, cfg.hatchSpacing, 45f, panelStroke.copy(alpha = 0.4f))
    drawRect(color = panelStroke, topLeft = Offset(secL, secY), size = Size(spanPx, slabThickPx),
        style = Stroke(2f))

    // Middle strip top rebar (field-strip top bars 0.22 Ln, the design reference)
    val curtailPx = spanPx * 0.22f
    val topY = secY + 6f
    drawLine(color = topBarColor, start = Offset(secL, topY), end = Offset(secL + curtailPx, topY),
        strokeWidth = 2.5f, cap = StrokeCap.Round)
    drawLine(color = topBarColor, start = Offset(secR - curtailPx, topY), end = Offset(secR, topY),
        strokeWidth = 2.5f, cap = StrokeCap.Round)
    val midTopTxt = "Top: ${midTopRebar.barString} (0.22 Ln)"
    val midTopSize = fitTextSize(midTopTxt, cfg.annotationTextSmall * 0.85f, width - 8f)
    drawTextAnnotated(midTopTxt, clampedCenter(midTopTxt, midTopSize, secL + curtailPx / 2f, left + 4f, left + width - 4f), topY - 7f,
        topBarColor, midTopSize, center = true)

    // Middle strip bottom rebar (100% continuous)
    val botY = secY + slabThickPx - 6f
    // the design reference: 0.5 As continuous, 0.5 As bent up at 0.125 L
    drawLine(color = botBarColor, start = Offset(secL, botY), end = Offset(secR, botY),
        strokeWidth = 2.5f, cap = StrokeCap.Round)
    run {
        val bendX = spanPx * 0.125f
        val y2 = botY - 5f
        val yUp = secY + slabThickPx * 0.35f
        drawLine(color = botBarColor, start = Offset(secL + bendX, y2), end = Offset(secR - bendX, y2), strokeWidth = 2.5f, cap = StrokeCap.Round)
        drawLine(color = botBarColor, start = Offset(secL + bendX, y2), end = Offset(secL + bendX - 8f, yUp), strokeWidth = 2.5f, cap = StrokeCap.Round)
        drawLine(color = botBarColor, start = Offset(secR - bendX, y2), end = Offset(secR - bendX + 8f, yUp), strokeWidth = 2.5f, cap = StrokeCap.Round)
    }
    val midBotTxt = "Bottom: ${midBotRebar.barString} (0.5 As cont. + 0.5 As bent at 0.125 L)"
    val midBotSize = fitTextSize(midBotTxt, cfg.annotationTextSmall * 0.85f, width - 8f)
    drawTextAnnotated(midBotTxt, clampedCenter(midBotTxt, midBotSize, secL + spanPx / 2f, left + 4f, left + width - 4f), botY + 12f,
        botBarColor, midBotSize, center = true, bold = true)

    // Dimensions
    drawHorizontalDimension(secL, secR, secY + slabThickPx + 20f,
        "L = ${String.format("%.2f", lx)} m", dimColor, cfg.dimTextSize * 0.85f, 14f, cfg)
    drawVerticalDimension(secY, secY + slabThickPx, secR + 8f,
        "ts=${slabThickness.toInt()}mm", dimColor, cfg.dimTextSize * 0.85f, 16f, cfg)
}

// ============================================================================
// 5. BAR BENDING SCHEDULE (BBS) & DETAILING TABLE
// ============================================================================

private fun DrawScope.drawFlatSlabBBSTable(
    left: Float, top: Float, width: Float, height: Float,
    lx: Double, ly: Double, slabThickness: Double, columnWidth: Double, columnDepth: Double,
    colTopRebar: RebarResult, colBotRebar: RebarResult,
    midTopRebar: RebarResult, midBotRebar: RebarResult,
    topBarColor: Color, botBarColor: Color, dimColor: Color, textColor: Color,
    cfg: DrawingDimensionsConfig,
    bbsEntries: List<BbsEntry> = emptyList()
) {
    // The schedule rows come from BbsGenerator.generateFlatSlabBbs, the same source as the PDF
    // report: no estimated counts or cut lengths are drawn. When the schedule is withheld (the
    // SBC/ACI bar-length rules are not implemented) a note replaces the table, never fake rows.
    if (bbsEntries.isEmpty()) {
        drawTextAnnotated("BAR SCHEDULE NOT ISSUED", left + width / 2f, top + height * 0.35f,
            DrawingColorDefaults.UnsafeRed, cfg.annotationTextSmall * 1.1f, center = true, bold = true)
        drawTextAnnotated("(the results-panel note lists the reason)", left + width / 2f,
            top + height * 0.35f + cfg.annotationTextSmall * 1.8f,
            textColor, cfg.annotationTextSmall * 0.85f, center = true)
        return
    }

    val headers = listOf("Mark", "Dia mm", "Qty", "Len/bar mm", "Total kg")
    val us = java.util.Locale.US
    val rows = bbsEntries.map {
        listOf(it.barMark, it.diameter.toString(), it.count.toString(),
            it.totalLengthPerBar.toInt().toString(), String.format(us, "%.2f", it.totalWeightKg))
    }
    // BbsEntry.totalWeightKg is already the whole mark (count x per-bar weight) for the flat-slab layout.
    val grandTotal = bbsEntries.sumOf { it.totalWeightKg }

    // Shrink the table typography until the widest cell of every column fits; view-all gives this
    // quadrant half the sheet width.
    val colFracs = listOf(0.14f, 0.16f, 0.14f, 0.30f, 0.26f)
    val need = headers.indices.maxOf { c ->
        val cellW = (listOf(headers[c]) + rows.map { it[c] }).maxOf { it.length } * cfg.tableTextSize * 0.62f
        cellW / (colFracs[c] * width)
    }
    val scale = if (need > 1f) 1f / need else 1f
    // Height cap: nothing clips this table, so the header, every row and the total line must fit
    // the region it is given. Only shrinks when the region is genuinely too short.
    val needH = cfg.tableHeaderHeight + cfg.tableRowHeight * rows.size + cfg.annotationTextSmall * 2.4f
    val hCap = if (height > 0f && needH > height) height / needH else 1f
    val tcfg = cfg.copy(
        tableTextSize = cfg.tableTextSize * scale,
        tableRowHeight = cfg.tableRowHeight * scale.coerceAtLeast(0.7f) * hCap,
        tableHeaderHeight = cfg.tableHeaderHeight * scale.coerceAtLeast(0.7f) * hCap
    )

    drawResponsiveReinforcementTable(
        x = left, y = top,
        colWidths = colFracs.map { it * width },
        headers = headers,
        rows = rows,
        cfg = tcfg,
        headerBg = DrawingColorDefaults.TableHeaderBg,
        altRowBg = DrawingColorDefaults.TableRowAlt,
        textColor = textColor
    )

    val sumTxt = "Total Steel: ${String.format(us, "%.1f", grandTotal)} kg (12 m stock, bars over 12 m spliced; no hooks or edge anchorage)"
    val sumY = top + tcfg.tableHeaderHeight + tcfg.tableRowHeight * rows.size + 14f
    drawTextAnnotated(sumTxt, left + width / 2f, sumY,
        DrawingColorDefaults.SafeGreen, fitTextSize(sumTxt, cfg.annotationTextSmall, width), center = true, bold = true)
}
