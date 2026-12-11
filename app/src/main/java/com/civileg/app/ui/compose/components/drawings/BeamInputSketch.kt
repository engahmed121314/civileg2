package com.civileg.app.ui.compose.components.drawings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.beam.BeamSketchLayout
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.theme.AppFontSize

/**
 * What the live sketch on the beam input page draws.
 *
 * Every number in it comes from one of two places: the page's own fields (the section size, the span, the
 * support) or the design's result (the bars, the stirrups, the zones). Nothing is derived here, so a
 * section the design did not produce cannot appear in the sketch. [designed] is false while the fields
 * hold inputs no result was computed for: the sketch then draws the concrete outline and its dimensions
 * and says the bars come after Design, instead of drawing a bar set nobody designed.
 */
data class BeamSketchInput(
    /** Section width b, mm, as typed. */
    val widthMm: Double,
    /** Overall depth h, mm, as typed. */
    val depthMm: Double,
    /** Effective span, mm, as typed. */
    val spanMm: Double,
    /** Distance from the concrete face to the stirrup, mm: the cover the page's sheet draws with. */
    val coverMm: Double,
    val supportType: CalculatorEngine.SupportType,
    val bottomBars: Int = 0,
    val bottomDiaMm: Int = 0,
    val topBars: Int = 0,
    val topDiaMm: Int = 0,
    val stirrupDiaMm: Int = 0,
    val stirrupSpacingMm: Double = 0.0,
    /** The result's stirrup zones along the beam, mm, in order. Empty when the design reports none. */
    val zoneLengthsMm: List<Double> = emptyList(),
    /** True only when a result exists for exactly these inputs. */
    val designed: Boolean = false
)

/**
 * The section A-A and the elevation the beam input page shows beside its fields.
 *
 * The section carries the member outline with b and h dimensioned, the stirrup line at the cover and the
 * designed bars in the face they belong to, each face called out by count and diameter. The elevation
 * carries the same member seen from the side, its supports as chosen, the dimension chain along the span
 * (the design's stirrup zones when it reports them, one overall dimension when it does not) and the cut
 * mark of the section above.
 *
 * Both are drawn to one scale from the same [BeamSketchLayout] arithmetic, so the sketch cannot show a
 * bar outside its stirrup or a chain that stops short of the beam.
 */
