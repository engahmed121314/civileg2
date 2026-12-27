// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.utils.SheetBarCallout
import kotlin.math.max

/**
 * How many bars are spaced across a footing dimension at a given spacing.
 *
 * The count comes from the dimension perpendicular to the bar's run: floor((dimension - 2 x cover) / spacing) + 1,
 * with a floor of five bars. It lives here because the drawing and the engine need the same answer and had two: the
 * sheet derived it from the cover the design states, and the engine deducted a flat 100 mm - a 50 mm cover on each
 * side that nobody entered - so on a footing with a 25 mm cover the engine was one bar short and the two surfaces
 * printed different counts for the same direction on a live page.
 *
 * The cover is a parameter, not a constant: a number that decides how much steel a footing has must be the cover the
 * design ran on.
 */
object FootingBarCount {

    /** Bars across [perpendicularDimensionMm] at [spacingMm], with [coverMm] on each side. Never fewer than five. */
    fun of(perpendicularDimensionMm: Double, coverMm: Double, spacingMm: Double): Int {
        require(spacingMm > 0.0) { "spacing must be positive" }
        require(coverMm >= 0.0) { "cover cannot be negative" }
        // The formula is the sheet's own, not a copy of it: SheetBarCallout.runCount is what every sheet already uses
        // to turn a run and a spacing into a count, and it is floor(run / spacing) + 1 - a maximum pitch with a bar at
        // both ends. Calling it rather than restating it is what makes the drawing and the engine agree by
        // construction instead of by two implementations that happen to match.
        //
        // Whether the sheet's printed count equals the design's is a comparison, not a formula, and it belongs to the
        // sheet-level check that compares a printed count to the engine's number - owed by that row, not built here.
        return max(5, SheetBarCallout.runCount(perpendicularDimensionMm, coverMm, spacingMm))
    }
}
