// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.RetainingWallInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP retaining wall stability, hand case: H=4m, stem 0.5->0.25, B=3m (toe 1.0, heel 1.5),
 * base t=0.5, gamma=18, phi=30, q=10 kPa, dry (zwt=99), mu=0.5, SBC=200.
 *   Ka = tan^2(45-30/2) = 0.33333 (Rankine)
 *   paSoil = 0.5*0.33333*18*4^2 = 48.0; paSurcharge = 0.33333*10*4 = 13.333 (Rankine rectangular, at H/2)
 *   totalPa = 61.333
 *   Mo = 48*4/3 + 13.333*2 = 90.667 kNm/m
 *   W: stem 0.5*(0.5+0.25)*(4-0.5)*25 = 32.8125 @ toe+0.1944; base 3*0.5*25 = 37.5 @ 1.5; heel soil 1.5*3.5*18 = 94.5 @ 2.25
 *   Mr = 39.19+56.25+212.63 = 308.068 -> OT FS = 3.3978
 *   Passive: Kp = tan^2(60) = 3.0; Pp = 0.5*18*0.5^2*3 = 6.75; halved (FS 2 on passive, app value) = 3.375
 *   sliding FS = (0.5*164.8125 + 3.375)/61.333 = 1.3986; no-passive = 1.3436
 *   e = |1.5 - (308.068-90.667)/164.8125| = 0.1809 < B/6; qmax = 54.9375*(1+6e/3) = 74.82 -> bearing FS 2.6732
 *
 * The stem is weighed over its own height, H - tFooting, so every self-weight term above is the corrected one and the
 * numbers are derived from the geometry rather than read off the engine.
 */
class ECPRetainingWallPassiveHandCheckTest {
    private val r = ECPRetainingWall().designRetainingWall(
        RetainingWallInput(wallHeight = 4.0, stemBaseThickness = 0.5, stemTopThickness = 0.25,
            baseWidth = 3.0, baseThickness = 0.5, toeLength = 1.0, heelLength = 1.5, soilDensity = 18.0,
            frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = 99.0, fcu = 30.0, fy = 400.0,
            baseFrictionCoeff = 0.5, soilBearingCapacity = 200.0)
    )

    @Test fun overturningAndBearing() {
        // With the stem weighed over H - tFooting = 3.5 m instead of 4.0: stem = 0.5*0.75*3.5*25 = 32.8125 kN/m at
        // 1.0 + 0.4375/2.25 = 1.19444 m, so Mr = 39.193 + 56.25 + 212.625 = 308.068 and OT FS = 308.068/90.667 = 3.3978.
        // W = 32.8125 + 37.5 + 94.5 = 164.8125; e = |1.5 - (308.068-90.667)/164.8125| = 0.18092 < B/6, so
        // qmax = 54.9375*(1 + 6*0.18092/3) = 74.816 kPa and bearing FS = 200/74.816 = 2.6732.
        assertEquals(3.3978, r.overturningFS, 0.001)
        assertEquals(74.816, r.maxBearingPressure, 0.01)
        assertEquals(2.6732, r.bearingFS, 0.001)
    }

    @Test fun slidingWithHalvedPassiveSingleVerdict() {
        // (0.5*164.8125 + 3.375)/61.333 = 85.781/61.333 = 1.3986
        assertEquals(1.3986, r.slidingFS, 0.001)
        // one sliding verdict only: the no-passive info row was removed (hand value 0.5*169.5/61.333 = 1.3818 is no longer listed)
        assertEquals(1, r.safetyChecks.count { it.name.startsWith("Sliding") })
    }
}
