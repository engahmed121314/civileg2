// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The saved ratio on a beam says whether it is a measurement.
 *
 * DesignRepository.measuredFrom reads `utilizationIsFailureMarker` off the saved result and stores the row as not
 * measured when it is true. The slab families have carried the marker since the fail-closed change; the beam carried
 * none, so every beam save said not measured - including the ones that really did measure. This pins all three
 * states: measured, a stand-in term, and no deflection check at all.
 */
class BeamUtilizationMarkerTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(span: Double) = engine.designBeam(
        width = 300.0, height = 500.0, span = span, fcu = 30.0, fy = 420.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun everyTermMeasuredMeansTheRatioIsAMeasurement() {
        val r = design(5.0)
        assertTrue(
            "the 5 m beam is inside Table 4-10, so its deflection ratio was measured",
            r.deflectionCheck?.tableApplies == true
        )
        assertFalse("a ratio whose every term was measured must save as measured", r.utilizationIsFailureMarker)
    }

    @Test
    fun aStandInTermMeansTheRatioIsNotAMeasurement() {
        // Table 4-10 stops at 6 m on a simply supported span; past it the ratio is withdrawn and a computed
        // deflection is required, so the deflection term in the saved ratio is a stand-in.
        val r = design(7.0)
        assertFalse("the 7 m beam is past Table 4-10's span cap", r.deflectionCheck?.tableApplies == true)
        assertTrue("a ratio with a stand-in term must not save as measured", r.utilizationIsFailureMarker)
    }

    @Test
    fun aResultWithNoDeflectionCheckIsNotMeasured() {
        // The deflection check is nullable on the record - a result saved before it existed, or built without one.
        // No check means no deflection term, which means the ratio is not a measurement. The default must say so
        // rather than take the flattering answer.
        val bare = CalculatorEngine.BeamResult()
        assertTrue("a result with no deflection check has no measured deflection term", bare.utilizationIsFailureMarker)
    }
}
