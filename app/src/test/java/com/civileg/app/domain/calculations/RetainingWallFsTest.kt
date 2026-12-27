// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The factor of safety each engine holds a wall to.
 *
 * This test used to record the opposite for ECP: 1.5 on granular backfill, 2.0 on cohesive, from a course-notes
 * source. ECP 202 Part 7 states both factors and draws no such distinction - 7/2/4/2 requires 2.00 against
 * overturning, 7/2/4/3 requires 2.00 against sliding (1.50 only where a shear key joins the stem to the base) - so
 * the ECP engine now holds every wall to 2.00 whatever the backfill. The granular 1.5 was below the code's number,
 * which means a wall that passed overturning or sliding between 1.55 and 1.99 was passing on a number the code does
 * not permit. ACI 318 and SBC 304 state no retaining-wall stability factor, so those engines keep app values and
 * their cases below pin them as app values.
 *
 * The geometry below is in METRES, and it is the geometry the page itself runs: RetainingWallDerivedGeometry.forHeight(4.0),
 * the same call CalculatorEngine makes. This test used to pass millimetres - a 4000 m wall with a 400 m stem - to engines
 * that take metres. Every limit here is a ratio, so the wrong unit left all of them unchanged and the test stayed green on
 * a wall that does not exist; the bearing pressure it produced was 7.56e9 kPa against a 200 kPa capacity. The unit is
 * pinned below by that pressure, not by a comment.
 */
class RetainingWallFsTest {
    private val heightM = 4.0
    private val geometry = RetainingWallDerivedGeometry.forHeight(heightM)

    private fun input(cohesive: Boolean) = RetainingWallInput(
        wallHeight = heightM,
        stemBaseThickness = geometry.stemBaseThicknessM, stemTopThickness = geometry.stemTopThicknessM,
        baseWidth = geometry.baseWidthM, baseThickness = geometry.baseThicknessM,
        toeLength = geometry.toeLengthM, heelLength = geometry.heelLengthM,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = geometry.waterTableDepthM, fcu = 30.0, fy = 400.0, isCohesiveBackfill = cohesive
    )

    @Test fun ecpUses20WhateverTheBackfill() {
        listOf(true, false).forEach { cohesive ->
            val r = ECPRetainingWall().designRetainingWall(input(cohesive))
            assertEquals(
                "ECP 202 7/2/4/2: overturning at 2.00 (cohesive=$cohesive)",
                2.0, r.safetyChecks.first { it.name == "OT FS" }.limit, 1e-9
            )
            assertEquals(
                "ECP 202 7/2/4/3: sliding at 2.00 (cohesive=$cohesive)",
                2.0, r.safetyChecks.first { it.name == "Sliding FS" }.limit, 1e-9
            )
        }
    }
    @Test fun theEcpRowsNameTheClauseTheirLimitComesFrom() {
        val r = ECPRetainingWall().designRetainingWall(input(false))
        assertTrue(
            "the overturning row must cite 7/2/4/2: ${r.safetyChecks.first { it.name == "OT FS" }.description}",
            r.safetyChecks.first { it.name == "OT FS" }.description.contains("7/2/4/2")
        )
        assertTrue(
            "the sliding row must cite 7/2/4/3: ${r.safetyChecks.first { it.name == "Sliding FS" }.description}",
            r.safetyChecks.first { it.name == "Sliding FS" }.description.contains("7/2/4/3")
        )
    }
    @Test fun sbcCohesiveUses20() {
        val r = SBCRetainingWall().designRetainingWall(input(true))
        assertEquals(2.0, r.safetyChecks.first { it.name == "Sliding FS" }.limit, 1e-9)
    }
    @Test fun aciCohesiveSlidingUses20() {
        val r = ACIRetainingWall().designRetainingWall(input(true))
        assertEquals(2.0, r.safetyChecks.first { it.name == "Sliding FS" }.limit, 1e-9)
    }
    @Test fun theGeometryIsInMetresAndTheWallPassesItsOwnBearingCapacity() {
        // The seven dimensions the app derives hold together: toe + stem + heel is the base width.
        assertEquals(
            "the derived geometry must close on its own base width",
            geometry.baseWidthM, geometry.toeLengthM + geometry.stemBaseThicknessM + geometry.heelLengthM, 1e-9
        )
        // And the wall is a real one: a 4 m wall's base pressure is a fraction of its 200 kPa capacity. In millimetres
        // the same wall reports 7.56e9 kPa against that 200, which is the number that made this row: the limits above
        // are ratios and never noticed the unit, so the bearing pressure is what pins it.
        val metres = ECPRetainingWall().designRetainingWall(input(false))
        assertTrue(
            "a 4 m wall's base pressure is a real pressure: ${metres.maxBearingPressure} kPa",
            metres.maxBearingPressure > 0.0 && metres.maxBearingPressure <= 200.0
        )
        val millimetres = ECPRetainingWall().designRetainingWall(
            input(false).copy(
                wallHeight = 4000.0, stemBaseThickness = 400.0, stemTopThickness = 250.0, baseWidth = 2800.0,
                baseThickness = 500.0, toeLength = 800.0, heelLength = 1600.0, waterTableDepth = 99.0
            )
        )
        // The millimetre copy is not a wall at all: its resultant falls outside its base, so it has no bearing
        // pressure and the engine now says so instead of printing 7.56e9 kPa. The unit is still pinned, from the
        // other side: a metre-scale wall has to produce a real pressure above zero and inside its capacity, so an
        // engine that answered "no pressure" for both would fail the assertion above.
        val mmRow = millimetres.safetyChecks.first { it.name == "Bearing" }
        assertTrue(
            "the millimetre input must fail this check, or the check pins nothing: " +
                "${millimetres.maxBearingPressure} kPa, notAssessed=${mmRow.notAssessed}",
            mmRow.notAssessed && millimetres.maxBearingPressure == 0.0
        )
    }

