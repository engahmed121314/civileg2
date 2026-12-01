package com.civileg.core.text

import kotlin.math.PI as KPI

/**
 * Pure-Kotlin stand-in for the handful of java.lang.Math members the engines use. Files import this object
 * explicitly, so existing `Math.round(..)` call sites keep their exact semantics without java.lang.
 * round() is Java's: floor(x + 0.5) computed exactly (half-up, ties toward +infinity, NaN -> 0, saturating).
 */
object Math {
    const val PI: Double = KPI
    fun round(x: Double): Long {
        if (x.isNaN()) return 0L
        val f = kotlin.math.floor(x)
        return (if (x - f >= 0.5) f + 1.0 else f).toLong()
    }
    fun floor(x: Double): Double = kotlin.math.floor(x)
    fun ceil(x: Double): Double = kotlin.math.ceil(x)
    fun sqrt(x: Double): Double = kotlin.math.sqrt(x)
    fun abs(x: Double): Double = kotlin.math.abs(x)
    fun toRadians(deg: Double): Double = deg / 180.0 * KPI
    fun toDegrees(rad: Double): Double = rad * 180.0 / KPI
}
