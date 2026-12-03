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
 *   W: stem 0.5*(0.5+0.25)*4*25 = 37.5 @ toe+0.1944; base 3*0.5*25 = 37.5 @ 1.5; heel soil 1.5*3.5*18 = 94.5 @ 2.25
 *   Mr = 44.79+56.25+212.63 = 313.667 -> OT FS = 3.4596
 *   Passive: Kp = tan^2(60) = 3.0; Pp = 0.5*18*0.5^2*3 = 6.75; halved (FS 2 on passive, app value) = 3.375
 *   sliding FS = (0.5*169.5 + 3.375)/61.333 = 1.4368; no-passive = 1.3818
 *   e = |1.5 - (313.667-90.667)/169.5| = 0.1844 < B/6; qmax = 56.5*(1+6e/3) = 77.33 -> bearing FS 2.586
 */
class ECPRetainingWallPassiveHandCheckTest {
    private val r = ECPRetainingWall().designRetainingWall(
        RetainingWallInput(wallHeight = 4.0, stemBaseThickness = 0.5, stemTopThickness = 0.25,
            baseWidth = 3.0, baseThickness = 0.5, toeLength = 1.0, heelLength = 1.5, soilDensity = 18.0,
            frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = 99.0, fcu = 30.0, fy = 400.0,
            baseFrictionCoeff = 0.5, soilBearingCapacity = 200.0)
    )

    @Test fun overturningAndBearing() {
        assertEquals(3.4596, r.overturningFS, 0.001)
        assertEquals(77.333, r.maxBearingPressure, 0.01)
        assertEquals(2.5862, r.bearingFS, 0.001)
    }

    @Test fun waterTableAppliesBuoyancyToStabilisingWeights() {
        // WT at mid-height (zwt=2 -> hWater=2): submerged parts keep buoyant unit weights
        // (concrete 25-9.81=15.19, soil 18-9.81=8.19); lever arms and the pressure terms unchanged.
        //   stemW = 0.375*(25*2 + 15.19*2) = 30.1425; baseW = 3*15.19*0.5 = 22.785
        //   soilW = 1.5*(18*2 + 8.19*1.5) = 72.4275; W = 125.355 (was 169.5 with dry weights)
        //   Mr = 30.1425*1.19444 + 22.785*1.5 + 72.4275*2.25 = 233.14
        //   Mo = 12*4/3 + 19.62*2.667 + 13.333*2 = 94.987 (existing pressure model)
        //   OT = 2.4545 (dry weights gave 3.3022 on the same pressures)
        //   Pp = 0.5*8.19*0.5^2*3 = 3.0713, halved 1.5356 -> sliding = (0.5*125.355+1.5356)/44.953 = 1.4284
        //   e = 0.3979 < B/6; qmax = 41.785*(1+6e/3) = 75.03 -> bearing FS = 200/75.03 = 2.6654
        val wet = ECPRetainingWall().designRetainingWall(
            RetainingWallInput(wallHeight = 4.0, stemBaseThickness = 0.5, stemTopThickness = 0.25,
                baseWidth = 3.0, baseThickness = 0.5, toeLength = 1.0, heelLength = 1.5, soilDensity = 18.0,
                frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = 2.0, fcu = 30.0, fy = 400.0,
                baseFrictionCoeff = 0.5, soilBearingCapacity = 200.0)
        )
        assertEquals(2.4545, wet.overturningFS, 0.001)
        assertEquals(1.4284, wet.slidingFS, 0.001)
        assertEquals(75.036, wet.maxBearingPressure, 0.01)
        assertEquals(2.6654, wet.bearingFS, 0.001)
    }

    @Test fun waterTableAtBaseLevelLeavesWeightsUntouched() {
        // Boundary: WT exactly at the base underside -> hWater = 0, no submergence, the dry pins stand.
        val atBase = ECPRetainingWall().designRetainingWall(
            RetainingWallInput(wallHeight = 4.0, stemBaseThickness = 0.5, stemTopThickness = 0.25,
                baseWidth = 3.0, baseThickness = 0.5, toeLength = 1.0, heelLength = 1.5, soilDensity = 18.0,
                frictionAngle = 30.0, surchargeLoad = 10.0, waterTableDepth = 4.0, fcu = 30.0, fy = 400.0,
                baseFrictionCoeff = 0.5, soilBearingCapacity = 200.0)
        )
        assertEquals(3.4596, atBase.overturningFS, 0.001)
        assertEquals(1.4368, atBase.slidingFS, 0.001)
    }

    @Test fun slidingWithHalvedPassiveSingleVerdict() {
        assertEquals(1.4368, r.slidingFS, 0.001)
        // one sliding verdict only: the no-passive info row was removed (hand value 0.5*169.5/61.333 = 1.3818 is no longer listed)
        assertEquals(1, r.safetyChecks.count { it.name.startsWith("Sliding") })
    }
}
