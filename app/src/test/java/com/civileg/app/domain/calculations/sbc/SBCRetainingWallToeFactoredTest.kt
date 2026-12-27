// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 13 (SBC + ACI twins): toe steel is designed on the FACTORED bearing trapezoid.
 * SBC 304 clause 5.3.8 factors lateral earth pressure H by 1.6
 * (ACI 318-14 5.3.1(e) identical). Pre-fix the toe moment demand was service-level (x1.0)
 * while the capacity carried phi=0.9: under-designed by the full load factor.
 *
 * Expected value (self-consistent with exposed service pressures):
 *   toeMoment = max(0, the trapezoid about the stem face, peak at whichever end the resultant is nearer) * 1.6
 * The form this line carried before - maxBP*toe^2/2 - minBP*toe^2/6 - read q*toe^2/3 against a true q*toe^2/2 at
 * uniform pressure, and up to three times high when the peak sits at the stem face. See RetainingWallToeMomentTest.
 */
class SBCRetainingWallToeFactoredTest {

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
    fun sbcToeMomentIsFactoredBy16() {
        val r = SBCRetainingWall().designRetainingWall(input())
        // This wall's resultant is toe-ward of the base centreline, so the peak is at the toe edge: the engine reports
        // qmax 76.765 and qmin 17.749, the trapezoid about the face at the toe-edge peak is
        // 76.765*0.25/3 + 17.749*0.25/6 = 7.1366 kN.m/m, and 1.6 x that is 11.4186. A literal, not a recomputation:
        // the expectation must not be built from the function it is checking.
        val expected = 11.4186
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }

    @Test
    fun aciToeMomentIsFactoredBy16() {
        val r = ACIRetainingWall().designRetainingWall(input())
        // This wall's resultant is toe-ward of the base centreline, so the peak is at the toe edge: the engine reports
        // qmax 76.765 and qmin 17.749, the trapezoid about the face at the toe-edge peak is
        // 76.765*0.25/3 + 17.749*0.25/6 = 7.1366 kN.m/m, and 1.6 x that is 11.4186. A literal, not a recomputation:
        // the expectation must not be built from the function it is checking.
        val expected = 11.4186
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }
}
