package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult

/** Display rule for the hordi utilisation row. The ECP engine raises its
 * utilizationRatio to 2.0 when the flexure/layout check fails even though the
 * real shear and steel-area ratios are below 1 (for example a bar layout that
 * does not fit the rib). That 2.0 is a failure marker, not a measured ratio, so
 * the page must not print it as "200%". The engine value is left unchanged for
 * other consumers; this reads only structured result fields, never warning text.
 */
object HordiUtilizationDisplay {
    private const val MARKER = 2.0

    /** Real ratio from the result's own numbers: max(shear demand / Vc, As req / As prov). */
    fun measuredRatio(result: SlabDesignResult, designShearKn: Double): Double {
        val shear = if (result.shearCapacity > 0) designShearKn / result.shearCapacity else Double.POSITIVE_INFINITY
        val area = if (result.providedReinforcement > 0) result.requiredReinforcement / result.providedReinforcement
        else Double.POSITIVE_INFINITY
        return maxOf(shear, area)
    }

    /** True when the engine value is the failure marker and no measured ratio reaches it. */
    fun isFailureMarker(result: SlabDesignResult, designShearKn: Double): Boolean {
        val measured = measuredRatio(result, designShearKn)
        return result.utilizationRatio.isFinite() && Math.abs(result.utilizationRatio - MARKER) < 1e-9 &&
            result.assessedFailure == true && measured.isFinite() && measured < MARKER - 1e-9
    }
}
