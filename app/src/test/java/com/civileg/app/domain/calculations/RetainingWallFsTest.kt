package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Audit-D finding #17: overturning/sliding FS limits were fixed at 1.5/1.5 (ECP, SBC)
 * regardless of backfill type. References require 2.0/2.0 for cohesive backfill.
 * Source: "Analysis and Proportioning of Retaining Walls" course notes, printed
 * pp.11-12: sliding >= 1.5 granular / >= 2.0 cohesive; overturning >= 1.5 granular /
 * >= 2.0 cohesive. ACI engine already used OT 2.0.
 */
class RetainingWallFsTest {
    private fun input(cohesive: Boolean) = RetainingWallInput(
        wallHeight = 4000.0, stemBaseThickness = 400.0, stemTopThickness = 250.0,
        baseWidth = 2800.0, baseThickness = 500.0, toeLength = 800.0, heelLength = 1600.0,
        soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
        waterTableDepth = 99.0, fcu = 30.0, fy = 400.0, isCohesiveBackfill = cohesive
    )

    @Test fun ecpCohesiveUses20() {
        val r = ECPRetainingWall().designRetainingWall(input(true))
        val ot = r.safetyChecks.first { it.name == "OT FS" }
        assertEquals(2.0, ot.limit, 1e-9)
    }
    @Test fun ecpGranularUses15() {
        val r = ECPRetainingWall().designRetainingWall(input(false))
        assertEquals(1.5, r.safetyChecks.first { it.name == "OT FS" }.limit, 1e-9)
    }
    @Test fun sbcCohesiveUses20() {
        val r = SBCRetainingWall().designRetainingWall(input(true))
        assertEquals(2.0, r.safetyChecks.first { it.name == "Sliding FS" }.limit, 1e-9)
    }
    @Test fun aciCohesiveSlidingUses20() {
        val r = ACIRetainingWall().designRetainingWall(input(true))
        assertEquals(2.0, r.safetyChecks.first { it.name == "Sliding FS" }.limit, 1e-9)
    }
}
