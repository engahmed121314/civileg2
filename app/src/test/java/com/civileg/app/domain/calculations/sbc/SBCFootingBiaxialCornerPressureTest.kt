package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 2: SBC isolated footing must SUM both eccentricity terms for the biaxial
 * corner pressure (linear pressure statics), not take max(uniaxial X, uniaxial Y).
 *
 * Hand calculation (factored inputs axial=1500 kN, Mx=My=150 kN.m, SBC=200 kPa, t=500 mm,
 * column 400x400, SBC DEAD_LIVE average factor 1.4):
 *   P_service = 1500/1.4 = 1071.4286 kN; M_service = 107.1429 kN.m
 *   netSBC = 200 - 25*0.5 = 187.5 kPa; area = 1071.4286*1.1/187.5 = 6.28571 m2
 *   side = 2507.1 mm -> rounded 2550 mm; A = 6.5025 m2; q_avg = 164.7718 kPa
 *   e = 107.1429/1071.4286 = 0.1 m; 6e/B = 6*0.1/2.55 = 0.235294 (both axes)
 *   corner: q_max = 164.7718*(1 + 0.235294 + 0.235294) = 242.31 kPa
 *           q_min = 164.7718*(1 - 0.470588) = 87.23 kPa
 * Pre-fix code returned max(164.7718*1.235294, same) = 203.54 kPa (-16%).
 */
class SBCFootingBiaxialCornerPressureTest {
    private val footing = SBCFooting()

    @Test
    fun biaxialCornerPressureSumsBothEccentricities() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1500.0, 150.0, 150.0, 200.0, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), null
        )
        assertEquals(242.31, r.maxSoilPressure, 0.05)
    }
}
