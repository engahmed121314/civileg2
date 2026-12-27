// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.civileg.app.R
import com.civileg.app.domain.calculations.column.ColumnPmCurves
import com.civileg.app.domain.calculations.column.PmCurvePoint
import com.civileg.app.ui.components.AppText
import kotlin.math.max

/**
 * Test tags for the biaxial card. [CHART] says the chart is there; [points] carries the number of points the chart was
 * given, so a test can tell a drawn curve from an empty box - the two look identical on screen and did for two commits'
 * worth of history, because nothing asserted on either.
 */
object PmChartTags {
    const val CHART = "pm_chart"
    fun points(aboutX: Int, aboutY: Int): String = "pm_chart_points_${aboutX}_$aboutY"
}

/**
 * The biaxial interaction card: both axes' P-M curves and the applied (Mx, My, Pu) point.
 *
 * One component, one data path. The curves arrive as [ColumnPmCurves] from the column result, which builds them from the
 * code's own diagram generator; this composable never constructs a curve of its own. The axes, grid and labels that used
 * to live in a second, uncalled chart (InteractionDiagramChart) are folded in here rather than kept in two places.
 *
 * The curves are drawn in the (moment, axial) plane, so the horizontal axis is M and the vertical is P, which is how the
 * uniaxial diagram is printed.
 */
@Composable
fun BiaxialInteractionChart(
    curves: ColumnPmCurves,
    appliedMx: Double,
    appliedMy: Double,
    appliedP: Double,
    modifier: Modifier = Modifier
) {
    if (curves.isEmpty) return
    val axisMoment = stringResource(R.string.chart_axis_moment)
    val axisAxial = stringResource(R.string.chart_axis_axial)
    val tag = PmChartTags.points(curves.aboutX.size, curves.aboutY.size)

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .testTag(PmChartTags.CHART)
                .semantics { contentDescription = tag }
        ) {
            val pad = 46f
            val w = size.width
            val h = size.height
            val maxM = max(
                max(curves.aboutX.maxOfOrNull { it.momentKnM } ?: 0.0, curves.aboutY.maxOfOrNull { it.momentKnM } ?: 0.0),
                max(appliedMx, appliedMy)
            ) * 1.1
            val maxP = max(
                max(curves.aboutX.maxOfOrNull { it.axialKn } ?: 0.0, curves.aboutY.maxOfOrNull { it.axialKn } ?: 0.0),
                appliedP
            ) * 1.1
            if (maxM <= 0.0 || maxP <= 0.0) return@Canvas

            fun toX(m: Double) = pad + (m / maxM * (w - 2 * pad)).toFloat()
            fun toY(p: Double) = h - pad - (p / maxP * (h - 2 * pad)).toFloat()

            // Grid: four divisions on each axis, drawn behind everything.
            val grid = Color.LightGray.copy(alpha = 0.35f)
            for (i in 1..4) {
                val y = toY(maxP * i / 5.0)
                drawLine(grid, Offset(pad, y), Offset(w - pad, y), 1f)
                val x = toX(maxM * i / 5.0)
                drawLine(grid, Offset(x, pad), Offset(x, h - pad), 1f)
            }

            // Axes.
            drawLine(Color.Gray, Offset(pad, h - pad), Offset(w - pad, h - pad), 2f)
            drawLine(Color.Gray, Offset(pad, h - pad), Offset(pad, pad), 2f)

            // Axis labels. The moment axis reads along the bottom, the axial one up the left edge.
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.GRAY
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 24f
                    isAntiAlias = true
                }
                drawText(axisMoment, w / 2f, h - 10f, paint)
                save()
                rotate(-90f, 18f, h / 2f)
                drawText(axisAxial, 18f, h / 2f, paint)
                restore()
            }

            fun pathOf(points: List<PmCurvePoint>): Path {
                val path = Path()
                points.forEachIndexed { i, pt ->
                    val x = toX(pt.momentKnM)
                    val y = toY(pt.axialKn)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                return path
            }

            // Bending about x, then about y. Two curves, two colours, named in the legend below.
            drawPath(
                pathOf(curves.aboutX),
                Color(0xFF1E5AA8),
                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                pathOf(curves.aboutY),
                Color(0xFFB03A2E),
                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // The applied point: the larger of the two applied moments against the applied axial load, which is the
            // point the Eq 6-47 check works from.
            val ax = toX(max(appliedMx, appliedMy))
            val ay = toY(appliedP)
            if (ax.isFinite() && ay.isFinite()) {
                drawCircle(Color.Black, 7f, Offset(ax, ay))
                drawCircle(Color.White, 3f, Offset(ax, ay))
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly) {
            LegendItem(Color(0xFF1E5AA8), stringResource(R.string.chart_axis_moment))
            LegendItem(Color(0xFFB03A2E), stringResource(R.string.chart_axis_axial))
            LegendItem(Color.Black, stringResource(R.string.chart_legend_current_load))
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(modifier = Modifier.size(10.dp), shape = CircleShape, color = color) {}
        Spacer(Modifier.width(4.dp))
        AppText(label, style = MaterialTheme.typography.bodySmall)
    }
}
