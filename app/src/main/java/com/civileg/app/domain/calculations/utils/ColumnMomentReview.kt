package com.civileg.app.domain.calculations.utils

import kotlin.math.pow

/**
 * Validates the contour check without treating a missing capacity as zero demand.
 *
 * [alpha] is the contour exponent. ECP 203-2025 6-4-6 item 5 (Eq 6-47) takes it from Table 6-12-ج, so the ECP column
 * path passes the tabulated value for its load ratio. ACI and SBC keep the 1.5 this check has always used. A caller
 * that cannot form its exponent must not fall back to that default: it reports the refusal instead of assessing here.
 */
object ColumnMomentReview {
    data class Review(val utilization: Double, val passed: Boolean, val assessed: Boolean)
    fun assess(mx: Double, my: Double, mxCapacity: Double, myCapacity: Double, alpha: Double = 1.5): Review {
        require(mx.isFinite() && my.isFinite() && mx >= 0.0 && my >= 0.0)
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
