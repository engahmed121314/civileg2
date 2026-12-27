package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallDesign
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The design's water table has to reach the sheet, and the sheet draws what the result carries.
 *
 * The page handed the drawing 0.0 for the water table on every design, and the drawing reads 0.0 as "no water": a wall
 * designed with water above its base drew a dry sheet, printed WATER as nothing, and showed a pressure diagram with no
 * water in it beside a thrust that included the water. The result now carries the depth it was designed with, so the
 * sheet cannot be drawn from a number the design never used.
 */
class RetainingWallWaterTableCarriedTest {

    /**
     * The page's own wall: the dimensions the geometry derives for a 4.0 m wall, and the depth entered on the page,
     * handed to the engine as the input it is. The depth is NOT taken from the geometry here - the geometry's own
     * override is the subject of its own test, in the commit that adds it - so this file does not depend on an API
     * that a branch might not carry.
     */
    private fun input(waterTable: Double): RetainingWallInput {
        val g = RetainingWallDerivedGeometry.forHeight(4.0)
        return RetainingWallInput(
            wallHeight = 4.0,
            stemBaseThickness = g.stemBaseThicknessM, stemTopThickness = g.stemTopThicknessM,
            baseWidth = g.baseWidthM, baseThickness = g.baseThicknessM,
            toeLength = g.toeLengthM, heelLength = g.heelLengthM,
            soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
            waterTableDepth = waterTable, fcu = 25.0, fy = 360.0, isCohesiveBackfill = false
        )
    }

    private fun engines(): List<Pair<String, RetainingWallDesign>> = listOf(
        "ECP" to ECPRetainingWall(),
        "ACI" to ACIRetainingWall(),
        "SBC" to SBCRetainingWall()
    )

    @Test
    fun theResultCarriesTheDepthItWasDesignedWith() {
        for ((name, engine) in engines()) {
            val res = engine.designRetainingWall(input(2.0))
            assertEquals("$name: the sheet is drawn at the depth the design used", 2.0, res.waterTableDepthM, 1e-9)
        }
    }

    @Test
    fun aDryWallCarriesTheDepthItActuallyRanWith() {
        // H + 1.0 m, below the base: the drawing reads any depth past the wall height as no water, so the dry case
        // survives the change rather than being drawn wet by a sentinel.
        for ((name, engine) in engines()) {
            val res = engine.designRetainingWall(input(5.0))
            assertEquals("$name: a dry wall's depth is still its own depth", 5.0, res.waterTableDepthM, 1e-9)
        }
    }
}
