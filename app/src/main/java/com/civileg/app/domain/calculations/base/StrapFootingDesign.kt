// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.core.engineering.StrapFootingDesignEngine

/**
 * Interface for Strap Footing design across different codes.
 */
interface StrapFootingDesign {
    fun design(inputs: StrapFootingDesignEngine.Inputs): StrapFootingDesignEngine.Result
}

/**
 * The strap footing steel quantity this app issues: both pads cover to cover, straight, plus the strap top and bottom
 * bars straight between the pads, and no laps. It is a take-off from the designed bars and it is computed the same way
 * as the strap footing bar schedule, so it is that schedule's total and it is not an independent check of it. The
 * bend-up and the 40d anchorage it used to add are gone: neither had a clause behind it, and they are out of the
 * schedule too, so the priced figure and the cutting list agree again.
 */
object StrapFootingSteelBasis {
    /** The sentence the page, the BOQ row and the report print beside the number, so the basis travels with it. */
    val NOTE: String = "both pads cover to cover, straight, plus the strap bars straight between the pads, no bend-up, " +
        "no end anchorage and no laps; this is the strap footing bar schedule total, computed the same way as the " +
        "schedule, so it is not an independent check of it"
}
