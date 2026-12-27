// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 14 (SBC + ACI twins): stem design must include the water table.
 * Pre-fix the stem moment/shear used dry gamma for the full height and no hydrostatic
 * pressure. Ported the ECP engine's 3-branch model (dry / partial / fully submerged);
 * the fully-submerged shear term uses the physically correct 0.5*g*H^2.
 *
 * Hand calculation (H=3.0 m, base=0.4 m -> stem height 2.6 m, gamma=18, phi=30 -> Ka=1/3,
 * q=10 kPa): water table at 0.4 m (stem fully submerged) vs at 5.0 m (dry stem):
 *   delta_M = -Ka*9.81*H^3/6 + 9.81*H^3/3 = 9.81*17.576*(1/3 - 1/18) = 47.895 kN.m
 *   reported stemMoment is factored by LF_LATERAL=1.6: delta = 76.63 kN.m
 */
class SBCRetainingWallWaterTableTest {

    private fun input(zwt: Double) = RetainingWallInput(
        wallHeight = 3.0,
        stemBaseThickness = 0.4,
        stemTopThickness = 0.25,
        baseWidth = 2.2,
        baseThickness = 0.4,
        toeLength = 0.5,
        heelLength = 1.3,
        soilDensity = 18.0,
        frictionAngle = 30.0,
        surchargeLoad = 10.0,
        waterTableDepth = zwt,
        fcu = 25.0,
        fy = 400.0,
        baseFrictionCoeff = 0.5,
        soilBearingCapacity = 200.0
    )

    @Test
    fun sbcStemIncludesHydrostaticWhenSubmerged() {
        val dry = SBCRetainingWall().designRetainingWall(input(5.0))
        val wet = SBCRetainingWall().designRetainingWall(input(0.4))
        assertEquals(76.63, wet.stemMoment - dry.stemMoment, 1.0)
    }

    @Test
    fun aciStemIncludesHydrostaticWhenSubmerged() {
        val dry = ACIRetainingWall().designRetainingWall(input(5.0))
        val wet = ACIRetainingWall().designRetainingWall(input(0.4))
        assertEquals(76.63, wet.stemMoment - dry.stemMoment, 1.0)
    }
}
