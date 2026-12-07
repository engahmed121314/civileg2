package com.civileg.app.domain.calculations.detailing

import kotlin.math.ceil

/**
 * The one rule for turning a clear length and a spacing into a bar count: set-out counts and nothing else.
 *
 * ceil(length / spacing) + 1, never floor + 1. Floor delivers a spacing wider than the one the design assumed: 27 bars
 * across 3950 mm at a designed 150 mm is 26 spaces of 151.9 mm, so a schedule built on floor weighs less steel than the
 * design it reports, and the bar the drawing shows is not where the design put it. A set-out must never space bars
 * wider than the design.
 *
 * Not for per-metre densities (1000 / spacing). A density is a rate, not a set-out, and there ceil on its own is right;
 * this object exists so the two operations cannot be confused by a reader.
 */
object TieCount {

    /** Bars needed across [clearLength] at [spacing], both ends included, with no gap wider than [spacing]. */
    fun forLength(clearLength: Double, spacing: Double): Int {
        require(spacing > 0.0) { "spacing must be positive: $spacing" }
        if (clearLength <= 0.0) return 0
        return ceil(clearLength / spacing).toInt() + 1
    }
}
