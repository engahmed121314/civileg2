// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A wall whose resultant falls outside its base has no bearing pressure, and the page must not print one.
 *
 * The three engines computed a triangular distribution over the arm (B/2 - e) and clamped that arm at 0.01 m, so once
 * the resultant left the base the printed stress became 2W/0.03: the wall's own weight divided by the clamp. On the
 * 3.0 m wall below it printed 4474.6 kPa against a 200 kPa capacity at every surcharge from 40 kN/m2 upwards - the
 * same figure for four different loads, which is the proof that it was not a stress at all. A stress that ignores the
 * load is not an over-limit result, it is the arithmetic reporting its own floor, and a reader cannot tell it from a
 * design that is merely too heavily loaded.
 *
 * The engines now compute nothing in that case and say so, and the row carries no number: a smaller plausible stress
 * would read as a design, which is the same lie in a quieter voice.
 */
class RetainingWallOverturningBearingTest {

    /** The page's own inputs: height 3.0, soil 18, friction 30, fcu 25, fy 360, dimensions from the height. */
    private fun input(surcharge: Double): RetainingWallInput {
        val g = RetainingWallDerivedGeometry.forHeight(3.0)
        return RetainingWallInput(
            wallHeight = 3.0,
            stemBaseThickness = g.stemBaseThicknessM, stemTopThickness = g.stemTopThicknessM,
            baseWidth = g.baseWidthM, baseThickness = g.baseThicknessM,
            toeLength = g.toeLengthM, heelLength = g.heelLengthM,
            soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = surcharge,
            waterTableDepth = g.waterTableDepthM, fcu = 25.0, fy = 360.0, isCohesiveBackfill = false
        )
    }

    private fun engines(): List<Pair<String, RetainingWallDesign>> = listOf(
        "ECP" to ECPRetainingWall(),
        "ACI" to ACIRetainingWall(),
        "SBC" to SBCRetainingWall()
    )

    @Test
    fun whenTheResultantLeavesTheBaseNoBearingPressureIsComputed() {
        for ((name, engine) in engines()) {
            val res = engine.designRetainingWall(input(40.0))
            val row = res.safetyChecks.first { it.name == "Bearing" }
            assertTrue("$name: the row has to say it was not assessed", row.notAssessed)
            assertFalse("$name: a wall that overturns is not safe", row.isSafe)
            // No figure at all. 0.0 is the absence, and the page prints the sentence instead of it.
            assertEquals("$name: the row must carry no stress", 0.0, row.value, 0.0)
            assertEquals("$name: no maximum pressure exists", 0.0, res.maxBearingPressure, 0.0)
            assertEquals("$name: no minimum pressure exists", 0.0, res.minBearingPressure, 0.0)
            assertEquals("$name: no factor exists either", 0.0, res.bearingFS, 0.0)
            assertTrue("$name: the sentence says where the resultant is: " + row.description,
                row.description.contains("outside the base"))
            assertTrue("$name: and what to do about it: " + row.description,
                row.description.contains("Widen the base or reduce the surcharge"))
        }
    }

    /**
     * The other half of the same row: inside the base the pressure is a pressure and it is printed. Without this the
     * first case would pass on an engine that never computes a bearing pressure at all.
     */
    @Test
    fun insideTheBaseTheRowStillCarriesItsStress() {
        for ((name, engine) in engines()) {
            val res = engine.designRetainingWall(input(10.0))
            val row = res.safetyChecks.first { it.name == "Bearing" }
            assertFalse("$name: this wall's resultant is inside the base, so the row is assessed", row.notAssessed)
            assertEquals("$name: qmax on the 3.0 m wall at 10 kN/m2 surcharge", 159.74, row.value, 0.01)
            assertEquals("$name: the result carries the same figure the row does", 159.74, res.maxBearingPressure, 0.01)
        }
    }

    /**
     * The defect itself, stated as the number it printed: every surcharge past the point of overturning came out as one
     * figure. Each is now its own state, and none of them carries a stress.
     */
    @Test
    fun theStressNoLongerStaysTheSameWhateverTheLoad() {
        for ((name, engine) in engines()) {
            val rows = listOf(40.0, 60.0, 120.0).map { q ->
                engine.designRetainingWall(input(q)).safetyChecks.first { it.name == "Bearing" }
            }
            assertTrue("$name: all three overturn, so all three are unassessed", rows.all { it.notAssessed })
            assertTrue("$name: and none of them prints the old 4474.6", rows.none { it.value > 1.0 })
        }
    }
}
