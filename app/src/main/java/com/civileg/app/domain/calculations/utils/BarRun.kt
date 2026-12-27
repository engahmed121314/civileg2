// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import kotlin.math.ceil

/**
 * How many bars a run carries at a given maximum spacing.
 *
 * One rule, because the repository had several and they disagreed. The post-tensioned report billed
 * `(spanMm / spacing).toInt() + 1`: it truncated the spaces before it added the closing bar, so a 3.0 m run at 160 mm
 * was billed 19 bars where 20 are needed (3000 / 160 = 18.75 spaces, which is 19 spaces, plus the bar that closes the
 * run). [BeamSteelTakeoff] and [StairQuantityReview] already round the spaces up; this is that rule, stated once.
 *
 * The spacing a design gives is a maximum, so the last space closes short rather than long, and the count is the
 * number of spaces rounded up plus the bar at the start. A length that divides exactly is unchanged - 3200 mm at
 * 160 mm is 20 spaces and 21 bars, which is what the old expression also gave - so this never invents a bar the
 * arithmetic does not call for.
 */
object BarRun {

    /**
     * The number of bars in a run of [lengthMm] at a maximum [spacingMm], both ends included.
     *
     * A length or a spacing that is not a positive number has no count, and this refuses rather than returning a
     * number a schedule would print as if the design had made it.
     */
    fun count(lengthMm: Double, spacingMm: Double): Int {
        require(lengthMm.isFinite() && lengthMm > 0.0) { "lengthMm must be positive and finite: $lengthMm" }
        require(spacingMm.isFinite() && spacingMm > 0.0) { "spacingMm must be positive and finite: $spacingMm" }
        return ceil(lengthMm / spacingMm).toInt() + 1
    }
}
