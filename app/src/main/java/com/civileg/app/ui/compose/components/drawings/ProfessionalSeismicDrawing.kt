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
import com.civileg.app.domain.calculations.base.SpectrumValue
import com.civileg.app.domain.entities.DesignCode
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.*

/**
 * Professional Seismic Engineering Drawing
 * Renders building elevation (stick model with lateral forces),
 * response spectrum curve, force distribution bar chart,
 * and results table with key seismic parameters.
 *
 * ECP 201-2012: seismic hazard, zone factor Z, soil type S
 * ASCE 7-22:    equivalent lateral force procedure, Section 12.8
 * IBC 2021:     Cs = Sds / (R / Ie)
 */
data class FloorForce(
    val floorIndex: Int,
    val force: Double,
    val height: Double
)

@Composable
fun ProfessionalSeismicDrawing(
    buildingHeight: Double,
    totalWeight: Double,
    baseShear: Double,
    zoneFactor: Double,
    soilFactor: Double,
    importanceFactor: Double,
    responseModFactor: Double,
    numFloors: Int,
    floorForces: List<FloorForce>,
    viewMode: Int = 0,
    designCode: DesignCode = DesignCode.ECP,
    spectrumValues: List<SpectrumValue> = emptyList(),
    designPeriod: Double = 0.0,
    /** Sd(T1) from the engine; the marker uses it instead of the nearest plotted sample. */
    designSpectralAccel: Double? = null,
    resultSummary: DrawingResultSummary? = null,
    modifier: Modifier = Modifier
) {
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    InputGuard.positive("buildingHeight", buildingHeight)
    InputGuard.positive("totalWeight", totalWeight)
    InputGuard.positive("baseShear", baseShear)
    InputGuard.positive("zoneFactor", zoneFactor)
    InputGuard.positive("importanceFactor", importanceFactor)
    InputGuard.positive("responseModFactor", responseModFactor)

    // ── Code-reference annotation ──────────────────────────────────────────
    val codeLabel = when (designCode) {
        DesignCode.ECP -> "ECP 201-2012"
        DesignCode.ACI -> "ASCE 7-16"
        DesignCode.SBC -> "SBC 301-CR-2018"
    }
    // ── Responsive config ──────────────────────────────────────────────────
    val cfg = drawingDimensionsConfig()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxSize()
    ) {
        val w = size.width
        val h = size.height

        // ── Safety checks ─────────────────────────────────────────
        // InputGuard above already rejected non-positive inputs; the sheet shows the
        // calculated values as-is instead of raising them to fabricated minimums.
        val safeHeight = buildingHeight
        val safeWeight = totalWeight
        val safeBaseShear = baseShear
        val safeNumFloors = numFloors.coerceIn(1, 50)
        val safeFloors = if (floorForces.isNotEmpty()) floorForces else (1..safeNumFloors).map { i ->
            val fi = safeBaseShear * i / (safeNumFloors * (safeNumFloors + 1) / 2.0)
            FloorForce(i, fi, safeHeight * i / safeNumFloors)
        }
        val maxForce = (safeFloors.maxOfOrNull { it.force }?.coerceAtLeast(1.0)) ?: 1.0

        // ── Color Palette ──────────────────────────────────────────
        val C = DrawingColorDefaults
        val textColor = C.DimensionWhite
        val headerBg = Color(0x55333333)
        val dimColor = C.ExtensionGray
        val buildingColor = C.ConcreteGray
        val buildingFill = Color(0xFF4A4A4A)
        val forceArrowColor = C.UnsafeRed
        val baseShearColor = C.WarningOrange
        val spectrumColor = C.RebarBlue
        val barColor = C.SafeGreen
        val tableHeaderBg = Color(0x55333333)
        val hatchColor = Color(0x44AAAAAA)

        // ── Layout zones (viewMode-aware) ────────────────────────
        // A zone that the current view mode hides gets no band, no separator and no
        // label; every band starts below the visible band before it.
        val showElevation = viewMode == 0 || viewMode == 1
        val showSpectrum = viewMode == 0 || viewMode == 2
        val showForces = viewMode == 0 || viewMode == 3
        val showTable = viewMode == 0 || viewMode == 3

        val margin = cfg.margin
        val elevH = when (viewMode) { 1 -> h * 0.82f; 0 -> h * 0.27f; else -> 0f }
        val specH = when (viewMode) { 2 -> h * 0.80f; 0 -> h * 0.13f; else -> 0f }
        val barChartH = when (viewMode) { 3 -> h * 0.38f; 0 -> h * 0.13f; else -> 0f }

        val elevTop = maxOf(h * 0.05f, cfg.headerHeight + cfg.dimTextSize * 3.2f)
        val elevBottom = elevTop + elevH
        val specTop = if (showSpectrum) (if (showElevation) elevBottom + h * 0.02f else elevTop) else elevBottom
        val specBottom = specTop + specH
        val barTop = if (showForces) (if (showElevation || showSpectrum) specBottom + h * 0.01f else specTop) else specBottom
        val barBottom = barTop + barChartH
        val tblTop = if (showTable) (if (showForces && barChartH > 0f) barBottom + h * 0.02f else barTop + h * 0.02f) else barBottom

        // ══════════════════════════════════════════════════════════
        // HEADER
        // ══════════════════════════════════════════════════════════
        drawRect(color = headerBg, topLeft = Offset(0f, 0f), size = Size(w, cfg.headerHeight))
        drawTextAnnotated(
            "SEISMIC ANALYSIS — $codeLabel",
            w / 2f, cfg.headerHeight * 0.65f, textColor, cfg.headerTextSize, center = true, bold = true
        )

        // ── Combined section indicator (visible sections only) ──────
        val visibleSections = buildList {
            if (showElevation) add("Elevation")
            if (showSpectrum) add("Spectrum")
            if (showForces) add("Forces")
            if (showTable) add("Table")
        }
        // The helper draws its top bracket at y - 0.6 x text, so y = headerHeight puts that
        // line inside the header band. Shift the label one text height down to clear it.
        drawCombinedSectionLabel(cfg.headerHeight + cfg.annotationTextSmall, w, visibleSections, cfg, C.AccentCyan)

        // ── Section separator & zone label: Elevation ───────────────
        if (showElevation) {
            drawSectionSeparator(elevTop, w, "ELEVATION", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, elevTop + cfg.margin * 1.6f, "ELEV", cfg, forceArrowColor, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  BUILDING ELEVATION — Stick model with lateral forces
        // ══════════════════════════════════════════════════════════
        if (showElevation) {
            val elevLeft = margin + 80f
            val elevRight = w - margin
            val elevW = elevRight - elevLeft
            val drawH = elevH - 40f

            // Building stick
            val bldCenterX = elevLeft + elevW * 0.35f
            val bldBase = elevTop + drawH + 10f
            val bldTopY = elevTop + 40f
            val bldHeight = bldBase - bldTopY

            // Ground line
            drawLine(Color(0xFF888888), Offset(elevLeft, bldBase), Offset(elevLeft + elevW * 0.7f, bldBase), strokeWidth = 2f)
            drawHatchPattern(elevLeft, bldBase, elevW * 0.7f, 12f, spacing = 6f, angleDeg = -45f, color = C.SoilBrown.copy(alpha = 0.5f))

            // Floor levels and forces
            val floorStep = bldHeight / safeNumFloors.toFloat()
            // Dense buildings in a short band (All mode): per-floor tags and force labels would
            // print over each other, so only the arrows and the outline stay; the values are on
            // the force bars and in the schedule.
            val floorLabelsFit = floorStep >= cfg.annotationTextSmall * 1.15f
            for (i in 0..safeNumFloors) {
                val fy = bldBase - i * floorStep

                // Floor line
                val floorW = 40f + 10f * (i.toFloat() / safeNumFloors.toFloat())
                drawLine(buildingColor, Offset(bldCenterX - floorW / 2f, fy), Offset(bldCenterX + floorW / 2f, fy), strokeWidth = 2f)

                // Building outline (vertical line)
                if (i < safeNumFloors) {
                    drawLine(buildingColor, Offset(bldCenterX - floorW / 2f, fy), Offset(bldCenterX - floorW / 2f, fy - floorStep), strokeWidth = 1.5f)
                    drawLine(buildingColor, Offset(bldCenterX + floorW / 2f, fy), Offset(bldCenterX + floorW / 2f, fy - floorStep), strokeWidth = 1.5f)
                }

                // Lateral force arrow at each floor
                if (i > 0 && i <= safeFloors.size) {
                    val fi = safeFloors[i - 1]
                    val arrowLen = (fi.force / maxForce).toFloat() * 50f + 10f
                    val arrowStartX = bldCenterX + floorW / 2f + 5f
                    val arrowEndX = arrowStartX + arrowLen

                    // Arrow line
                    drawLine(forceArrowColor, Offset(arrowStartX, fy), Offset(arrowEndX, fy), strokeWidth = 1.5f)
                    // Arrow head
                    drawLine(forceArrowColor, Offset(arrowEndX, fy), Offset(arrowEndX - 4f, fy - 2.5f), strokeWidth = 1.5f)
                    drawLine(forceArrowColor, Offset(arrowEndX, fy), Offset(arrowEndX - 4f, fy + 2.5f), strokeWidth = 1.5f)

                    // Force label
                    if (floorLabelsFit) {
                        drawTextAnnotated(String.format(java.util.Locale.US, "F%d=%.1f", i, fi.force), arrowEndX + 4f, fy + 3f, forceArrowColor, cfg.annotationTextSmall)
                    }
                }
            }

            // Base shear arrow (large, at base)
            val vbArrowLen = 70f
            val vbStartX = bldCenterX - 20f
            val vbEndX = vbStartX - vbArrowLen
            drawLine(baseShearColor, Offset(vbStartX, bldBase), Offset(vbEndX, bldBase), strokeWidth = 2.5f)
            drawLine(baseShearColor, Offset(vbEndX, bldBase), Offset(vbEndX + 5f, bldBase - 4f), strokeWidth = 2.5f)
            drawLine(baseShearColor, Offset(vbEndX, bldBase), Offset(vbEndX + 5f, bldBase + 4f), strokeWidth = 2.5f)
            // A full text height above the base line; at -8 the label sat on the ground hatch.
            // Right-aligned at the arrow end: left-aligned it printed over the arrow and, where the
            // per-floor labels are kept, over the 1F tag at the same height.
            val vbText = String.format(java.util.Locale.US, "Vb=%.1f", safeBaseShear)
            val vbTextW = vbText.length * cfg.dimTextSize * 0.55f
            drawTextAnnotated(vbText, vbEndX - vbTextW - 6f, bldBase - cfg.dimTextSize, baseShearColor, cfg.dimTextSize, bold = true)

            // Height dimension
            drawVerticalDimension(bldTopY, bldBase, bldCenterX - 40f, String.format(java.util.Locale.US, "H=%.1fm", safeHeight), dimColor, cfg.valueLabelTextSize, offset = -30f)

            // Floor labels
            if (floorLabelsFit) {
                for (i in 1..safeNumFloors) {
                    val fy = bldBase - i * floorStep
                    drawTextAnnotated("${i}F", bldCenterX - 30f, fy + 3f, dimColor, cfg.annotationTextSmall, center = true)
                }
            }

        } // end elevation view

        // ── Section separator & zone label: Spectrum ───────────────
        if (showSpectrum) {
            drawSectionSeparator(specTop, w, "SPECTRUM", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, specTop + cfg.margin * 1.6f, "SPEC", cfg, spectrumColor, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  RESPONSE SPECTRUM — Sa vs T curve
        // ══════════════════════════════════════════════════════════
        if (showSpectrum) {
            val specLeft = margin + 80f
            val specRight = w - margin

            val plotLeft = specLeft + 40f
            val plotRight = specRight - 20f
            val plotTop = specTop + 34f
            val plotBottom = specBottom - 20f
            val plotW = plotRight - plotLeft
            val plotH = plotBottom - plotTop

            // Axes
            drawLine(dimColor, Offset(plotLeft, plotBottom), Offset(plotRight, plotBottom), strokeWidth = 1f)
            drawLine(dimColor, Offset(plotLeft, plotTop), Offset(plotLeft, plotBottom), strokeWidth = 1f)
            drawTextAnnotated("T (s)", plotRight - 10f, plotBottom + 28f, dimColor, cfg.valueLabelTextSize)
            // Vertical axis title centered on the axis; the horizontal caption sat on the top tick
            // label. In a short plot (All mode) even a vertical title is taller than the plot, so the
            // caption is left out there - the SPEC badge and the tick values carry it, and the
            // dedicated Spectrum view shows the title.
            val saCaption = "Sa (g)"
            val saCaptionW = saCaption.length * cfg.valueLabelTextSize * 0.55f
            if (plotH >= saCaptionW * 1.3f) {
                // plotLeft - 72: the right-aligned tick labels end at plotLeft - 6 and can start as
                // far left as about plotLeft - 48; the rotated glyphs reach about one text height
                // left of this x, so the title stays visibly clear of the mid-height 0.06 tick.
                drawTextAnnotated(saCaption, plotLeft - 72f, plotTop + plotH / 2f + saCaptionW / 2f, dimColor, cfg.valueLabelTextSize, rotation = -90f)
            }

            // The curve is the calculated spectrum passed in from the screen; nothing is
            // synthesized here, so the sheet always matches the numbers on screen.
            val values = spectrumValues.filter { it.period > 0.0 && it.spectralAcceleration > 0.0 }
            if (values.isNotEmpty() && plotW > 0f && plotH > 0f) {
                val maxT = values.maxOf { it.period }.toFloat()
                val maxSa = values.maxOf { it.spectralAcceleration }.toFloat()

                fun tx(t: Double) = plotLeft + (t / maxT).toFloat() * plotW
                fun ty(sa: Double) = plotBottom - (sa / maxSa).toFloat().coerceIn(0f, 1f) * plotH

                // Grid lines + tick labels
                for (gi in 1..4) {
                    val gy = plotBottom - gi * plotH / 4f
                    drawLine(Color(0x22FFFFFF), Offset(plotLeft, gy), Offset(plotRight, gy), strokeWidth = 0.5f)
                    // Right-aligned ending left of the axis; at plotLeft - 22 left-aligned the
                    // label crossed the axis line. On the short All-mode plot the four rows stack
                    // tighter than the text height, so only the gridlines are drawn there - the
                    // dedicated Spectrum view carries the values.
                    if (plotH >= cfg.annotationTextSmall * 6.5f) {
                        val tick = String.format(java.util.Locale.US, "%.2f", maxSa * gi / 4f)
                        drawTextAnnotated(tick, plotLeft - 6f - tick.length * cfg.annotationTextSmall * 0.55f, gy + 3f, dimColor, cfg.annotationTextSmall)
                    }
                }
                for (gi in 1..4) {
                    val gx = plotLeft + gi * plotW / 4f
                    drawLine(Color(0x22FFFFFF), Offset(gx, plotTop), Offset(gx, plotBottom), strokeWidth = 0.5f)
                    drawTextAnnotated(String.format(java.util.Locale.US, "%.1f", maxT * gi / 4f), gx, plotBottom + 14f, dimColor, cfg.annotationTextSmall, center = true)
                }

                // Calculated spectrum curve
                val path = Path()
                values.forEachIndexed { i, v ->
                    val px = tx(v.period)
                    val py = ty(v.spectralAcceleration)
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(path, color = spectrumColor, style = Stroke(width = 2f))

                // Design point at the fundamental period the calculation used
                val designSa = if (designPeriod > 0.0 && designPeriod <= maxT) {
                    designSpectralAccel ?: (values.minByOrNull { abs(it.period - designPeriod) }?.spectralAcceleration ?: 0.0)
                } else 0.0
                if (designSa > 0.0) {
                    val dpX = tx(designPeriod)
                    val dpY = ty(designSa)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    drawLine(spectrumColor, Offset(dpX, plotBottom), Offset(dpX, dpY), 1f, pathEffect = dash)
                    drawLine(spectrumColor, Offset(plotLeft, dpY), Offset(dpX, dpY), 1f, pathEffect = dash)
                    drawCircle(spectrumColor, radius = 4f, center = Offset(dpX, dpY))
                    drawTextAnnotated(
                        String.format(java.util.Locale.US, "T1=%.2fs", designPeriod),
                        (dpX + 8f).coerceAtMost(plotRight - 40f), dpY + 3f, spectrumColor, cfg.annotationTextSmall
                    )
                }
            }
        } // end spectrum view

        // ── Section separator & zone label: Forces ────────────────
        if (showForces) {
            drawSectionSeparator(barTop, w, "FORCES", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, barTop + cfg.margin * 1.6f, "F-DIST", cfg, barColor, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  FORCE DISTRIBUTION — Bar chart
        // ══════════════════════════════════════════════════════════
        if (showForces) {
            if (barChartH > h * 0.05f) {
                val barLeft = margin + 80f
                val barRight = w - margin
                val barW = barRight - barLeft

                val chartLeft = barLeft + 30f
                val chartRight = barRight - 20f
                val chartTop = barTop + 16f
                val chartBottom = barBottom - 14f
                val chartW = chartRight - chartLeft
                val chartH = chartBottom - chartTop

                // Axis
                drawLine(dimColor, Offset(chartLeft, chartBottom), Offset(chartRight, chartBottom), strokeWidth = 1f)
                drawLine(dimColor, Offset(chartLeft, chartTop), Offset(chartLeft, chartBottom), strokeWidth = 1f)

                // Bars
                val barStep = chartW / safeFloors.size.toFloat()
                val barWidthPx = barStep * 0.6f
                for ((idx, ff) in safeFloors.withIndex()) {
                    val bx = chartLeft + idx * barStep + barStep * 0.2f
                    val barH = (ff.force / maxForce).toFloat() * chartH
                    drawRect(color = barColor, topLeft = Offset(bx, chartBottom - barH), size = Size(barWidthPx, barH))
                    drawRect(color = barColor.copy(alpha = 0.8f), topLeft = Offset(bx, chartBottom - barH), size = Size(barWidthPx, barH), style = Stroke(width = 1f))
                    drawTextAnnotated("${ff.floorIndex}F", bx + barWidthPx / 2f, chartBottom + 12f, dimColor, cfg.annotationTextSmall, center = true)
                    drawTextAnnotated(String.format(java.util.Locale.US, "%.1f", ff.force), bx + barWidthPx / 2f, chartBottom - barH - 4f, textColor, 6f * density, center = true)
                }
            }
        } // end bar chart

        // ── Title block geometry (also the space the results table must avoid) ──
        // Compact title block drawn here: the shared block printed its labels over its values at this
        // width, and a 1:100 scale does not apply to a stick model.
        // Sized from the text, not from the shared block size, so the lines stay inside the frame.
        val tbSize = cfg.annotationTextSmall
        val tbLine = tbSize * 1.45f
        val tbW = maxOf(cfg.titleBlockWidth, tbSize * 0.62f * 16f + 12f)
        val tbH = tbLine * 3f + 8f
        val tbX = w - tbW - cfg.margin
        // Spectrum-only: the bottom right corner holds the T axis tick and label, so the block
        // moves to the empty top right corner of the plot.
        val tbY = if (viewMode == 2) specTop + cfg.margin else h - tbH - cfg.margin

        // ── Section separator & zone label: Table ──────────────────
        if (showTable) {
            drawSectionSeparator(tblTop, w, "RESULTS", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, tblTop + cfg.margin * 1.6f, "TABLE", cfg, C.DimensionWhite, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  RESULTS TABLE
        // ══════════════════════════════════════════════════════════
        if (showTable) {
            val tblLeft = margin
            // Keep the table clear of the title block / result strip at the bottom-right.
            // Reserve the block's real (text-sized) width, not the shared config's smaller one.
            val tblWidth = (w - tbW - 3 * margin).coerceAtLeast(w * 0.45f)
            val headers = listOf("Parameter", "Value")
            val colWidths = listOf(tblWidth * 0.55f, tblWidth * 0.45f)
            val loc = java.util.Locale.US
            // Row labels follow the code the result was calculated with.
            val zoneRowLabel = when (designCode) {
                DesignCode.ECP -> "Zone Factor ag (g)"
                DesignCode.ACI -> "SDS (g)"
                DesignCode.SBC -> "Ss (g)"
            }
            val soilRowLabel = when (designCode) {
                DesignCode.ECP -> "Soil Factor S"
                DesignCode.ACI -> "Site Coeff. Fa"
                DesignCode.SBC -> "Site Coeff. Fa"
            }
            val rows = listOf(
                listOf("Base Shear Vb", String.format(loc, "%.1f kN", safeBaseShear)),
                listOf("Total Weight W", String.format(loc, "%.0f kN", safeWeight)),
                listOf(zoneRowLabel, String.format(loc, "%.3f", zoneFactor)),
                listOf(soilRowLabel, String.format(loc, "%.2f", soilFactor)),
                listOf("Importance I", String.format(loc, "%.2f", importanceFactor)),
                listOf("Response Mod. R", String.format(loc, "%.1f", responseModFactor)),
                listOf("Building Height", String.format(loc, "%.1f m", safeHeight)),
                listOf("Number of Floors", "$safeNumFloors")
            )
            // The RESULTS separator pill and the TABLE badge hang below tblTop; the table body
            // starts clear of both or the badge prints over the first rows and the pill over "Value".
            val tableBodyTop = tblTop + cfg.margin * 1.6f + (cfg.annotationTextSmall * 1.5f + cfg.margin * 0.2f) + cfg.margin * 0.5f
            // Fit the rows into the space left below the table top instead of overflowing.
            val availH = (h - margin - tableBodyTop - cfg.tableHeaderHeight).coerceAtLeast(rows.size * 8f)
            // Row height floor: below ~1.45 x the smallest annotation text the cell text is
            // unreadable. Prefer a slight overflow over text nobody can read.
            val fitRowH = minOf(cfg.tableRowHeight, availH / rows.size).coerceAtLeast(cfg.annotationTextSmall * 1.45f)

            drawReinforcementTable(
                x = tblLeft, y = tableBodyTop,
                colWidths = colWidths,
                headers = headers,
                rows = rows,
                rowHeight = fitRowH,
                headerHeight = cfg.tableHeaderHeight,
                headerBg = tableHeaderBg,
                altRowBg = Color(0x1AFFFFFF),
                textColor = textColor,
                textSize = minOf(cfg.dimTextSize, fitRowH * 0.7f).coerceAtLeast(cfg.annotationTextSmall)
            )
        } // end results table

        // ── Responsive title block (geometry computed above, next to the table layout) ──
        drawRect(C.ExtensionGray, Offset(tbX, tbY), Size(tbW, tbH), style = Stroke(width = 1f))
        // Three short lines inside the block; the code name is already in the sheet header.
        drawTextAnnotated("CivilEG  S-001", tbX + 6f, tbY + tbLine * 1f, C.DimensionWhite, tbSize, bold = true)
        drawTextAnnotated("Seismic Detail", tbX + 6f, tbY + tbLine * 2f, C.DimensionWhite, tbSize)
        drawTextAnnotated("Not to scale", tbX + 6f, tbY + tbLine * 3f, C.ExtensionGray, tbSize)
    }
}
