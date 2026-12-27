// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    /**
     * What this guard pins, and why its name changed: it was written to prove the effective-stress thrust left the dry
     * case alone, and it still does - every submerged term is zero with the water below the base. But the stem is now
     * weighed over its own height, H - tFooting instead of H, which is a smaller self-weight and therefore a smaller
     * restoring moment. So the dry numbers are not the ones this guard was born with, and pretending otherwise would
     * have meant either leaving the stem wrong or deleting a guard that still has work to do. It now pins the dry case
     * with the stem weighed over H - tFooting, and every number below is derived rather than read off the engine.
     *
     * H = 4, tBase 0.4, tTop 0.25, tFooting 0.5, B 2.8, toe 0.8, heel 1.6, gamma 18, Ka 1/3, q 10, mu 0.5.
     *   Pa  = 0.5*(1/3)*18*16 + (1/3)*10*4 = 48.0 + 13.333 = 61.333 kN/m
     *   Mo  = 48.0*(4 - 8/3) + 13.333*2 = 64.0 + 26.667 = 90.667 kN.m/m
     *   stem  = 0.5*(0.4+0.25)*(4-0.5)*25 = 28.4375 kN/m @ 0.8 + 0.3225/1.95 = 0.965385 m
     *   base  = 2.8*0.5*25 = 35.0 @ 1.4 ; heel soil = 1.6*3.5*18 = 100.8 @ 2.0
     *   Mr  = 27.453 + 49.0 + 201.6 = 278.053 kN.m/m   -> OT FS = 278.053/90.667 = 3.0668
     *   W   = 28.4375 + 35.0 + 100.8 = 164.2375 kN/m
     *   passive = 0.5*18*0.5^2*3 = 6.75, halved 3.375 -> sliding = (82.119 + 3.375)/61.333 = 1.3940
     *   e = |1.4 - (278.053-90.667)/164.2375| = 0.25906 < B/6 -> qmax = 58.656*(1 + 6*0.25906/2.8) = 91.21 kPa
     */
    @Test
    fun theDryCaseKeepsItsNumbersWithTheStemWeighedOverItsOwnHeight() {
        val r = ecp(99.0)
        assertEquals("dry overturning FS, stem over H - tFooting", 3.0668, r.overturningFS, 1e-4)
        assertEquals("dry sliding FS, stem over H - tFooting", 1.3940, r.slidingFS, 1e-4)
        assertEquals("dry bearing pressure, stem over H - tFooting", 91.21, r.maxBearingPressure, 0.05)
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
        // With the stem over H - tFooting: W = 28.4375 + 35.0 + 69.408 = 132.8455 kN/m, Mr = 27.453 + 49.0 + 69.408*2.0
        // = 215.269, so OT FS = 215.269/116.107 = 1.8541; passive on gamma' = 0.5*8.19*0.25*3 = 3.071, halved 1.536,
        // so sliding = (66.423 + 1.536)/74.413 = 0.9133.
        assertEquals("overturning at zwt = 2.0 m", 1.8541, two.overturningFS, 1e-4)
        assertEquals("sliding at zwt = 2.0 m", 0.9133, two.slidingFS, 1e-4)
    }
}
