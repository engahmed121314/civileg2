package com.civileg.app.domain.calculations.beam

/**
 * Drawing arithmetic for the beam input page's live sketch: where the bars sit in the section, how the
 * section is fitted to the card, and where the dimension chain breaks along the elevation.
 *
 * Nothing here decides a bar, a spacing, a cover or any other design value. The sketch draws what the
 * result reports and what the page's own fields hold; this object only turns those numbers into the
 * positions a canvas needs, so the arithmetic can be tested without a device and cannot drift between
 * the section and the elevation.
 *
 * Units: [barCentres], [chainBreaks] and [scaleToFit] work in whatever unit the caller passes. The sketch
 * passes pixels for positions and millimetres for the member, and [scaleToFit] is the one conversion.
 */
object BeamSketchLayout {

    /**
     * Centres of [count] bars laid in one row, evenly spaced and centred in the usable width.
     *
     * The first and last centre sit half a bar radius inside the usable edges, which is where the outer
     * bar surface meets the stirrup, so the row spans the width without crossing it. One row is what the
     * page's sheet draws (ProfessionalBeamDrawing lays every bar of a face in a single row), so the live
     * sketch and the exported sheet place the bars the same way.
     *
     * Returns an empty list for a count of zero or less, and the centre of the usable width for one bar
     * or for a usable width too narrow to hold two bar radii.
     */
    fun barCentres(left: Float, usableWidth: Float, barRadius: Float, count: Int): List<Float> {
        // Written as negated comparisons on purpose: a NaN width is not > 0, and `<= 0` would let it through
        // and hand the canvas NaN positions.
        if (count <= 0 || !(usableWidth > 0f)) return emptyList()
        val centre = left + usableWidth / 2f
        if (count == 1) return listOf(centre)
        val span = usableWidth - 2f * barRadius
        if (!(span > 0f)) return listOf(centre)
        val step = span / (count - 1)
        return List(count) { left + barRadius + it * step }
    }

    /**
     * Scale that fits a member of [wMm] by [hMm] inside an [availW] by [availH] box, keeping its proportions.
     * The smaller of the two fits governs, so neither dimension overflows. Zero for a degenerate box or
     * member, which the callers treat as "nothing to draw" rather than drawing at a made-up scale.
     */
    fun scaleToFit(availW: Float, availH: Float, wMm: Double, hMm: Double): Float {
        // Negated comparisons, so an empty or unparseable field (NaN) draws nothing instead of a NaN scale.
        if (!(availW > 0f) || !(availH > 0f) || !(wMm > 0.0) || !(hMm > 0.0)) return 0f
        return minOf(availW / wMm.toFloat(), availH / hMm.toFloat())
    }

    /**
     * Break points of a dimension chain running from [x0] to [x1], split in proportion to [weights] (the
     * stirrup zone lengths along the beam). Returns one more point than there are weights, the first
     * exactly [x0] and the last exactly [x1], so a chain always measures the whole member even after
     * rounding each break.
     *
     * An empty list, or one whose weights are all zero or negative, returns just the two ends: the caller
     * then draws a single overall dimension, which is what the page shows before the design reports zones.
     */
    fun chainBreaks(x0: Float, x1: Float, weights: List<Double>): List<Float> {
        if (weights.isEmpty() || !(x1 > x0)) return listOf(x0, x1)
        val total = weights.sumOf { if (it > 0.0) it else 0.0 }
        if (total <= 0.0) return listOf(x0, x1)
        val width = x1 - x0
        val points = ArrayList<Float>(weights.size + 1)
        points.add(x0)
        var running = 0.0
        for (w in weights) {
            running += if (w > 0.0) w else 0.0
            points.add(x0 + (width * (running / total)).toFloat())
        }
        points[points.size - 1] = x1
        return points
    }
}
