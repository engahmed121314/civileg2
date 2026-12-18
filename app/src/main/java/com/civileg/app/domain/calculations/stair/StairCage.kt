package com.civileg.app.domain.calculations.stair

import kotlin.math.hypot

/**
 * The step cage's two derived dimensions, in one place.
 *
 * The sheet draws the cage and the bar schedule cuts it, and both need the same two numbers: the cage height, the waist
 * less a cover top and bottom, and the cage length along the slope, the step's hypotenuse less a cover at each end. They
 * were the same formula written twice; a rule change on one side and not the other would draw a cage the schedule does
 * not cut.
 */
object StairCage {

    /** Cage height across the waist: the step thickness less cover top and bottom. */
    fun heightMm(thicknessMm: Double, coverMm: Double): Double = (thicknessMm - 2.0 * coverMm).coerceAtLeast(0.0)

    /** Cage length along the slope: the step's hypotenuse less a cover at each end. */
    fun lengthMm(stepRunMm: Double, riserMm: Double, coverMm: Double): Double =
        (hypot(stepRunMm, riserMm) - 2.0 * coverMm).coerceAtLeast(0.0)
}
