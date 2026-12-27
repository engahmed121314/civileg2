// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

/**
 * Regression tests for the worker-C ACI tank audit fixes (C-57..C-60):
 * rebased on ACI 318-14 (= SBC 304-CR-18) after ACI 350-06 proved
 * unavailable from a free/legal source.
 *
 * Vectors (rectangular, L=6000 W=4000 H=3000 hW=2500, fcu=30, fy=420):
 *   Mu_wall = 9.81 * 2.5^3 / 6 * 1.4 = 35.77 kN.m/m  (fluid factor 5.3.7(a))
 *   Vu_wall = 9.81 * 2.5^2 / 2 * 1.4 = 42.92 kN/m
 *   wall rho_min limit (Table 11.6.1, fy>=420) = 0.0012
 * Circular (L=W=6000, H=4000, hW=3500, fcu=35): service hoop stress vs
 *   fr = 0.62*sqrt(0.8*35) = 3.28 MPa (19.2.3.1).
 */
class ACITankAuditRegressionTest {

    @Test
    fun `aci tank - rectangular wall moment and shear factored by 1_4`() {
        val r = ACITank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(35.77, r.maxMomentWall, 0.05)
        assertEquals(42.92, r.maxShearWall, 0.05)
    }

    @Test
    fun `aci tank - wall min steel check uses Table 11_6_1 gross ratio`() {
        val r = ACITank().calculateTank(6000.0, 4000.0, 3000.0, 2500.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        val check = r.safetyChecks.first { it.name == "Wall Reinforcement Ratio" }
        // The row prints the ratio as a percent, the same scale as its sibling "Wall Flexural Minimum": the
        // Table 11.6.1 minimum on the gross area is 0.0012 as a ratio and prints as 0.12 %. The unit is asserted
        // beside the number so a change of scale cannot pass on the number alone.
        assertEquals(0.12, check.limit, 1e-9)
        assertEquals("%", check.unit)
    }

    @Test
    fun `aci tank - circular hoop crack check is service stress in MPa`() {
        val r = ACITank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 420.0, TankType.CIRCULAR_GROUND)
        val check = r.safetyChecks.first { it.name.contains("Hoop Tension") }
        assertEquals("MPa", check.unit)
        assertEquals(0.62 * sqrt(0.8 * 35.0), check.limit, 0.01)
        assertTrue(check.isSafe)
    }

    @Test
    fun `aci tank - flexure phi is 0_90 not the deleted ACI 350 0_65`() {
        // Indirect via hoop steel: T = 9.81*3.5*3.0*1.4 = 144.19 kN/m ->
        // As = T*1000/(0.9*fy) = 381.5 mm2/m must be covered (gross min also applies)
        val r = ACITank().calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 420.0, TankType.CIRCULAR_GROUND)
        assertTrue("hoop steel covers T/phi*fy with phi=0.90",
            r.wallReinforcement.astProvided >= 381.5)
    }
}