    @Test fun aciAndSbcKeepTheirOwnAppValues() {
        // Read from the engines, not assumed: ACI's overturning floor is 2.0 on both backfills (ACIRetainingWall.kt
        // OT_FS_GRANULAR and OT_FS_COHESIVE), SBC's is 1.5 on granular. Neither code states a retaining-wall stability
        // factor, so these are app values and each engine's own number is pinned here.
        assertEquals(2.0, ACIRetainingWall().designRetainingWall(input(false)).safetyChecks.first { it.name == "OT FS" }.limit, 1e-9)
        assertEquals(1.5, SBCRetainingWall().designRetainingWall(input(false)).safetyChecks.first { it.name == "OT FS" }.limit, 1e-9)
    }
    @Test fun theFactorsOnThePageGeometryAreTheComputedValues() {
        // The limits above are constants, so on their own they cannot notice a factor that moves. These are the
        // computed values for the page's own geometry, derived here rather than read back from the engine:
        //
        //   H 4 m, stem 0.4/0.25 m, B 2.0 m, tF 0.4 m, toe 0.6 m, heel 1.0 m, dry (zwt 5 > H),
        //   gamma 18 kN/m3, phi 30 -> ka = tan^2(45 - 15) = 1/3, q 10 kN/m2.
        //   pDry = 0.5*ka*gamma*H^2   = 0.5*(1/3)*18*16   = 48.0000 kN/m at H/3
        //   pSur = ka*q*H             = (1/3)*10*4        = 13.3333 kN/m at H/2
        //   Mo   = 48*4/3 + 13.3333*2                     = 90.6667 kN.m/m
        //   stem = 0.5*(0.4+0.25)*(4-0.4)*25              = 29.2500 kN/m, arm 0.6 + 0.165385 = 0.765385
        //   base = 2.0*0.4*25                             = 20.0000 kN/m at 1.0
        //   soil = 1.0*(4-0.4)*18                         = 64.8000 kN/m at 1.5
        //   W    = 114.0500 kN/m
        //   Mr   = 29.25*0.765385 + 20*1.0 + 64.8*1.5     = 139.5875 kN.m/m
        //   OT   = Mr/Mo = 139.5875/90.6667               = 1.53957
        //   SL   = (mu*W + 0.5*Pp)/Pa, mu 0.5, Pp = 0.5*18*0.4^2*3 = 4.32,
        //          Pa = 48 + 13.3333 = 61.3333             = 0.96497
        //   e    = |B/2 - (Mr-Mo)/W| = |1.0 - 48.9208/114.05| = 0.571031 > B/6, so the triangle applies:
        //   qmax = 2*W/(3*(B/2 - e)) = 228.1/1.28691       = 177.26 kPa
        //   bearingFS = 200/177.26                         = 1.12828
        // The stem is weighed over H - tFooting, the correction that landed in #2226; before it these four read
        // 1.56700 / 0.99147 / 178.43 / 1.12088.
        val r = ECPRetainingWall().designRetainingWall(input(false))
        assertEquals("overturning 139.5875/90.6667", 1.53957, r.overturningFS, 0.0005)
        assertEquals("sliding (57.025+2.16)/61.3333", 0.96497, r.slidingFS, 0.0005)
        assertEquals("qmax 228.1/1.28691", 177.26, r.maxBearingPressure, 0.05)
        assertEquals("bearing 200/177.26", 1.12828, r.bearingFS, 0.0005)
    }

