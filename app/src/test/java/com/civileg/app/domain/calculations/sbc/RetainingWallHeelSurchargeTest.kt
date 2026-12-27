// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Findings 15 (SBC/ACI) and 22 (ECP): heel moment and shear factor the soil over the
 * heel (dead) and the surcharge (live) separately; the heel shear was also reported
 * unfactored in the SBC/ACI twins.
 * ECP 203-2025 Eq 3-3: 1.4.D + 1.6.L. SBC 304-CR-18 Table 5.3.1 Eq (5.3.1b)
 * Table 5.3.1: 1.4.D + 1.7.L. SBCRetainingWall uses LF_DEAD = 1.4, LF_LIVE = 1.7;
 * ACIRetainingWall keeps ACI 318-14 5.3.1(b) 1.2/1.6.
 *
 * Hand calc (shared input: H=3.0, tBase=0.4, gamma=18, q=10, heel=1.3):
 *   soil = (3.0-0.4) x 18 = 46.8 kN/m; heel^2/2 = 0.845
 *   SBC:     Mu = (46.8x1.4 + 10x1.7) x 0.845 = 69.7294 kN.m/m (was 56.8x0.845x1.2 = 57.59)
 *            Vu = (46.8x1.4 + 10x1.7) x 1.3   = 107.276  kN/m  (was unfactored 73.84)
 *   ACI:     Mu = (46.8x1.2 + 10x1.6) x 0.845 = 60.9752 kN.m/m (ACI 318-14 5.3.1b)
 *            Vu = (46.8x1.2 + 10x1.6) x 1.3   = 93.808  kN/m
 *   ECP:     Mu = (46.8x1.4 + 10x1.6) x 0.845 = 68.8844 kN.m/m (was 67.19)
 *            Vu = (46.8x1.4 + 10x1.6) x 1.3   = 105.976 kN/m  (was 103.58)
 */
class RetainingWallHeelSurchargeTest {

    private fun input() = RetainingWallInput(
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
        waterTableDepth = 5.0,
        fcu = 25.0,
        fy = 400.0,
        baseFrictionCoeff = 0.5,
        soilBearingCapacity = 200.0
    )

    @Test
    fun sbcHeelFactorsSurchargeAsLive() {
        val r = SBCRetainingWall().designRetainingWall(input())
        assertEquals(69.7294, r.heelMoment, 0.01)
        assertEquals(107.276, r.heelShear, 0.01)
    }

    @Test
    fun aciHeelFactorsSurchargeAsLive() {
        val r = ACIRetainingWall().designRetainingWall(input())
        assertEquals(60.9752, r.heelMoment, 0.01)
        assertEquals(93.808, r.heelShear, 0.01)
    }

    @Test
    fun ecpHeelFactorsSurchargeAsLive() {
        val r = ECPRetainingWall().designRetainingWall(input())
        assertEquals(68.8844, r.heelMoment, 0.01)
        assertEquals(105.976, r.heelShear, 0.01)
    }
}
