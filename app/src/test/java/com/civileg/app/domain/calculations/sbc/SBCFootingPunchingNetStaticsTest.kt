// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 5: punching demand is the column load minus the factored soil reaction under
 * the critical perimeter (statics), not a flat x0.90 factor with no code basis.
 *
 * Hand calculation (SBC DEAD_LIVE average factor 1.55, SBC 304-CR-2018 Table 5.3.1;
 * axial=1984 kN factored, SBC=562.5 kPa, t=500 mm, column 400x400):
 *   P_service = 1984/1.55 = 1280 kN; netSBC = 550 kPa; area = 1280*1.1/550 = 2.56 m2
 *   side=1600 mm, q_avg = 500 kPa, q_factored = 500*1.55 = 775 kPa
 *   d = h - cover - half the bar the design places = 500 - 75 - 6 = 419 mm (the design places Dia 12)
 *   zone inside critical perimeter = (400+419)^2 = 0.670761 m2
 *   net force = 1984 - 775*0.670761 = 1464.16 kN
 *   b0 = 2*(400+400) + 4*419 = 3276 mm
 *   v_applied = 1464.16e3 / (3276*419) = 1.0667 MPa
 *
 * This number was 1.0860 MPa while the engine checked the section at d = 415 mm, the half of a Dia 20
 * bar assumed before any bar was chosen: (400+415)^2 = 0.664225 m2, net 1469.23 kN, b0 = 3260 mm,
 * 1469.23e3/(3260*415) = 1.0860. The design places Dia 12 on this footing, so the demand that is
 * actually there is the one at 419 mm. The move is the stand-in leaving, not a regression.
 *
 * Pre-fix (before the net-statics finding, and independent of the depth): 0.90*1984e3/(3260*415) =
 * 1.3197 MPa, a 21% demand error from the flat factor.
 */
class SBCFootingPunchingNetStaticsTest {
    private val footing = SBCFooting()

    @Test
    fun punchingDemandIsColumnLoadMinusSoilReactionInsidePerimeter() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1984.0, 0.0, 0.0, 562.5, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1984.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.SBC)
        )
        assertEquals(1.0667, r.punchingShearCheck.appliedShear, 0.001)
    }
}
