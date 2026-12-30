package com.civileg.app.utils

import java.util.Locale

/** Display formatting that never prints Infinity, NaN or an Int overflow as an engineering value. */
object DesignNumberFormat {
    const val NOT_DETERMINED = "not determined (section inadequate)"

    /** Steel area in mm2; non-finite means no section can satisfy the check as modelled. */
    fun areaMm2(value: Double, decimals: Int = 1): String =
        if (value.isFinite()) String.format(Locale.US, "%.${decimals}f mm²", value) else NOT_DETERMINED

    /** Utilization ratio as a percentage; non-finite is shown as exceeding capacity, not as a number. */
    fun percent(ratio: Double, decimals: Int = 0): String =
        if (ratio.isFinite()) String.format(Locale.US, "%.${decimals}f%%", ratio * 100.0) else "exceeds capacity (not computable)"

    /**
     * Utilization as the whole percent a drawing header prints: rounded to the nearest percent, not truncated.
     * The slab header used to compute `(ratio * 100).toInt()`, which printed 99 for a ratio of 0.9994 - a value
     * over capacity - while the on-screen card printed 99.9% for the same ratio: two rules for one number, and the
     * one that left the app was the wrong one. This rounds; it does not take the ceiling, so 0.994 still prints 99.
     * Non-finite input keeps the header's previous behaviour instead of inventing a percent for a ratio that does
     * not exist; a caller that must say "not computable" uses [percent].
     */
    fun wholePercent(ratio: Double): Int {
        val percent = ratio * 100.0
        return if (percent.isFinite()) kotlin.math.round(percent).toInt() else percent.toInt()
    }

    /** Progress fraction for bars and rings, clamped to 0..1 and safe for non-finite input. */
    fun progress(ratio: Double): Float = if (ratio.isFinite()) ratio.coerceIn(0.0, 1.0).toFloat() else 1f
}
