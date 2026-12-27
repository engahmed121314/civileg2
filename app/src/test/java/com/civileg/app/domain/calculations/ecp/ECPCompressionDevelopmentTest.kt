// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203/2025 compression development length.
 *
 * The print has no separate compression equation: Table 4-8 gives the compression surface coefficient,
 * 0.45 ribbed and 0.70 plain, and Eq [4-66] with that coefficient is the compression length, under the item (ج)
 * minimum. Table 4-9 tabulates the same rule in multiples of the bar diameter and is the
 * independent check used here: at fcu 25 it prints 40 phi for fy 500 and for fy 400/420, and 35 phi for the plain
 * grade.
 *
 * Every expected number below is worked out from the equation and from that table, never read back from the engine.
 */
class ECPCompressionDevelopmentTest {

    /** Eq [4-67]: fbu = 0.30 sqrt(fcu / gammaC), gammaC 1.5. */
    private fun fbu(fcu: Double) = 0.30 * sqrt(fcu / 1.5)

    @Test
    fun ribbedBarAt500_givesThe40PhiTheTablePrints() {
        val r = RcDevelopmentLength.ecpCompression(fcuMpa = 25.0, fyMpa = 500.0, dbMm = 16.0)

        // 0.45 * (500/1.15) / (4 * 1.2247) * 16 = 639.0 mm, which is 39.9 phi and so sits under the 40 phi minimum.
        val formula = 0.45 * (500.0 / 1.15) / (4.0 * fbu(25.0)) * 16.0
        assertEquals(639.0, formula, 1.0)
        assertEquals("the 40 phi minimum governs", 640.0, r.minimum, 1e-9)
        assertEquals("40 phi, the figure Table 4-9 prints for fy 500 at fcu 25", 640.0, r.length, 1e-9)
        assertEquals(40.0, r.length / 16.0, 1e-9)
    }

    @Test
    fun ribbedBarAt420_isGovernedByThe40PhiMinimumAsTheTableShows() {
        val r = RcDevelopmentLength.ecpCompression(fcuMpa = 25.0, fyMpa = 420.0, dbMm = 16.0)

        // 0.45 * (420/1.15) / (4 * 1.2247) * 16 = 536.8 mm, 33.5 phi, under the 40 phi minimum the table prints.
        val formula = 0.45 * (420.0 / 1.15) / (4.0 * fbu(25.0)) * 16.0
        assertEquals(536.8, formula, 1.0)
        assertTrue("the minimum must govern here", r.formulaLength < r.minimum)
        assertEquals(640.0, r.length, 1e-9)
    }

    @Test
    fun plainBar_takes070AndThe35PhiMinimum() {
        val r = RcDevelopmentLength.ecpCompression(
            fcuMpa = 25.0, fyMpa = 240.0, dbMm = 16.0,
            surface = RcDevelopmentLength.BarSurface.PLAIN
        )

        // 0.70 * (240/1.15) / (4 * 1.2247) * 16 = 477.1 mm, under the plain minimum max(35 phi, 400) = 560 mm,
        // which is the 35 the table prints in its compression column for the plain grade.
        val formula = 0.70 * (240.0 / 1.15) / (4.0 * fbu(25.0)) * 16.0
        assertEquals(477.1, formula, 1.0)
        assertEquals(560.0, r.minimum, 1e-9)
        assertEquals(560.0, r.length, 1e-9)
        assertEquals(35.0, r.length / 16.0, 1e-9)
    }

    @Test
    fun compressionIsShorterThanTheTensionLengthTheAppUsedBefore() {
        // The length this branch used to show was the tension length: 0.75 * (500/1.15) / (4 * 1.2247) * 16 = 1065 mm.
        val tension = RcDevelopmentLength.ecpTension(fcuMpa = 25.0, fyMpa = 500.0, dbMm = 16.0).length
        val compression = RcDevelopmentLength.ecpCompression(fcuMpa = 25.0, fyMpa = 500.0, dbMm = 16.0).length

        assertEquals(1065.0, tension, 1.0)
        assertEquals(640.0, compression, 1e-9)
        assertTrue("the compression length must be the shorter of the two", compression < tension)
        assertEquals("0.75 / 0.45 is the ratio the old branch over-stated by", 1065.0 / 640.0, tension / compression, 0.01)
    }
}
