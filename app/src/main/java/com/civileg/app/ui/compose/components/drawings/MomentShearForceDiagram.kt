package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.ui.components.AppText

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Interactive Moment & Shear Force Diagram for beams.
 * Shows bending moment and shear force diagrams with tap-to-read values.
 *
 * Supports the five members of CalculatorEngine.SupportType: hinged-hinged, roller-hinged, fixed-hinged,
 * fixed-fixed and cantilever. The support is read only when this component computes its own curves; when the
 * caller passes momentValues and shearValues, the caller's curves are drawn as given.
 */
@Composable
fun MomentShearForceDiagram(
    // Beam parameters
    span: Double,                    // m
    // The design's own enum, not a string. A string could name a support this component does not model and
    // land silently in a default curve; the enum makes that unrepresentable and a new member a compile error.
    // It is consulted only on the path where this component computes its own curves (see momentData/shearData
    // below): when the caller supplies both, the support is never read and nothing here raises on its account.
    supportType: CalculatorEngine.SupportType = CalculatorEngine.SupportType.HINGED_HINGED,
    deadLoad: Double = 0.0,         // kN/m
    liveLoad: Double = 0.0,         // kN/m
    appliedMoment: Double = 0.0,    // kN.m (max moment from design)
    appliedShear: Double = 0.0,     // kN (max shear from design)
    designCode: com.civileg.app.domain.entities.DesignCode = com.civileg.app.domain.entities.DesignCode.ECP,
    // Diagram data (optional - if provided, overrides calculated diagrams)
    momentValues: List<Pair<Float, Float>>? = null, // (x_ratio, moment_value)
    shearValues: List<Pair<Float, Float>>? = null,  // (x_ratio, shear_value)
    // Style
    showMoment: Boolean = true,
    showShear: Boolean = true,
    modifier: Modifier = Modifier
) {
    // ── InputGuard: validate key dimensions before drawing ─────────────────
    // Beam span must be positive; zero/negative produces invalid diagrams.
    // InputGuard raises IllegalArgumentException on invalid input (ADR-010).
    InputGuard.positive("span", span)
    InputGuard.nonNegative("deadLoad", deadLoad)
    InputGuard.nonNegative("liveLoad", liveLoad)

    // ── Code-reference annotation ──────────────────────────────────────────
    // ECP 203: γ_f = 1.4D + 1.6L, moment coefficients per ECP
    // ACI 318:  γ_f = 1.2D + 1.6L, moment coefficients per ACI
    // SBC 304: γ_f = 1.2D + 1.6L (same as ACI)
    // Note: load factors are already applied via designCode.getDeadLoadFactor/getLiveLoadFactor
    val codeLabel = designCode.version  // e.g. "ECP 203 (edition not verified)"

    val txtBendingTitle = stringResource(R.string.msf_bending_title)
    val txtShearTitle = stringResource(R.string.msf_shear_title)
    var selectedPoint by remember { mutableStateOf<Offset?>(null) }
    var selectedMoment by remember { mutableStateOf(0f) }
    var selectedShear by remember { mutableStateOf(0f) }

    // Calculate diagrams if not provided - use code-specific load factors
    val wu = (deadLoad * designCode.getDeadLoadFactor() + liveLoad * designCode.getLiveLoadFactor())
    val momentData = momentValues ?: calculateMomentDiagram(span, wu, supportType)
    val shearData = shearValues ?: calculateShearDiagram(span, wu, supportType)

    val maxMoment = momentData.maxOfOrNull { abs(it.second) } ?: 1f
    val maxShear = shearData.maxOfOrNull { abs(it.second) } ?: 1f

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A2E)),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    AppText(stringResource(R.string.msf_analysis), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    AppText(stringResource(R.string.msf_subtitle), color = Color(0xAAFFFFFF), fontSize = 10.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                // Legend
                if (showMoment) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(modifier = Modifier.size(12.dp)) {
                            drawLine(Color(0xFF4A90D9), Offset(0f, 6f), Offset(12f, 6f), 3f)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        AppText("M (kN.m)  max ${"%.1f".format(appliedMoment)}", color = Color(0xFF4A90D9), fontSize = 10.sp, maxLines = 1, softWrap = false)
                    }
                }
                if (showShear) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(modifier = Modifier.size(12.dp)) {
                            drawLine(Color(0xFFE74C3C), Offset(0f, 6f), Offset(12f, 6f), 3f)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        AppText("V (kN)  max ${"%.1f".format(appliedShear)}", color = Color(0xFFE74C3C), fontSize = 10.sp, maxLines = 1, softWrap = false)
                    }
                }
            }

            // Diagrams
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (showMoment && showShear) 280.dp else 160.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            try {
                                selectedPoint = offset
                                val denom = size.width - 100f
                                val xRatio = if (denom > 1f && offset.x.isFinite()) ((offset.x - 50f) / denom).coerceIn(0f, 1f) else 0f
                                selectedMoment = interpolate(momentData, xRatio)
                                selectedShear = interpolate(shearData, xRatio)
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                    .drawWithCache {
                        val marginL = 50f; val marginR = 50f; val marginT = 20f
                        val diagramW = size.width - marginL - marginR

                        // Layout and geometry for both diagrams, built once per size or data change.
                        // They used to be built inside the draw lambda, so four paths, two Paints, two
                        // Typefaces and three dash effects were allocated again on every frame.
                        val momentGeometry = if (showMoment) {
                            val diagramH = if (showShear) size.height * 0.45f else size.height - 40f
                            val baseY = marginT + diagramH * 0.7f
                            val scale = (diagramH * 0.6f) / maxOf(maxMoment, 0.1f)
                            diagramGeometry(momentData, marginL, diagramW, baseY, scale, marginT)
                        } else null

                        val shearGeometry = if (showShear) {
                            val shearLayout = if (showMoment) {
                                val mEnd = (size.height * 0.45f + 30f)
                                Pair(mEnd, size.height - marginT - 20f)
                            } else {
                                Pair(marginT, size.height - 40f)
                            }
                            val shearLayoutTop = shearLayout.first + 20f
                            val shearLayoutH = shearLayout.second - shearLayout.first - 20f
                            val baseY = shearLayoutTop + shearLayoutH * 0.5f
                            val scale = (shearLayoutH * 0.4f) / maxOf(maxShear, 0.1f)
                            diagramGeometry(shearData, marginL, diagramW, baseY, scale, shearLayoutTop)
                        } else null

                        val momentTitlePaint = titlePaint(0xFF4A90D9)
                        val shearTitlePaint = titlePaint(0xFFE74C3C)
                        val dashBaseline = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)
                        val dashSelected = PathEffect.dashPathEffect(floatArrayOf(2f, 2f), 0f)

                        onDrawBehind {
                            val moment = momentGeometry
                            if (moment != null) {
                                // Title
                                drawContext.canvas.nativeCanvas.apply {
                                    drawText(txtBendingTitle, marginL, marginT - 2f, momentTitlePaint)
                                }

                                // Baseline
                                drawLine(
                                    Color(0x55FFFFFF), Offset(marginL, moment.baseY), Offset(marginL + diagramW, moment.baseY),
                                    1f, pathEffect = dashBaseline
                                )

                                // Fill + Line
                                drawPath(moment.fillPath, Color(0xFF4A90D9).copy(alpha = 0.2f))
                                drawPath(moment.linePath, Color(0xFF4A90D9), style = Stroke(2.5f))

                                // Max/min annotations
                                annotateValue(marginL + moment.maxEntry.first * diagramW, moment.baseY - moment.maxEntry.second * moment.scale - 12f, "%.1f".format(moment.maxEntry.second), Color(0xFF4A90D9))
                                if (abs(moment.minEntry.second - moment.maxEntry.second) > 0.1f) {
                                    annotateValue(marginL + moment.minEntry.first * diagramW, moment.baseY - moment.minEntry.second * moment.scale + 18f, "%.1f".format(moment.minEntry.second), Color(0xFF4A90D9))
                                }

                                // Zero line label
                                drawTextAnnotated("0", marginL - 15f, moment.baseY + 4f, Color(0xAAFFFFFF), 12f)
                            }

                            val shear = shearGeometry
                            if (shear != null) {
                                // Title
                                drawContext.canvas.nativeCanvas.apply {
                                    drawText(txtShearTitle, marginL, shear.titleY - 2f, shearTitlePaint)
                                }

                                // Baseline
                                drawLine(
                                    Color(0x55FFFFFF), Offset(marginL, shear.baseY), Offset(marginL + diagramW, shear.baseY),
                                    1f, pathEffect = dashBaseline
                                )

                                // Fill + Line
                                drawPath(shear.fillPath, Color(0xFFE74C3C).copy(alpha = 0.15f))
                                drawPath(shear.linePath, Color(0xFFE74C3C), style = Stroke(2.5f))

                                // Annotations
                                annotateValue(marginL + shear.maxEntry.first * diagramW, shear.baseY - shear.maxEntry.second * shear.scale - 12f, "%.1f".format(shear.maxEntry.second), Color(0xFFE74C3C))
                                if (abs(shear.minEntry.second - shear.maxEntry.second) > 0.1f) {
                                    annotateValue(marginL + shear.minEntry.first * diagramW, shear.baseY - shear.minEntry.second * shear.scale + 18f, "%.1f".format(shear.minEntry.second), Color(0xFFE74C3C))
                                }
                            }

                            // X-axis labels
                            drawTextAnnotated("0", marginL, size.height - 2f, Color(0xAAFFFFFF), 12f, center = true)
                            drawTextAnnotated("L/2", marginL + diagramW / 2f, size.height - 2f, Color(0xAAFFFFFF), 12f, center = true)
                            drawTextAnnotated("L", marginL + diagramW, size.height - 2f, Color(0xAAFFFFFF), 12f, center = true)

                            // Selected point indicator
                            selectedPoint?.let { pt ->
                                val xRatio = ((pt.x - marginL) / diagramW).coerceIn(0f, 1f)
                                val px = marginL + xRatio * diagramW
                                drawLine(Color(0x88FFFFFF), Offset(px, marginT), Offset(px, size.height - 15f), 1f,
                                    pathEffect = dashSelected)
                                drawCircle(Color.White, radius = 5f, center = Offset(px, pt.y))
                                drawCircle(Color(0xFF1A1A2E), radius = 3f, center = Offset(px, pt.y))
                            }
                        }
                    }
            )

            // Selected value tooltip
            if (selectedPoint != null) {
                Surface(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        AppText("x/L = ${"%.2f".format(((selectedPoint!!.x - 50f) / (800f - 100f)).coerceIn(0f, 1f))}",
                            color = Color.White, fontSize = 11.sp)
                        AppText("M = ${"%.1f".format(selectedMoment)} kN.m",
                            color = Color(0xFF4A90D9), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        AppText("V = ${"%.1f".format(selectedShear)} kN",
                            color = Color(0xFFE74C3C), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Key values
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ValueChip(stringResource(R.string.msf_max_m), "${"%.1f".format(appliedMoment)} kN.m", Color(0xFF4A90D9))
                ValueChip(stringResource(R.string.msf_max_v), "${"%.1f".format(appliedShear)} kN", Color(0xFFE74C3C))
                ValueChip("Wu", "${"%.1f".format(wu)} kN/m", Color(0xFF9B59B6))
            }
        }
    }
}

