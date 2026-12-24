package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The active thrust under a water table, in effective stress.
 *
 * The engines used to add two terms - the soil triangle above the water and the hydrostatic triangle - and leave out
 * the two the submerged wedge contributes: the constant pressure the soil above the water puts across it,
 * Ka * gamma * hSoil * hWater, and the submerged soil's own triangle, 0.5 * Ka * gamma' * hWater^2. The heel fill was
 * still weighted with the total unit weight below the water. Both errors raised the factor of safety, and the sign of
 * the error was visible: sliding went UP when the water table rose.
 *
 * The dry case is unchanged by construction - every submerged term is zero - and the first test pins that.
 */
class RetainingWallWaterPressureTest {

    private fun input(zwt: Double) = RetainingWallInput(
        wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25,
        baseWidth = 2.8, baseThickness = 0.5, toeLength = 0.8, heelLength = 1.6,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = zwt, fcu = 30.0, fy = 400.0
    )

    private fun ecp(zwt: Double) = ECPRetainingWall().designRetainingWall(input(zwt))

    @Test
    fun theDryCaseDoesNotMove() {
        val r = ecp(99.0)
        assertEquals("dry overturning FS is the number the page printed before this change", 3.1100, r.overturningFS, 1e-4)
        assertEquals("dry sliding FS is the number the page printed before this change", 1.4270, r.slidingFS, 1e-4)
        assertEquals("dry bearing pressure is unchanged", 94.0, r.maxBearingPressure, 0.05)
    }

    @Test
    fun bothFactorsFallAsTheWaterRises() {
        val dry = ecp(99.0)
        val two = ecp(2.0)
        val one = ecp(1.0)
        assertTrue("overturning must fall from dry to 2.0 m: ${dry.overturningFS} -> ${two.overturningFS}",
            two.overturningFS < dry.overturningFS)
        assertTrue("overturning must fall again from 2.0 m to 1.0 m: ${two.overturningFS} -> ${one.overturningFS}",
            one.overturningFS < two.overturningFS)
        assertTrue("sliding must fall from dry to 2.0 m: ${dry.slidingFS} -> ${two.slidingFS}",
            two.slidingFS < dry.slidingFS)
        assertTrue("sliding must fall again from 2.0 m to 1.0 m: ${two.slidingFS} -> ${one.slidingFS}",
            one.slidingFS < two.slidingFS)
    }

    @Test
    fun theSubmergedThrustIsTheEffectiveStressOne() {
        // Hand figures for this wall at zwt = 2.0 m, H = 4 m, Ka = 1/3, gamma = 18, gamma' = 8.19:
        //   dry triangle        0.5 * (1/3) * 18 * 4      = 12.00 kN/m
        //   submerged constant  (1/3) * 18 * 2 * 2        = 24.00 kN/m   (was missing)
        //   submerged triangle  0.5 * (1/3) * 8.19 * 4    =  5.46 kN/m   (was missing)
        //   water               0.5 * 9.81 * 4            = 19.62 kN/m
        //   surcharge           (1/3) * 10 * 4            = 13.33 kN/m
        //   total                                          = 74.41 kN/m
        // The engine no longer exposes the thrust, so the check is on the factors it produces: with the thrust at
        // 44.95 the factors read 2.969 / 1.906, and with the correct 74.41 they read these.
        val two = ecp(2.0)
        assertEquals("overturning at zwt = 2.0 m", 1.8878, two.overturningFS, 1e-4)
        assertEquals("sliding at zwt = 2.0 m", 0.9406, two.slidingFS, 1e-4)
    }
}
