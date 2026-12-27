// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 2: SBC isolated footing must SUM both eccentricity terms for the biaxial
 * corner pressure (linear pressure statics), not take max(uniaxial X, uniaxial Y).
 *
 * Hand calculation (factored inputs axial=1500 kN, Mx=My=150 kN.m, SBC=200 kPa, t=500 mm,
 * column 400x400, SBC DEAD_LIVE average factor 1.55, SBC 304-CR-2018 Table 5.3.1):
 *   P_service = 1500/1.55 = 967.742 kN; M_service = 96.774 kN.m
 *   netSBC = 200 - 25*0.5 = 187.5 kPa; area = 967.742*1.1/187.5 = 5.6774 m2
 *   side = 2382.8 mm -> rounded 2400 mm; A = 5.76 m2; q_avg = 168.011 kPa
 *   e = 96.774/967.742 = 0.1 m; 6e/B = 6*0.1/2.4 = 0.25 (both axes)
 *   corner: q_max = 168.011*(1 + 0.25 + 0.25) = 252.02 kPa
 *           q_min = 168.011*(1 - 0.5) = 84.01 kPa
 * Pre-fix code returned max(168.011*1.25, same) = 210.01 kPa (-17%).
 */
class SBCFootingBiaxialCornerPressureTest {
    private val footing = SBCFooting()

    // The biaxial arithmetic above is the record of what this design computes once it has a service moment. Today the
    // engine holds one moment and cannot say which load case it came from, so the moment is refused rather than divided by
    // a load factor - the same reason the axial stopped being divided. The assertion returns to 252.02 kPa when the page
    // takes the service moment as its own input.
    @Test
    fun aBiaxialMomentIsRefusedUntilAServiceMomentIsAnInput() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            footing.designIsolatedFooting(
                25.0, 400.0, 400.0, 400.0, 1500.0, 150.0, 150.0, 200.0, 500.0,
                LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1500.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.SBC)
            )
        }
        assertTrue("${e.message}", e.message!!.contains("Moments are not supported"))
    }
}
