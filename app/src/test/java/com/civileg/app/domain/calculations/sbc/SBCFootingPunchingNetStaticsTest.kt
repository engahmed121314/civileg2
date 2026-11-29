package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 5: punching demand is the column load minus the factored soil reaction under
 * the critical perimeter (statics), not a flat x0.90 factor with no code basis.
 *
 * Hand calculation (axial=1792 kN factored, SBC=562.5 kPa, t=500 mm, column 400x400,
 * side=1600 mm, q_factored=700 kPa, d=415 mm):
 *   zone inside critical perimeter = (400+415)^2 = 0.664225 m2
 *   net force = 1792 - 700*0.664225 = 1327.04 kN
 *   b0 = 2*(400+400) + 4*415 = 3260 mm
 *   v_applied = 1327.04e3 / (3260*415) = 0.9809 MPa
 * Pre-fix: 0.90*1792e3/(3260*415) = 1.1912 MPa (+21% demand error).
 */
class SBCFootingPunchingNetStaticsTest {
    private val footing = SBCFooting()

    @Test
    fun punchingDemandIsColumnLoadMinusSoilReactionInsidePerimeter() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1792.0, 0.0, 0.0, 562.5, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), null
        )
        assertEquals(0.9809, r.punchingShearCheck.appliedShear, 0.001)
    }
}
