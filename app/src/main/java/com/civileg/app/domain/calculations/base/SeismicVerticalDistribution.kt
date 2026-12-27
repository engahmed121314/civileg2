// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import java.util.Locale

/**
 * Vertical distribution of the seismic base shear, 12.8.3: Fx = Cvx V with Cvx = wx hx^k / sum(wi hi^k).
 *
 * k is a function of the fundamental period: k = 1.0 for T <= 0.5 s, k = 2.0 for T >= 2.5 s, and
 * k = 1.0 + (T - 0.5)/2 in between. The rule is taken from the SBC 301-CR-2018 copy the app holds, whose
 * 12.8.3 states the same exponent as ASCE 7; the app holds no ASCE 7 edition of its own, so no ASCE clause is
 * claimed beyond the shared rule.
 *
 * The point of having it in one place: a distribution computed without a period must say so on its own rows
 * rather than bake in the T <= 0.5 s case, which understates the upper-storey share of a longer-period building.
 */
object SeismicVerticalDistribution {

    /** 12.8.3 exponent k for a fundamental period in seconds. */
    fun kExponent(periodSeconds: Double): Double = when {
        periodSeconds <= 0.5 -> 1.0
        periodSeconds >= 2.5 -> 2.0
        else -> 1.0 + (periodSeconds - 0.5) / 2.0
    }

    /** The sentence that goes on the result: what k is and where it came from. */
    fun basis(k: Double, periodSeconds: Double?): String =
        if (periodSeconds == null)
            "k = 1.00 assumed: the distribution is the T <= 0.5 s form of 12.8.3 and no period was supplied, " +
                "so a building with a longer period carries a larger upper-storey share than this distribution gives"
        else
            String.format(
                Locale.US,
                "k = %.2f from T = %.3f s (12.8.3: k = 1.0 up to 0.5 s, 2.0 from 2.5 s, linear between)",
                k, periodSeconds
            )
}
