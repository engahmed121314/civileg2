package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 2 (ACI twin): biaxial corner pressure sums both eccentricity terms (statics).
 *
 * Hand calculation (axial=1400 kN, Mx=My=140 kN.m factored, SBC=250 kPa, t=500 mm,
 * column 400x400, ACI DEAD_LIVE factor 1.4):
 *   P_service = 1000 kN and M_service = 100 kN.m are typed. The old derivation divided 1400 and 140 by the averaged
 *   factor 1.4 and produced these same two numbers, so the expected pressure below does not move; what changes is that
 *   the test now states its service inputs instead of the engine inventing them.
 *   netSBC = 250-25*0.5 = 237.5 kPa
 *   area = 1000/237.5 = 4.2105 m2; square side = 2051.96 mm -> rounded 2100 mm; A = 4.41 m2
 *   q_avg = 226.7574 kPa; e = 0.1 m; 6e/B = 0.285714 (both axes)
 *   q_max = 226.7574*(1 + 0.285714 + 0.285714) = 356.33 kPa
 *   Pre-fix max-of-two gave 226.7574*1.285714 = 291.55 kPa (-18%).
 */
class ACIFootingBiaxialTest {
    private val footing = ACIFooting()

    @Test
    fun biaxialCornerPressureSumsBothEccentricities() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1400.0, 140.0, 140.0, 250.0, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            1000.0,  // the service load the old derivation produced for this case, typed so the test states its input
            100.0,   // and the service moment the old derivation produced, typed for the same reason
            100.0
        )
        assertEquals(356.33, r.maxSoilPressure, 0.1)
    }
}
