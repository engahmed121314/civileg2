package com.civileg.app.domain.calculations.base

import com.civileg.core.engineering.StrapFootingDesignEngine

/**
 * Interface for Strap Footing design across different codes.
 */
interface StrapFootingDesign {
    fun design(inputs: StrapFootingDesignEngine.Inputs): StrapFootingDesignEngine.Result
}

/**
 * The strap footing steel quantity this app issues: both pads at 75 mm cover with a bend-up of (thickness - 75 mm) on
 * every pad bar, plus the strap top and bottom bars with 40d anchorage into each pad, and no laps. It is a take-off
 * from the designed bars and it is computed the same way as the strap footing bar schedule, so it is not an
 * independent check of that schedule, and it is not a schedule total either: the bend-up and the 40d have no clause
 * behind them yet.
 */
object StrapFootingSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "both pads at 75 mm cover with a bend-up of (thickness - 75 mm) plus the strap bars with 40d " +
        "anchorage into each pad, no laps; the bar schedule no longer adds those two allowances, so this figure is " +
        "the larger of the two and neither is a schedule total (the bend-up and the 40d are not yet sourced)"
}