    @Test fun theWetCaseRaisesTheThrustAndBothFactorsFall() {
        // The same wall with the water table 2.0 m above the base. The dry case above is the control: it must not move,
        // and this one must fall, because the water is part of the thrust the factors are divided by. Every number
        // below is derived from the printed clauses, then compared with the engine - not read back from it.
        //
        //   hSoil 2.0 m, hWater 2.0 m, gamma_sub = 18 - 9.81 = 8.19, ka = tan^2(45 - 15) = 1/3
        //   soil      = 0.5*(1/3)*18*2^2 + (1/3)*18*2*2 + 0.5*(1/3)*8.19*2^2 = 12.0000 + 24.0000 + 5.4600 = 41.4600
        //   surcharge = (1/3)*10*4                                             = 13.3333
        //   water     = 0.5*9.81*2^2                                           = 19.6200
        //   totalPa   = 12.0000 + 24.0000 + 5.4600 + 19.6200 + 13.3333         = 74.4133 kN/m
        //   Mo   = 12.0000*(4 - 2*2/3) + 24.0000*(2/2) + (5.4600 + 19.6200)*(2*2/3) + 13.3333*(4/2)
        //        = 32.0000 + 24.0000 + 33.4400 + 26.6667                        = 116.1067 kN.m/m
        //   the heel fill below the table weighs gamma_sub, not gamma:
        //   W    = 29.2500 (stem) + 20.0000 (base) + (1.6*18 + 2.0*8.19)      = 94.4300 kN/m
        //   Mr   = 29.2500*0.765385 + 20.0000*1.0 + 45.1800*1.5               = 110.1575 kN.m/m
        //   OT   = 110.1575/116.1067                                          = 0.94876
        //   Pp   = 0.5*8.19*0.4^2*3 = 1.9656 kN/m (submerged, water above the base)
        //   SL   = (0.5*94.4300 + 0.5*1.9656)/74.4133 = (47.2150 + 0.9828)/74.4133 = 0.64770
        val dry = ECPRetainingWall().designRetainingWall(input(false))
        val wet = ECPRetainingWall().designRetainingWall(input(false).copy(waterTableDepth = 2.0))
        assertEquals("dry thrust, unchanged by this case", 61.3333, dry.paTotal, 1e-4)
        assertEquals("dry overturning, unchanged", 1.53957, dry.overturningFS, 0.0005)
        assertEquals("dry sliding, unchanged", 0.96497, dry.slidingFS, 0.0005)
        assertEquals("wet thrust: 12.0000 + 24.0000 + 5.4600 + 19.6200 + 13.3333", 74.4133, wet.paTotal, 1e-4)
        assertEquals("wet overturning 110.1575/116.1067", 0.94876, wet.overturningFS, 0.0005)
        assertEquals("wet sliding (47.2150+0.9828)/74.4133", 0.64770, wet.slidingFS, 0.0005)
        assertTrue(
            "the water must make both factors fall, not rise: ${dry.overturningFS} -> ${wet.overturningFS}, " +
                "${dry.slidingFS} -> ${wet.slidingFS}",
            wet.overturningFS < dry.overturningFS && wet.slidingFS < dry.slidingFS
        )
    }
}
