// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import kotlin.math.max

/**
 * Crosstie rules for rectangular columns, read from the supplied code copies.
 * The engine has no bar layout, so the longitudinal bars are taken as evenly spread around the tie
 * perimeter and the spacing between adjacent bars is used as the distance the clauses talk about.
 * ASSUMPTION (labelled, not a code value): even perimeter spacing stands for the distance between an
 * intermediate bar and a laterally supported bar.
 */
object ColumnTieRules {

    /**
     * ECP 203-2025 6-4-7 (و) (PDF 246): a column side of 300 mm or less may carry
     * bars at the corners only; a wider side needs intermediate bars at not more than 250 mm, tied by
     * crossties where the distance between an intermediate bar and a tied bar exceeds 150 mm.
     */
    fun ecpCrosstiesRequired(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Boolean {
        if (bars <= 4) return false                       // no intermediate bar exists
        if (max(widthMm, depthMm) <= 300.0) return false  // corners-only side permitted
        return perimeterSpacing(widthMm, depthMm, bars, coverMm) > 150.0
    }

    /**
     * SBC 304-CR-18 25.7.2.3 (a)(b): every corner and alternate longitudinal bar shall
     * have lateral support, and no unsupported bar shall be farther than 150 mm clear from a laterally
     * supported bar along the tie. No corner-only side exemption is given.
     */
    fun sbcCrosstiesRequired(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Boolean {
        if (bars <= 4) return false
        return perimeterSpacing(widthMm, depthMm, bars, coverMm) > 150.0
    }

    /** Centre-to-centre spacing of bars spread evenly around the tie perimeter. */
    private fun perimeterSpacing(widthMm: Double, depthMm: Double, bars: Int, coverMm: Double): Double {
        if (bars <= 0) return 0.0
        val perimeter = 2.0 * ((widthMm - 2.0 * coverMm) + (depthMm - 2.0 * coverMm))
        return perimeter / bars
    }
}
