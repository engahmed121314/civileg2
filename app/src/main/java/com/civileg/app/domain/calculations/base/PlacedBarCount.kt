package com.civileg.app.domain.calculations.base

import kotlin.math.floor

/**
 * How many bars a row actually places across a dimension, given the spacing the design selected and the cover it ran on.
 *
 * One rule, stated by the engine that places the bars, because the report, the schedule and the drawing all print this
 * number: a second derivation in an adapter is a second source, and the two disagree the moment a cover is involved.
 * `ceil(D / s)` ignores the covers at both ends - on a 2100 mm footing at 125 mm it answers 17 where 16 bars fit
 * between two 75 mm covers - and the flat 100 mm deduction some callers used answers a third thing again.
 */
object PlacedBarCount {

    /**
     * Bars across [dimensionMm] at [spacingMm] with [coverMm] at each end: the whole spacings that fit in the clear
     * width, plus the bar at the first cover. Zero when the design states no spacing, because a row with no spacing
     * places nothing and a count of one there would be a bar nobody designed.
     */
    fun across(dimensionMm: Double, spacingMm: Double, coverMm: Double): Int {
        if (spacingMm <= 0.0 || dimensionMm <= 0.0) return 0
        val clear = dimensionMm - 2.0 * coverMm
        if (clear <= 0.0) return 1
        return floor(clear / spacingMm).toInt() + 1
    }
}
