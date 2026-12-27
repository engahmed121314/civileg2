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
 * ECP 201: seismic hazard, zone factor Z, soil type S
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
    /**
     * The hazard input the ag row came from, e.g. "Zone 3"; empty where the code's hazard input is not a zone. The
     * sheet carries it because the ag alone does not say which zone produced it, and the DXF subtitle names it.
     */
    zoneLabel: String = "",
    /**
     * Which spectrum of the code produced these numbers, e.g. "Type 2"; empty where the code has no such choice. It
     * rides beside the curve it drew: two columns of ECP 201's Table 8-3 are two different spectra, and a reader who
     * cannot see which one was drawn is reading a number without its basis.
     */
    spectrumLabel: String = "",
    /**
     * Why ag is the value in the table where the code puts a floor under it, e.g. "8-4-2-1 item 4"; empty otherwise.
     * A floored ag that looks like the zone's own value is the failure this row exists to prevent.
     */
    agBasis: String = "",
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
        DesignCode.ECP -> "ECP 201"
        DesignCode.ACI -> "ASCE 7"
        DesignCode.SBC -> "SBC 301-CR"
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
        drawCombinedSectionLabel(cfg.headerHeight, w, visibleSections, cfg, C.AccentCyan)

        // ── Section separator & zone label: Elevation ───────────────
        if (showElevation) {
            drawSectionSeparator(elevTop, w, "ELEVATION", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, elevTop + cfg.margin, "ELEV", cfg, forceArrowColor, headerBg)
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
            val bldTopY = elevTop + 20f
            val bldHeight = bldBase - bldTopY

            // Ground line
            drawLine(Color(0xFF888888), Offset(elevLeft, bldBase), Offset(elevLeft + elevW * 0.7f, bldBase), strokeWidth = 2f)
            drawHatchPattern(elevLeft, bldBase, elevW * 0.7f, 12f, spacing = 6f, angleDeg = -45f, color = C.SoilBrown.copy(alpha = 0.5f))

            // Floor levels and forces
            val floorStep = bldHeight / safeNumFloors.toFloat()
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
                    drawTextAnnotated(String.format(java.util.Locale.US, "F%d=%.1f", i, fi.force), arrowEndX + 4f, fy + 3f, forceArrowColor, cfg.annotationTextSmall)
                }
            }

            // Base shear arrow (large, at base)
            val vbArrowLen = 70f
            val vbStartX = bldCenterX - 20f
            val vbEndX = vbStartX - vbArrowLen
            drawLine(baseShearColor, Offset(vbStartX, bldBase), Offset(vbEndX, bldBase), strokeWidth = 2.5f)
            drawLine(baseShearColor, Offset(vbEndX, bldBase), Offset(vbEndX + 5f, bldBase - 4f), strokeWidth = 2.5f)
            drawLine(baseShearColor, Offset(vbEndX, bldBase), Offset(vbEndX + 5f, bldBase + 4f), strokeWidth = 2.5f)
            drawTextAnnotated(String.format(java.util.Locale.US, "Vb=%.1f", safeBaseShear), vbEndX - 5f, bldBase - 8f, baseShearColor, cfg.dimTextSize, bold = true)

            // Height dimension
            drawVerticalDimension(bldTopY, bldBase, bldCenterX - 40f, String.format(java.util.Locale.US, "H=%.1fm", safeHeight), dimColor, cfg.valueLabelTextSize, offset = -30f)

            // Floor labels
            for (i in 1..safeNumFloors) {
                val fy = bldBase - i * floorStep
                drawTextAnnotated("${i}F", bldCenterX - 30f, fy + 3f, dimColor, cfg.annotationTextSmall, center = true)
            }

            drawTextAnnotated("ELEVATION", elevLeft, bldBase + 18f, dimColor, cfg.dimTextSize, bold = true)
        } // end elevation view

        // ── Section separator & zone label: Spectrum ───────────────
        if (showSpectrum) {
            drawSectionSeparator(specTop, w, "SPECTRUM", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, specTop + cfg.margin, "SPEC", cfg, spectrumColor, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  RESPONSE SPECTRUM — Sa vs T curve
        // ══════════════════════════════════════════════════════════
        if (showSpectrum) {
            val specLeft = margin + 80f
            val specRight = w - margin

            drawTextAnnotated("RESPONSE SPECTRUM", specLeft, specTop + 4f, dimColor, cfg.dimTextSize, bold = true)

            val plotLeft = specLeft + 40f
            val plotRight = specRight - 20f
            val plotTop = specTop + 20f
            val plotBottom = specBottom - 20f
            val plotW = plotRight - plotLeft
            val plotH = plotBottom - plotTop

            // Axes
            drawLine(dimColor, Offset(plotLeft, plotBottom), Offset(plotRight, plotBottom), strokeWidth = 1f)
            drawLine(dimColor, Offset(plotLeft, plotTop), Offset(plotLeft, plotBottom), strokeWidth = 1f)
            drawTextAnnotated("T (s)", plotRight - 10f, plotBottom + 14f, dimColor, cfg.valueLabelTextSize)
            drawTextAnnotated("Sa (g)", plotLeft - 20f, plotTop + 4f, dimColor, cfg.valueLabelTextSize)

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
                    drawTextAnnotated(String.format(java.util.Locale.US, "%.2f", maxSa * gi / 4f), plotLeft - 22f, gy + 3f, dimColor, cfg.annotationTextSmall)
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
                    values.minByOrNull { abs(it.period - designPeriod) }?.spectralAcceleration ?: 0.0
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
            drawZoneLabel(margin, barTop + cfg.margin, "F-DIST", cfg, barColor, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  FORCE DISTRIBUTION — Bar chart
        // ══════════════════════════════════════════════════════════
        if (showForces) {
            if (barChartH > h * 0.05f) {
                val barLeft = margin + 80f
                val barRight = w - margin
                val barW = barRight - barLeft

                drawTextAnnotated("FORCE DISTRIBUTION", barLeft, barTop + 2f, dimColor, cfg.valueLabelTextSize, bold = true)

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

        // ── Section separator & zone label: Table ──────────────────
        if (showTable) {
            drawSectionSeparator(tblTop, w, "RESULTS", cfg, C.ExtensionGray, headerBg)
            drawZoneLabel(margin, tblTop + cfg.margin, "TABLE", cfg, C.DimensionWhite, headerBg)
        }

        // ══════════════════════════════════════════════════════════
        //  RESULTS TABLE
        // ══════════════════════════════════════════════════════════
        if (showTable) {
            val tblLeft = margin
            // Keep the table clear of the title block / result strip at the bottom-right.
            val tblWidth = (w - cfg.titleBlockWidth - 3 * margin).coerceAtLeast(w * 0.45f)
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
            // The basis rows are the ones the code makes a choice about: the zone behind ag, the spectrum column
            // behind the curve, and the clause that floored ag where it did. Each is printed only when the caller has
            // something to say, so an SBC or ASCE result keeps its eight rows and ECP's extra rows appear with it.
            val rows: List<List<String>> = buildList {
                add(listOf("Base Shear Fb", String.format(loc, "%.1f kN", safeBaseShear)))
                add(listOf("Total Weight W", String.format(loc, "%.0f kN", safeWeight)))
                if (zoneLabel.isNotBlank()) add(listOf("Seismic Zone", zoneLabel))
                add(listOf(zoneRowLabel, String.format(loc, "%.3f", zoneFactor)))
                if (agBasis.isNotBlank()) add(listOf("ag basis", agBasis))
                if (spectrumLabel.isNotBlank()) add(listOf("Spectrum", spectrumLabel))
                add(listOf(soilRowLabel, String.format(loc, "%.2f", soilFactor)))
                add(listOf("Importance I", String.format(loc, "%.2f", importanceFactor)))
                add(listOf("Response Mod. R", String.format(loc, "%.1f", responseModFactor)))
                add(listOf("Building Height", String.format(loc, "%.1f m", safeHeight)))
                add(listOf("Number of Floors", "$safeNumFloors"))
            }
            // Fit the rows into the space left below the table top instead of overflowing.
            val availH = (h - margin - tblTop - cfg.tableHeaderHeight).coerceAtLeast(rows.size * 8f)
            val fitRowH = minOf(cfg.tableRowHeight, availH / rows.size)

            drawReinforcementTable(
                x = tblLeft, y = tblTop,
                colWidths = colWidths,
                headers = headers,
                rows = rows,
                rowHeight = fitRowH,
                headerHeight = cfg.tableHeaderHeight,
                headerBg = tableHeaderBg,
                altRowBg = Color(0x1AFFFFFF),
                textColor = textColor,
                textSize = minOf(cfg.dimTextSize, fitRowH * 0.7f)
            )
        } // end results table

        // ── Responsive title block ────────────────────────────────
        drawSheetAnnotations(
            w - cfg.titleBlockWidth - cfg.margin,
            h - cfg.titleBlockHeight - cfg.margin,
            cfg,
            resultSummary
        )
        drawResponsiveTitleBlock(
            w - cfg.titleBlockWidth - cfg.margin,
            h - cfg.titleBlockHeight - cfg.margin,
            cfg,
            "CivilEG", "Seismic Detail", "1:100", "S-001", codeLabel,
            C.DimensionWhite, C.ExtensionGray
        )
    }
}
