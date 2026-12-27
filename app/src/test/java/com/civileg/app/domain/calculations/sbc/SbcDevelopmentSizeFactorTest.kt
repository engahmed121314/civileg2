// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The size factor of SBC 304 Table 25.4.2.4, driven through the slab's public development-length entry.
 *
 * The table gives 0.8 for "Dia 20 and smaller bars" and 1.0 above it. Both copies of the expression in this lane used
 * to test `<= 19.0`, which handed a Dia 20 bar the factor for a large bar - a longer development length than the table
 * asks for, and a factor no clause supports. The two bars named here are the pair that tells the two thresholds apart:
 * a Dia 20, which must take 0.8, and a Dia 22, which must take 1.0. A 19 mm bar would pass under either threshold and
 * is deliberately not the case this test rests on.
 *
 * Geometry chosen so the cb/db ratio is capped at 2.5 for both bars, which isolates the size factor: with
 * fy = 420, fc = 30, cover 60 mm and 400 mm spacing, ld = fy / (1.1 sqrt(fc)) * psiT * psiS / 2.5 * db, so
 * ld(Dia 20) / ld(Dia 22) = (0.8 x 20) / (1.0 x 22) = 0.72727 exactly.
 */
class SbcDevelopmentSizeFactorTest {

    private fun ld(db: Double) = SBCSlabCommon.developmentLength(
        fc = 30.0, fy = 420.0, db = db, cover = 60.0, spacing = 400.0, topBar = false, h = 250.0
    )

    @Test
    fun `a Dia 20 bar takes the 0_8 size factor and a Dia 22 bar does not`() {
        val ld20 = ld(20.0)
        val ld22 = ld(22.0)
        val expected = (0.8 * 20.0) / (1.0 * 22.0)
        assertEquals(
            "Dia 20 must take 0.8 and Dia 22 must take 1.0: ld20 = $ld20 mm, ld22 = $ld22 mm, ratio ${ld20 / ld22}",
            expected, ld20 / ld22, 1e-9
        )
        // Both are above the 300 mm floor, so the ratio above is the size factor and not the floor.
        assertTrue("ld20 = $ld20 mm must be above the 300 mm minimum", ld20 > 300.0)
        assertTrue("ld22 = $ld22 mm must be above the 300 mm minimum", ld22 > 300.0)
    }
}
