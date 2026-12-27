// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength.BarSurface
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203/2025 plain-bar development length.
 *
 * Table 4-8 gives beta 1.00 for a plain bar in tension against 0.75 for a ribbed one, and item (ج)
 * gives the plain minimum as max(35 phi, 400 mm) against max(40 phi, 300 mm) for a ribbed bar. Footnote
 * *** under Table 4-9 says a plain bar without a hook is not permitted, so the default end shape for a
 * plain bar is the Table 4-7 hook value 0.75.
 *
 * This is a labelling and completeness fix, not a safety fix: at the plain grade the mandatory hook cancels the higher
 * beta (1.00 * 0.75 = 0.75 * 1.00), so the formula length equals a straight ribbed bar's and only the minimum moves -
 * down, from 40 phi to 35 phi. Every expected number below is computed from the equation, not read from the engine.
 */
class ECPPlainBarDevelopmentTest {

    /** Eq [4-67]: fbu = 0.30 sqrt(fcu / gammaC), gammaC 1.5. */
    private fun fbu(fcu: Double) = 0.30 * sqrt(fcu / 1.5)

    @Test
    fun plainStraightBar_takesBeta100() {
        // 1.00 * (240/1.15) / (4 * 1.2247) * 16 = 681.6 mm, above the plain minimum of 560 mm, so beta is what shows.
        val r = RcDevelopmentLength.ecpTension(
            fcuMpa = 25.0, fyMpa = 240.0, dbMm = 16.0,
            endShapeAlpha = 1.0, surface = BarSurface.PLAIN
        )
        val formula = 1.00 * (240.0 / 1.15) / (4.0 * fbu(25.0)) * 16.0
        assertEquals(681.6, formula, 1.0)
        assertEquals(681.6, r.length, 1.0)
    }

    @Test
    fun plainBar_defaultsToTheMandatoryHookAndThe35PhiMinimum() {
        // 0.75 * 1.00 * (240/1.15) / (4 * 1.2247) * 16 = 511.2 mm, under max(35 * 16, 400) = 560 mm.
        val r = RcDevelopmentLength.ecpTension(
            fcuMpa = 25.0, fyMpa = 240.0, dbMm = 16.0, surface = BarSurface.PLAIN
        )
        assertEquals(511.2, r.formulaLength, 1.0)
        assertEquals(560.0, r.minimum, 1e-9)
        assertEquals(560.0, r.length, 1e-9)
        assertEquals(35.0, r.length / 16.0, 1e-9)
    }

    @Test
    fun plainMinimum_is35PhiNot40Phi() {
        // A phi 32 plain bar at the same grade: 0.75 * 1.00 * (240/1.15) / (4 * 1.2247) * 32 = 1022.4 mm against the
        // 35 phi = 1120 mm minimum, where the ribbed path would demand 40 phi = 1280 mm.
        val plain = RcDevelopmentLength.ecpTension(
            fcuMpa = 25.0, fyMpa = 240.0, dbMm = 32.0, surface = BarSurface.PLAIN
        )
        val ribbed = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 240.0, dbMm = 32.0)
        assertEquals(1022.4, plain.formulaLength, 1.0)
        assertEquals(1120.0, plain.length, 1e-9)
        assertEquals(1280.0, ribbed.length, 1e-9)
    }

    @Test
    fun ribbedBarPathIsUnchanged() {
        // The hand calculation recorded in ECPBeam.calculateDevelopmentLength: fcu 25, fy 360, phi 16, bottom bar,
        // straight end: 0.75 * (360/1.15) / (4 * 1.2247) * 16 = 766.8 mm, above the 640 mm minimum.
        val r = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 360.0, dbMm = 16.0)
        assertEquals(766.8, r.formulaLength, 1.0)
        assertEquals(766.8, r.length, 1.0)
        assertEquals(640.0, r.minimum, 1e-9)
    }
}
