// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * Finding 4: punching capacity third limit uses alpha_s = 40 for interior columns
 * (SBC 304 clause 22.6.5.3), not 4.0.
 *
 * Hand calculation (f'c = 25 MPa, the strength entered and used as entered, column 300x600, d=700 mm):
 *   b0 = 2*(300+600) + 4*700 = 4600 mm; beta = 2
 *   limits: 0.33*sqrt(25) = 1.6500
 *           0.17*(1+2/2)*sqrt(25) = 1.7000
 *           0.083*(2 + 40*700/4600)*sqrt(25) = 3.3561  (alpha_s=40, fixed)
 *   vc = min = 1.6500 MPa; phi*vc = 0.75*1.6500 = 1.23750 MPa
 *   Before the strength basis was stated, the same entry was read as f'c = 0.8 x 25 = 20 MPa and gave
 *   phi*vc = 1.10685 MPa; the capacity rises by 1/sqrt(0.8) = 1.1180, which is the ratio of the two.
 */
class SBCFootingPunchingAlphaSTest {
    private val footing = SBCFooting()

    @Test
    fun punchingAlphaSIs40ForInteriorColumn() {
        val r = footing.checkPunchingShear(25.0, 300.0, 600.0, 700.0, 1000.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.75 * 0.33 * sqrt(25.0), r.shearCapacity, 1e-4)
    }
}
