package com.civileg.app.domain.frameview

/**
 * The amplification a deformed shape is drawn at, as a number the canvas and the legend can both print.
 *
 * A deformed shape is a picture of a shape that does not exist unless the number it was stretched by is on it: the real
 * displacements of a frame are millimetres on a span of metres, so at true scale the shape is invisible, and drawn at
 * whatever factor makes it look nice it is a drawing of an invented shape. The rule here is one line and it is stated:
 * the largest nodal displacement is drawn at [TARGET_FRACTION] of the frame's largest span. That keeps the picture the
 * same size whatever the model, and it gives one number - the amplification - that the canvas and the legend both print.
 *
 * The amplification never shrinks the shape: a displacement already larger than the target is drawn at 1x, because a
 * deformed shape smaller than the model it belongs to would read as a different kind of error.
 */
object FrameDeformation {

    /** The largest displacement, drawn, as a fraction of the frame's largest span. */
    const val TARGET_FRACTION = 0.08

    /**
     * The factor to multiply every nodal displacement by before drawing it, or null when there is nothing to amplify:
     * no computed displacement, or no frame extent to compare it against.
     */
    fun amplification(maxDisplacementM: Double, frameSpanM: Double): Double? {
        if (!maxDisplacementM.isFinite() || maxDisplacementM <= 0.0) return null
        if (!frameSpanM.isFinite() || frameSpanM <= 0.0) return null
        return (TARGET_FRACTION * frameSpanM / maxDisplacementM).coerceAtLeast(1.0)
    }

    /** The amplification as the canvas and the legend print it: "80" for 80x, "1.5" for 1.5x, never a bare exponent. */
    fun label(amplification: Double): String {
        if (!amplification.isFinite()) return "-"
        val whole = amplification.toLong()
        if (amplification == whole.toDouble()) return whole.toString()
        return "%.1f".format(amplification)
    }
}
