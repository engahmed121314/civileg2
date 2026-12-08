package com.civileg.app.domain.calculations.utils

/**
 * The two allowances a bar schedule needs before it can cut a bar: the cover the design used, and the hook tail on a
 * closed tie.
 *
 * Both are taken as arguments here and never supplied from a constant. A schedule that brings its own cover cuts bars
 * to a line the design did not draw, and the difference is silent: a 75 mm cover on an ECP footing designed at 50 mm
 * cuts every bottom bar 50 mm short, and the tie cut at a flat 40 mm cover ignores the cover the column was designed
 * with. Nothing here defaults a missing cover to a number.
 */
object BarScheduleAllowances {

    /** Straight bar between the cover lines: [spanMm] less two covers. Zero when there is no cover or no bar left. */
    fun straightBarMm(spanMm: Double, coverMm: Double): Double =
        if (coverMm <= 0.0 || spanMm <= 2.0 * coverMm) 0.0 else spanMm - 2.0 * coverMm

    /**
     * Cut length of a closed rectangular tie, mm: the perimeter between the cover lines plus [hookTailFactor] times the
     * tie diameter at each of the tie's two ends.
     *
     * Zero when the cover is not recorded, when it leaves no tie, or when the tie diameter or the hook factor is not
     * positive: a zero is the caller's signal that the tie cannot be cut, not a length to print.
     */
    fun closedTieMm(
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        tieDiaMm: Double,
        hookTailFactor: Double
    ): Double {
        val clearWidth = straightBarMm(widthMm, coverMm)
        val clearDepth = straightBarMm(depthMm, coverMm)
        if (clearWidth <= 0.0 || clearDepth <= 0.0 || tieDiaMm <= 0.0 || hookTailFactor <= 0.0) return 0.0
        return 2.0 * (clearWidth + clearDepth) + 2.0 * hookTailFactor * tieDiaMm
    }
}
