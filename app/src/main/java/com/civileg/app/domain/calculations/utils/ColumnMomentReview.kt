package com.civileg.app.domain.calculations.utils

import kotlin.math.pow

/**
 * Validates the existing contour check without treating missing capacity as zero demand.
 *
 * The exponent is the caller's: ECP 203-2025 Eq 6-47 takes it from Table 6-12-ج as a function of Pu/pu, and it is
 * not one number (1.20 at Pu/pu <= 0.40 rising to 1.40 at Pu/pu = 1.0). It used to be the flat 1.5 that stood
 * here, which is not the table at any ratio: every tabulated value is 1.40 or less, so the flat exponent summed
 * smaller and passed columns the table fails.
 */
object ColumnMomentReview {
    data class Review(val utilization: Double, val passed: Boolean, val assessed: Boolean)
    fun assess(mx: Double, my: Double, mxCapacity: Double, myCapacity: Double, alpha: Double): Review {
        require(mx.isFinite() && my.isFinite() && mx >= 0.0 && my >= 0.0)
        require(alpha.isFinite() && alpha > 0.0) { "contour exponent must be positive" }
        fun ratio(demand: Double, capacity: Double): Double? = when {
            demand == 0.0 -> 0.0
            !capacity.isFinite() || capacity <= 0.0 -> null
            else -> (demand / capacity).pow(alpha)
        }
        val x = ratio(mx,mxCapacity)
        val y = ratio(my,myCapacity)
        if (x == null || y == null) return Review(Double.POSITIVE_INFINITY,false,false)
        val u = x + y
        return Review(u,u.isFinite() && u <= 1.0 + 1e-9,true)
    }
}
