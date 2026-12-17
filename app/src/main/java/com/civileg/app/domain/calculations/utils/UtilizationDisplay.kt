package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.entities.UtilizationBearing

/** Display rule for a utilization row, on any result that reports one. An engine raises its
 * utilizationRatio to a fixed 2.0 when a check fails without a ratio (for example a bar layout
 * that does not fit the rib), or when the capacity could not be formed at all. That 2.0 is a
 * placeholder, not a measured ratio, so the page must not print it as "200%". The engine value is
 * left unchanged for other consumers; the engine sets the marker through [UtilizationBearing], and
 * this object reads only structured fields, never warning text.
 */
object UtilizationDisplay {
    /** Demand over a measured capacity. A non-positive or non-finite capacity cannot produce a ratio. */
    fun demandOverCapacity(demand: Double, capacity: Double): Double? =
        if (demand.isFinite() && capacity.isFinite() && capacity > 0.0) demand / capacity else null

    /** Real ratio from the result's own numbers: max(shear demand / Vc, As req / As prov). */
    fun measuredRatio(result: SlabDesignResult, designShearKn: Double): Double {
        val shear = if (result.shearCapacity > 0) designShearKn / result.shearCapacity else Double.POSITIVE_INFINITY
        val area = if (result.providedReinforcement > 0) result.requiredReinforcement / result.providedReinforcement
        else Double.POSITIVE_INFINITY
        return maxOf(shear, area)
    }

    /** Ratio to print: the engine ratio normally; for a marker the measured ratio when it
     * is >= 1.0 (a genuine overload keeps its percentage); NULL means print "n/a (a check failed)". */
    fun displayRatio(result: UtilizationBearing): Double? {
        if (!result.utilizationIsFailureMarker) return result.utilizationRatio
        val measured = result.utilizationMeasuredRatio
        return if (measured != null && measured.isFinite() && measured >= 1.0) measured else null
    }

    /** Failed-check name and clause to print next to an n/a (null when none was named). */
    fun markerCheckName(result: UtilizationBearing): String? = result.utilizationMarkerCheck?.takeIf { it.isNotBlank() }

    /** True when the engine value is the failure marker (structured flag set by the engine). */
    fun isFailureMarker(result: UtilizationBearing, @Suppress("UNUSED_PARAMETER") designShearKn: Double = Double.NaN): Boolean =
        result.utilizationIsFailureMarker
}