@Composable
private fun ValueChip(label: String, value: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AppText(label, color = color.copy(alpha = 0.7f), fontSize = 9.sp)
            AppText(value, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

// ==================== Diagram Calculations ====================

internal fun calculateMomentDiagram(
    span: Double,
    wu: Double,
    supportType: CalculatorEngine.SupportType
): List<Pair<Float, Float>> {
    val n = 50
    // Exhaustive over the enum, with no else arm: a support added later must be given a curve here before this
    // compiles, instead of falling into a default curve as the string version did.
    return when (supportType) {
        CalculatorEngine.SupportType.HINGED_HINGED,
        CalculatorEngine.SupportType.ROLLER_HINGED -> {
            // M(x) = wu * x * (L - x) / 2, parabolic
            (0..n).map { i ->
                val x = i.toFloat() / n
                val m = (wu * x * (1 - x) * span * span / 2f).toFloat()
                x to m
            }
        }
        CalculatorEngine.SupportType.FIXED_FIXED -> {
            // M(x) = wu*L²/12 * (6*x/L * (1-x/L) - 1)
            (0..n).map { i ->
                val x = i.toFloat() / n
                val m = (wu * span * span / 12f * (6f * x * (1 - x) - 1f)).toFloat()
                x to m
            }
        }
        CalculatorEngine.SupportType.FIXED_HINGED -> {
            // Propped cantilever, fixed at x = 0 and hinged at x = L, x as a fraction of L:
            //   M(x) = -wu*L²/8 × (1 - x)(1 - 4x)
            // Fixed end -wu*L²/8, contraflexure at x = L/4, midspan +wu*L²/16, hinge 0.
            // The curve this replaces was wu*L²/8 × (1 - x)(1 - 2x), which put +wu*L²/8 at the fixed end, where
            // the moment is hogging, and zero at midspan, where it is +wu*L²/16.
            (0..n).map { i ->
                val x = i.toFloat() / n
                val m = (-wu * span * span / 8f * (1 - x) * (1 - 4 * x)).toFloat()
                x to m
            }
        }
        CalculatorEngine.SupportType.CANTILEVER -> {
            // M(x) = -wu * x² / 2
            (0..n).map { i ->
                val x = i.toFloat() / n
                val m = (-wu * x * x * span * span / 2f).toFloat()
                x to m
            }
        }
    }
}

internal fun calculateShearDiagram(
    span: Double,
    wu: Double,
    supportType: CalculatorEngine.SupportType
): List<Pair<Float, Float>> {
    val n = 50
    return when (supportType) {
        CalculatorEngine.SupportType.HINGED_HINGED,
        CalculatorEngine.SupportType.ROLLER_HINGED -> {
            // V(x) = wu * (L/2 - x)
            (0..n).map { i ->
                val x = i.toFloat() / n
                val v = (wu * span / 2f * (1f - 2f * x)).toFloat()
                x to v
            }
        }
        CalculatorEngine.SupportType.FIXED_FIXED -> {
            // V(x) = wu * (L/2 - x)
            (0..n).map { i ->
                val x = i.toFloat() / n
                val v = (wu * span / 2f * (1f - 2f * x)).toFloat()
                x to v
            }
        }
        CalculatorEngine.SupportType.FIXED_HINGED -> {
            // Propped cantilever: V(x) = 5/8 wu*L - wu*x
            // reaction at the fixed end = 5/8 wu*L, at the hinge = 3/8 wu*L
            (0..n).map { i ->
                val x = i.toFloat() / n
                val v = (wu * span * 5f / 8f - wu * span * x).toFloat()
                x to v
            }
        }
        CalculatorEngine.SupportType.CANTILEVER -> {
            // V(x) = -wu * (L - x)
            (0..n).map { i ->
                val x = i.toFloat() / n
                val v = (-wu * span * (1f - x)).toFloat()
                x to v
            }
        }
    }
}

private fun interpolate(data: List<Pair<Float, Float>>, xRatio: Float): Float {
    if (data.isEmpty()) return 0f
    if (xRatio <= data.first().first) return data.first().second
    if (xRatio >= data.last().first) return data.last().second

    for (i in 0 until data.size - 1) {
        if (xRatio >= data[i].first && xRatio <= data[i + 1].first) {
            val t = (xRatio - data[i].first) / (data[i + 1].first - data[i].first)
            return data[i].second + t * (data[i + 1].second - data[i].second)
        }
    }
    return 0f
}

/**
 * The geometry of one diagram: where its baseline sits, the scale from kN or kN.m to pixels, and the
 * two paths plus the extreme points that the draw pass needs.
 *
 * It exists so that a frame draws what was built once. Before this, the fill path, the line path, the
 * max and min lookups, two Paints, two Typefaces and the dash effects were all built inside the draw
 * lambda, on every frame.
 */
private class DiagramGeometry(
    val baseY: Float,
    val scale: Float,
    val titleY: Float,
    val fillPath: Path,
    val linePath: Path,
    val maxEntry: Pair<Float, Float>,
    val minEntry: Pair<Float, Float>
)

private fun diagramGeometry(
    data: List<Pair<Float, Float>>,
    marginL: Float,
    diagramW: Float,
    baseY: Float,
    scale: Float,
    titleY: Float
): DiagramGeometry {
    val fillPath = Path().apply {
        moveTo(marginL, baseY)
        data.forEach { (xr, value) ->
            lineTo(marginL + xr * diagramW, baseY - value * scale)
        }
        lineTo(marginL + diagramW, baseY)
        close()
    }
    val linePath = Path().apply {
        data.forEachIndexed { i, (xr, value) ->
            val px = marginL + xr * diagramW
            val py = baseY - value * scale
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
    }
    return DiagramGeometry(
        baseY = baseY,
        scale = scale,
        titleY = titleY,
        fillPath = fillPath,
        linePath = linePath,
        // The same non-null expectation the draw body had; a diagram always carries points.
        maxEntry = data.maxByOrNull { it.second }!!,
        minEntry = data.minByOrNull { it.second }!!
    )
}

/** One diagram title paint, built once per cached block rather than once per frame. */
private fun titlePaint(argb: Long): android.graphics.Paint = android.graphics.Paint().apply {
    color = argb.toInt()
    textSize = 14f
    isAntiAlias = true
    typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
}

private fun DrawScope.annotateValue(x: Float, y: Float, text: String, color: Color) {
    drawTextAnnotated(text, x, y, color, 14f, center = true)
}
