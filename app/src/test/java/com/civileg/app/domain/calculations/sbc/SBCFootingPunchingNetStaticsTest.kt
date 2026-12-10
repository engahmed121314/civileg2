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
 *   side=1600 mm, q_avg = 500 kPa, q_factored = 500*1.55 = 775 kPa, d = 415 mm
 *   zone inside critical perimeter = (400+415)^2 = 0.664225 m2
 *   net force = 1984 - 775*0.664225 = 1469.23 kN
 *   b0 = 2*(400+400) + 4*415 = 3260 mm
 *   v_applied = 1469.23e3 / (3260*415) = 1.0860 MPa
 * Pre-fix: 0.90*1984e3/(3260*415) = 1.3197 MPa (+21% demand error).
 */
class SBCFootingPunchingNetStaticsTest {
    private val footing = SBCFooting()

    @Test
    fun punchingDemandIsColumnLoadMinusSoilReactionInsidePerimeter() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1984.0, 0.0, 0.0, 562.5, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1984.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.SBC),
            maxAggregateMm = 20.0
        )
        assertEquals(1.0860, r.punchingShearCheck.appliedShear, 0.001)
    }
}
