// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult
import com.civileg.app.domain.entities.UtilizationBearing
import com.civileg.app.utils.DesignNumberFormat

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

    /**
     * TRUE when no percentage may be printed for this result: the engine marked the ratio as a stand-in and could
     * not form a measured one. Every surface that prints a utilization asks this, so the page, the report and the
     * ring cannot disagree about the same result.
     */
    fun isNotMeasured(result: UtilizationBearing): Boolean = displayRatio(result) == null

    /** The ring's fill. A stand-in leaves the ring empty rather than filling it to a number nobody measured. */
    fun ringProgress(result: UtilizationBearing): Float =
        displayRatio(result)?.let { DesignNumberFormat.progress(it) } ?: 0f

    /** The utilization row of an exported report: the percentage, or n/a with the check the engine named. */
    fun reportText(result: UtilizationBearing): String =
        displayRatio(result)?.let { DesignNumberFormat.percent(it, 1) }
            ?: ("n/a - " + (markerCheckName(result) ?: "check not named by the engine"))

    /** True when the engine value is the failure marker (structured flag set by the engine). */
    fun isFailureMarker(result: UtilizationBearing, @Suppress("UNUSED_PARAMETER") designShearKn: Double = Double.NaN): Boolean =
        result.utilizationIsFailureMarker
}
