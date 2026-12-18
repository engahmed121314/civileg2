package com.civileg.app.domain.calculations.base

/**
 * The disclosure lines a bar schedule and its report carry, in one place.
 *
 * [REVIEW_ONLY] was a literal in seven view models and three of them stated the weaker claim beside it - "Cut lengths
 * PRELIMINARY" - so the same schedule said two different things about the same bars. The constant is the strongest of
 * the seven, because the point is that the weaker claim goes, not that the two are averaged.
 */
object SheetDisclosure {

    /**
     * The one line a schedule carries when its cut lengths are not a fabrication detail: bend allowances, anchorage and
     * hooks belong to the detailer, not to the design. Stated once, in the strongest words the app already used.
     */
    const val REVIEW_ONLY: String = "REVIEW ONLY - NOT A FABRICATION DETAIL"

    /** A different fact about a different thing: the bars are scheduled, the cost is not issued. */
    const val STEEL_COST_NOT_ISSUED: String = "Steel cost NOT ISSUED"
}
