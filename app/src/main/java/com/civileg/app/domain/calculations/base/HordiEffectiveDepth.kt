// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The one effective-depth convention for the hordi/rib engines in this app.
 *
 * d is measured from the compression face down to the centre of the main bars. On a rib with a
 * structural topping the compression face in positive flexure is the TOP of the topping, and the main
 * bars sit inside the link, so the link is real steel between the compression face and the bar centre:
 *
 *     d = h - cover - link - bar / 2
 *
 * `cover` is the caller's cover to the outside of the link. Leaving the link out overstates d, which
 * understates the required steel and the shear capacity; measuring from the underside of the topping
 * (the stem below it) makes the same symbol mean a different physical depth on two pages, so a hand
 * check done against one does not match the other.
 *
 * Every rib engine reads this function instead of writing the expression out, so the pages cannot
 * agree by accident and cannot drift apart one at a time.
 */
object HordiEffectiveDepth {

    /** The convention in words, for the code notes of any page that uses it. */
    const val CONVENTION: String =
        "d = h - cover - link - bar/2, measured from the compression face (the top of the topping) " +
            "to the centre of the main bars, which sit inside the link"

    fun of(totalThicknessMm: Double, coverMm: Double, linkDiaMm: Double, mainBarDiaMm: Double): Double =
        totalThicknessMm - coverMm - linkDiaMm - mainBarDiaMm / 2.0

    /** The depth subtracted from the overall thickness, for a code note that shows the arithmetic. */
    fun deduction(coverMm: Double, linkDiaMm: Double, mainBarDiaMm: Double): Double =
        coverMm + linkDiaMm + mainBarDiaMm / 2.0
}
