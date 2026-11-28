package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/**
 * Finding 4: punching capacity third limit uses alpha_s = 40 for interior columns
 * (SBC 304 clause 22.6.5.3, printed p.183), not 4.0.
 *
 * Hand calculation (fcu=25 -> f'c=20 MPa, column 300x600, d=700 mm):
 *   b0 = 2*(300+600) + 4*700 = 4600 mm; beta = 2
 *   limits: 0.33*sqrt(20) = 1.4758
 *           0.17*(1+2/2)*sqrt(20) = 2.2808
 *           0.083*(2 + 40*700/4600)*sqrt(20) = 3.0015  (alpha_s=40, fixed)
 *   vc = min = 1.4758 MPa; phi*vc = 0.75*1.4758 = 1.10685 MPa
 *   Pre-fix alpha_s=4.0 gave 0.083*(2+4*700/4600)*sqrt(20) = 0.9682 -> phi*vc = 0.7262 MPa (-34%).
 */
class SBCFootingPunchingAlphaSTest {
    private val footing = SBCFooting()

    @Test
    fun punchingAlphaSIs40ForInteriorColumn() {
        val r = footing.checkPunchingShear(25.0, 300.0, 600.0, 700.0, 1000.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.75 * 0.33 * sqrt(20.0), r.shearCapacity, 1e-4)
    }
}
