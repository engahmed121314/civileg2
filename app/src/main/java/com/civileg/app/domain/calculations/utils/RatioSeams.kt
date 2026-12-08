package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.InputGuard
import kotlin.math.max

/**
 * The two ratios the results carry, each in one pure function.
 *
 * Both were assembled inside the function that also sized the member, so no test could hand in the two
 * numbers that make the ratio and read it back: the only assertion available was "the ratio equals what
 * the function returned", which cannot fail unless the engine contradicts itself. The sizing functions
 * now call these, and each ratio is pinned at its limit and one step past it in RatioSeamsTest.
 */
object RatioSeams {

    /**
     * Service soil pressure over the allowable: q / q_allow. 1.0 is the limit, and nothing above it is
     * capped - a footing the engine could not size down prints its real ratio.
     *
     * The allowable is the quantity that can be undefined, so it is guarded here as well as at each
     * engine entry point: a zero or negative divisor has no ratio to report.
     */
    fun soilPressure(pressure: Double, allowable: Double): Double {
        InputGuard.positive("allowable soil pressure", allowable)
        return pressure / allowable
    }

    /**
     * Required steel over provided: As,req / As,prov. 1.0 is the limit.
     *
     * The denominator is floored at 1 mm2/m so that a provided area handed in as zero gives a finite
     * quotient instead of an infinity. The floor is on the divisor, not on the ratio: a slab carrying
     * far more steel than the moment needs reads its real fit, which is the case the removed 0.1 floor
     * on this ratio used to hide.
     */
    fun steelFit(required: Double, provided: Double): Double = required / max(provided, 1.0)
}
