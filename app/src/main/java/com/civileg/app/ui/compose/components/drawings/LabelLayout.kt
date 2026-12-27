// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

/** A label's box on the drawing, in canvas pixels, before it is drawn. */
data class LabelBox(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height

    fun overlaps(other: LabelBox, gap: Float): Boolean =
        x < other.right + gap && right + gap > other.x && y < other.bottom + gap && bottom + gap > other.y
}

/**
 * The first free place for [box] that does not overlap anything already in [placed].
 *
 * A drawing's annotations are placed from the model, not nudged one at a time: two labels whose anchors land closer
 * together than their combined widths - a member length and a dimension on the same face of a short member - would
 * otherwise print on top of each other. The box keeps its x and steps down by its own height plus [gap] until it is
 * clear, so a run of colliding labels reads as a stack in the order they were placed.
 */
fun placeClear(box: LabelBox, placed: List<LabelBox>, gap: Float = 4f, maxSteps: Int = 12): LabelBox {
    var candidate = box
    var steps = 0
    while (steps < maxSteps && placed.any { candidate.overlaps(it, gap) }) {
        candidate = candidate.copy(y = candidate.y + candidate.height + gap)
        steps++
    }
    return candidate
}
