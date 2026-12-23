package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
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
 */
class RetainingWallFsTest {
    private fun input(cohesive: Boolean) = RetainingWallInput(
        wallHeight = 4000.0, stemBaseThickness = 400.0, stemTopThickness = 250.0,
        baseWidth = 2800.0, baseThickness = 500.0, toeLength = 800.0, heelLength = 1600.0,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = 99.0, fcu = 30.0, fy = 400.0, isCohesiveBackfill = cohesive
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
    @Test fun aciAndSbcKeepTheirOwnAppValues() {
        // Read from the engines, not assumed: ACI's overturning floor is 2.0 on both backfills (ACIRetainingWall.kt
        // OT_FS_GRANULAR and OT_FS_COHESIVE), SBC's is 1.5 on granular. Neither code states a retaining-wall stability
        // factor, so these are app values and each engine's own number is pinned here.
        assertEquals(2.0, ACIRetainingWall().designRetainingWall(input(false)).safetyChecks.first { it.name == "OT FS" }.limit, 1e-9)
        assertEquals(1.5, SBCRetainingWall().designRetainingWall(input(false)).safetyChecks.first { it.name == "OT FS" }.limit, 1e-9)
    }
}
