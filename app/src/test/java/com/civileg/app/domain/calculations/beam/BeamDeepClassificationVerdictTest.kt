// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The verdict itself, without an engine: which measure each code reads, the limit and the band where the two
 * measures disagree. The engine-level refusals are in BeamDeepClassificationTest.
 */
class BeamDeepClassificationVerdictTest {

    /**
     * The band, on the section the lane measured it on: b = 250, h = 600, cover 40 mm, so SBC's
     * d = 600 - 40 - 10 - 12 = 538 mm. 4d = 2152 mm and 4h = 2400 mm, so a clear span of 2300 mm is deep by SBC and
     * ordinary by the effective-depth measure.
     */
    @Test
    fun aSpanInTheBandIsDeepOnSbcAndOrdinaryOnTheEffectiveDepthMeasure() {
        val beam = BeamType.SimplySupported(2.3)
        val sbc = BeamDeepClassification.classify(DesignCode.SBC, beam, overallDepthMm = 600.0, effectiveDepthMm = 538.0)
        val ecp = BeamDeepClassification.classify(DesignCode.ECP, beam, overallDepthMm = 600.0, effectiveDepthMm = 538.0)

        assertTrue("SBC reads ln/h", sbc.measure == BeamDeepClassification.Measure.CLEAR_SPAN_OVER_OVERALL_DEPTH)
        assertEquals(3.83, sbc.ratio, 0.005)
        assertTrue("2300 mm is at or below 4h = 2400 mm", sbc.isDeep)
        assertEquals(2400.0, sbc.limitSpanMm, 1e-9)

        assertTrue("ECP reads L/d", ecp.measure == BeamDeepClassification.Measure.SPAN_OVER_EFFECTIVE_DEPTH)
        assertEquals(4.28, ecp.ratio, 0.005)
        assertFalse("2300 mm is above 4d = 2152 mm", ecp.isDeep)

        assertEquals(2152.0, sbc.bandMm!!.first, 1e-9)
        assertEquals(2400.0, sbc.bandMm!!.second, 1e-9)
        assertEquals(sbc.bandMm, ecp.bandMm)
    }

    @Test
    fun theLimitItselfIsOnTheDeepSideAndOneMillimetreAboveItIsNot() {
        val atLimit = BeamDeepClassification.classify(
            DesignCode.SBC, BeamType.SimplySupported(2.4), overallDepthMm = 600.0, effectiveDepthMm = 538.0
        )
        val aboveLimit = BeamDeepClassification.classify(
            DesignCode.SBC, BeamType.SimplySupported(2.401), overallDepthMm = 600.0, effectiveDepthMm = 538.0
        )
        assertTrue("ln = 4h exactly is deep: 9.9.1.1(a) says does not exceed", atLimit.isDeep)
        assertFalse(aboveLimit.isDeep)
    }

    @Test
    fun aSectionWithNoEffectiveDepthIsNotClassifiedRatherThanCalledOrdinary() {
        val v = BeamDeepClassification.classify(
            DesignCode.ECP, BeamType.SimplySupported(3.0), overallDepthMm = 600.0, effectiveDepthMm = 0.0
        )
        assertFalse(v.hasDepth)
        assertFalse(v.isDeep)
    }
}