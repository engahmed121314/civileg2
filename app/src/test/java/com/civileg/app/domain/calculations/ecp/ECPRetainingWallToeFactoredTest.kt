// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Finding 13 (ECP): toe steel is designed on the FACTORED bearing trapezoid.
 * ECP 203-2025 Eq 3-3 (printed 3-3) factors lateral earth pressure by 1.60; Eq 3-1
 * (printed 3-2) factors live load by 1.60; dead is 1.40, so 1.6 is conservative for
 * every component of the toe moment. Pre-fix the design used the service moment (x1.0)
 * while the report showed x1.4.
 *
 * Expected value: toeMoment = the statics form * 1.6. ECP 202 Part 7 prints no algebraic expression for the toe
 * moment (7/2/6/2 (هـ-2) refers to figure 7-28(c) and leaves M_t to statics), so the form the ACI and
 * SBC engines use governs: R times the centroid, peak at whichever end of the toe the resultant is nearer. On this
 * geometry the resultant is toe-ward, so the peak is at the toe edge.
 * from the service pressures the engine exposes in the result (self-consistent chain).
 */
class ECPRetainingWallToeFactoredTest {
    private val wall = ECPRetainingWall()

    @Test
    fun toeMomentIsFactoredBy16() {
        val input = RetainingWallInput(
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
            fy = 360.0,
            baseFrictionCoeff = 0.5,
            soilBearingCapacity = 200.0
        )
        val r = wall.designRetainingWall(input)
        // qmax 76.765, qmin 17.749: the trapezoid about the face at the toe-edge peak is
        // 76.765*0.25/3 + 17.749*0.25/6 = 7.1366 kN.m/m, and 1.6 x that is 11.4186. A literal, not a recomputation
        // through the function under test.
        val expected = 11.4186
        assertEquals(expected, r.toeMoment, expected * 0.01)
    }
}