@Composable
fun BeamInputSketch(data: BeamSketchInput, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppText(
                stringResource(R.string.beam_sketch_section),
                fontSize = AppFontSize.Small,
                color = colors.primary
            )
            if (!(data.widthMm > 0.0) || !(data.depthMm > 0.0) || !(data.spanMm > 0.0)) {
                // Nothing to scale against, including the empty or half-typed field that parses to NaN: say so
                // rather than draw a section of a size nobody entered.
                AppText(
                    stringResource(R.string.beam_sketch_enter_dimensions),
                    fontSize = AppFontSize.Small,
                    color = colors.onSurfaceVariant
                )
                return@Column
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(196.dp)) {
                drawSketchSection(data, colors.outline, colors.surfaceVariant, colors.primary, colors.secondary, colors.tertiary, colors.onSurfaceVariant)
            }
            AppText(
                stringResource(R.string.beam_sketch_elevation),
                fontSize = AppFontSize.Small,
                color = colors.primary
            )
            Canvas(modifier = Modifier.fillMaxWidth().height(104.dp)) {
                drawSketchElevation(data, colors.outline, colors.onSurfaceVariant, colors.error, colors.onSurfaceVariant)
            }
            AppText(
                stringResource(
                    if (data.designed) R.string.beam_sketch_cut_at_midspan else R.string.beam_sketch_bars_after_design
                ),
                fontSize = AppFontSize.Tiny,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/** Section A-A: outline, stirrup line, the bars of each face, b and h dimensioned, one callout per face. */
private fun DrawScope.drawSketchSection(
    data: BeamSketchInput,
    outline: Color,
    concreteFill: Color,
    barColor: Color,
    topBarColor: Color,
    stirrupColor: Color,
    dimensionColor: Color
) {
    val pad = 8.dp.toPx()
    val dimensionLeft = 26.dp.toPx()   // the h dimension and its rotated text
    val dimensionBottom = 22.dp.toPx() // the b dimension and its text
    val calloutRight = size.width * 0.30f
    val textSize = AppFontSize.Tiny.toPx()

    val availW = size.width - pad - dimensionLeft - calloutRight
    val availH = size.height - pad - dimensionBottom
    val scale = BeamSketchLayout.scaleToFit(availW, availH, data.widthMm, data.depthMm)
    if (scale <= 0f) return

    val w = data.widthMm.toFloat() * scale
    val h = data.depthMm.toFloat() * scale
    val left = pad + dimensionLeft + (availW - w) / 2f
    val top = pad + (availH - h) / 2f
    val right = left + w
    val bottom = top + h

    drawRect(concreteFill, Offset(left, top), Size(w, h))
    drawRect(outline, Offset(left, top), Size(w, h), style = Stroke(1.5f))

    val coverPx = (data.coverMm * scale).toFloat()
    val stirrupPx = (data.stirrupDiaMm * scale).toFloat()
    val stirrupInset = coverPx.coerceAtMost(minOf(w, h) / 3f)
    // The stirrup line and the bars are the design's, so neither is drawn before one exists: a stirrup drawn
    // on a section nobody designed would be the page asserting a bar position it has no result for.
    if (data.designed) {
        drawStirrupRect(left + stirrupInset, top + stirrupInset, w - 2 * stirrupInset, h - 2 * stirrupInset, stirrupColor)
    }

    val barInset = stirrupInset + stirrupPx
    val usableW = w - 2 * barInset
    val bottomRadius = maxOf((data.bottomDiaMm / 2f) * scale, 2.5f)
    val topRadius = maxOf((data.topDiaMm / 2f) * scale, 2.5f)
    val bottomY = bottom - barInset - bottomRadius
    val topY = top + barInset + topRadius

    if (data.designed) {
        BeamSketchLayout.barCentres(left + barInset, usableW, bottomRadius, data.bottomBars).forEach { x ->
            drawCircle(barColor, bottomRadius, Offset(x, bottomY))
        }
        BeamSketchLayout.barCentres(left + barInset, usableW, topRadius, data.topBars).forEach { x ->
            drawCircle(topBarColor, topRadius, Offset(x, topY))
        }
    }

    // b across the bottom, h up the left side, both read off the same scale the bars were placed with.
    drawHorizontalDimension(left, right, bottom, "${data.widthMm.toInt()}", dimensionColor, textSize, offset = 8.dp.toPx())
    drawVerticalDimension(top, bottom, left, "${data.depthMm.toInt()}", dimensionColor, textSize, offset = -dimensionLeft + 12.dp.toPx())

    if (data.designed) {
        val calloutX = right + 8.dp.toPx()
        if (data.bottomBars > 0 && data.bottomDiaMm > 0) {
            drawLine(dimensionColor, Offset(right + 2f, bottomY), Offset(calloutX - 2f, bottomY), 0.8f)
            drawTextAnnotated(
                "${data.bottomBars}Ø${data.bottomDiaMm}",
                calloutX, bottomY + textSize / 3f, barColor, textSize
            )
        }
        if (data.topBars > 0 && data.topDiaMm > 0) {
            drawLine(dimensionColor, Offset(right + 2f, topY), Offset(calloutX - 2f, topY), 0.8f)
            drawTextAnnotated(
                "${data.topBars}Ø${data.topDiaMm}",
                calloutX, topY + textSize / 3f, topBarColor, textSize
            )
        }
        if (data.stirrupDiaMm > 0) {
            val stirrupY = (topY + bottomY) / 2f
            drawLine(dimensionColor, Offset(right + 2f, stirrupY), Offset(calloutX - 2f, stirrupY), 0.8f)
            drawTextAnnotated(
                "Ø${data.stirrupDiaMm}@${data.stirrupSpacingMm.toInt()}",
                calloutX, stirrupY + textSize / 3f, stirrupColor, textSize
            )
        }
    }
}

/** The same member from the side: supports as chosen, the dimension chain along the span, the cut mark. */
private fun DrawScope.drawSketchElevation(
    data: BeamSketchInput,
    outline: Color,
    supportColor: Color,
    cutColor: Color,
    dimensionColor: Color
) {
    val pad = 6.dp.toPx()
    val supportSize = 10.dp.toPx()
    val dimensionBottom = 24.dp.toPx()
    val textSize = AppFontSize.Tiny.toPx()

    val availW = size.width - 2 * pad - 2 * supportSize
    val availH = size.height - 2 * pad - supportSize - dimensionBottom
    val scale = BeamSketchLayout.scaleToFit(availW, availH, data.spanMm, data.depthMm)
    if (scale <= 0f) return

    val w = data.spanMm.toFloat() * scale
    val h = data.depthMm.toFloat() * scale
    val left = pad + supportSize + (availW - w) / 2f
    val top = pad + (availH - h) / 2f
    val right = left + w
    val bottom = top + h

    drawRect(outline, Offset(left, top), Size(w, h), style = Stroke(1.5f))

    when (data.supportType) {
        CalculatorEngine.SupportType.HINGED_HINGED -> {
            drawPinSupport(left, bottom, supportSize, supportColor)
            drawPinSupport(right, bottom, supportSize, supportColor)
        }
        CalculatorEngine.SupportType.ROLLER_HINGED -> {
            drawPinSupport(left, bottom, supportSize, supportColor)
            drawRollerSupport(right, bottom, supportSize, supportColor)
        }
        CalculatorEngine.SupportType.FIXED_FIXED -> {
            drawFixedSupport(left - supportSize, top, supportSize, h, supportColor)
            drawFixedSupport(right, top, supportSize, h, supportColor)
        }
        CalculatorEngine.SupportType.FIXED_HINGED -> {
            drawFixedSupport(left - supportSize, top, supportSize, h, supportColor)
            drawPinSupport(right, bottom, supportSize, supportColor)
        }
        CalculatorEngine.SupportType.CANTILEVER -> {
            drawFixedSupport(left - supportSize, top, supportSize, h, supportColor)
        }
    }

    // The chain reads the design's zones when it reports them; before that it is the span alone.
    val breaks = BeamSketchLayout.chainBreaks(left, right, data.zoneLengthsMm)
    val dimensionY = bottom + supportSize + 2.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
    for (i in 0 until breaks.size - 1) {
        val segmentMm = if (data.zoneLengthsMm.size == breaks.size - 1) data.zoneLengthsMm[i].toInt() else data.spanMm.toInt()
        drawHorizontalDimension(breaks[i], breaks[i + 1], dimensionY, "$segmentMm", dimensionColor, textSize, offset = 4.dp.toPx())
        if (i > 0) drawLine(dimensionColor, Offset(breaks[i], top), Offset(breaks[i], bottom), 0.8f, pathEffect = dash)
    }

    drawSectionCutLine(
        x1 = (left + right) / 2f, y1 = top - 6.dp.toPx(),
        x2 = (left + right) / 2f, y2 = bottom + 4.dp.toPx(),
        label = "A", color = cutColor, circleRadius = 7.dp.toPx(), textSize = textSize
    )
}
