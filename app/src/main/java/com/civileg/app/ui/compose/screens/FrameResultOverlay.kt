// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.civileg.app.R
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.frameview.FrameResultView
import com.civileg.app.domain.frameview.FrameViewType
import com.civileg.app.domain.frameview.FrameViewScale
import com.civileg.app.viewmodel.DiagramType

/**
 * The legend and the reason sentence for the frames canvas.
 *
 * The ramp and its bounds come from [FrameResultView] and nowhere else: the numbers printed under the ramp are the computed
 * extremes of the diagrams that were drawn, and the band count is the model's. Nothing here picks a scale, rounds a range to
 * a "nice" number, or prints a legend for a view that was not computed - a view without data shows its reason instead.
 */

/** The canvas' existing diagram selector, mapped onto the computed view model. */
fun DiagramType.toFrameViewType(): com.civileg.app.domain.frameview.FrameViewType =
    when (this) {
        DiagramType.BMD -> com.civileg.app.domain.frameview.FrameViewType.BMD
        DiagramType.SFD -> com.civileg.app.domain.frameview.FrameViewType.SHEAR
        DiagramType.AFD -> com.civileg.app.domain.frameview.FrameViewType.AXIAL
    }

/**
 * Ramp colours. Presentation only: which band a value falls in is computed, the colour of each band is a style choice and
 * carries no number of its own.
 */
private val rampColours = listOf(
    Color(0xFF1E88E5),
    Color(0xFF43A047),
    Color(0xFFFDD835),
    Color(0xFFFB8C00),
    Color(0xFFE53935)
)

private fun bandColour(index: Int, count: Int): Color {
    if (count <= 1) return rampColours[rampColours.size / 2]
    val slot = (index.toFloat() / (count - 1) * (rampColours.size - 1)).toInt()
    return rampColours[slot.coerceIn(0, rampColours.size - 1)]
}

/** A computed value as the legend prints it: two decimals under a thousand, none above, never a bare zero for noise. */
internal fun formatComputed(v: Double): String = when {
    !v.isFinite() -> "-"
    kotlin.math.abs(v) < 0.005 -> "0"
    kotlin.math.abs(v) >= 1000.0 -> "%.0f".format(v)
    else -> "%.2f".format(v)
}

@Composable
fun FrameResultLegend(view: FrameResultView, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.widthIn(max = 190.dp),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = view.type.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (view.combination.isBlank()) {
                    context.getString(R.string.frame_result_base_solve)
                } else {
                    view.combination
                },
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val scale = view.scale
            if (!view.drawable || scale == null) {
                // No computed range: print the reason, never a ramp.
                Text(
                    text = view.unavailableReason ?: context.getString(R.string.frame_result_no_scale),
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            RampRow(scale)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = formatComputed(scale.min), fontSize = 9.sp)
                Text(text = formatComputed(scale.max), fontSize = 9.sp)
            }
            Text(
                text = scale.unit,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Which side of the member the bending diagram is drawn on. The picture has always drawn positive moment on
            // the tension side; until now nothing on the page said so, and the peak annotation printed a magnitude.
            if (view.type == FrameViewType.BMD) {
                Text(
                    text = context.getString(R.string.frame_result_tension_side),
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Not an error state: a member with no points in this view is a fact about the solve, stated plainly beside the
            // diagram that leaves it out, and it names them so the reader knows which ones are missing.
            if (view.notDrawn.isNotEmpty()) {
                Text(
                    text = context.getString(
                        R.string.frame_result_not_drawn,
                        view.notDrawn.joinToString(", "),
                        view.type.label
                    ),
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/**
 * The strip along the bottom of the canvas: which view is showing, the unit its numbers are in, the load case they belong
 * to, and the model extents the drawing is scaled to. Every field is a fact the page holds - the unit comes from the
 * computed scale, the extents from the nodes - so nothing here can disagree with the drawing above it.
 */
@Composable
fun FrameStatusStrip(view: FrameResultView, nodes: List<FrameNode>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val span = if (nodes.isEmpty()) {
        null
    } else {
        val w = nodes.maxOf { it.x } - nodes.minOf { it.x }
        val h = nodes.maxOf { it.y } - nodes.minOf { it.y }
        context.getString(R.string.frame_result_span_format, formatComputed(w), formatComputed(h))
    }
    val parts = mutableListOf(view.type.label)
    view.scale?.unit?.let { parts.add(it) }
    parts.add(
        if (view.combination.isBlank()) context.getString(R.string.frame_result_base_solve) else view.combination
    )
    span?.let { parts.add(it) }
    Surface(
        modifier = modifier.widthIn(max = 320.dp),
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 2.dp
    ) {
        Text(
            text = parts.joinToString("  ·  "),
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun RampRow(scale: FrameViewScale) {
    Row(modifier = Modifier.fillMaxWidth().height(8.dp).padding(top = 2.dp)) {
        scale.bands.forEachIndexed { index, _ ->
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .background(bandColour(index, scale.bands.size))
            )
        }
    }
}
