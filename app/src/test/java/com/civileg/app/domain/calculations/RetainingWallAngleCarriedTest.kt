package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.base.RetainingWallResult
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tan

/**
 * The friction angle and the earth pressure coefficient are carried, not reconstructed.
 *
 * The wall sheet used to print its PHI line from an angle recovered by inverting Rankine on Ka - a number the engineer
 * never entered, and one that would be wrong the day an engine used a different Ka. The engines return both the angle
 * they were given and the coefficient they used, and the page prints those.
 */
class RetainingWallAngleCarriedTest {

    private val heightM = 4.0
    private val geometry = RetainingWallDerivedGeometry.forHeight(heightM)

    private fun input(phiDeg: Double) = RetainingWallInput(
        wallHeight = heightM,
        stemBaseThickness = geometry.stemBaseThicknessM, stemTopThickness = geometry.stemTopThicknessM,
        baseWidth = geometry.baseWidthM, baseThickness = geometry.baseThicknessM,
        toeLength = geometry.toeLengthM, heelLength = geometry.heelLengthM,
        soilDensity = 18.0, frictionAngle = phiDeg, surchargeLoad = 10.0,
        waterTableDepth = geometry.waterTableDepthM, fcu = 30.0, fy = 400.0, isCohesiveBackfill = false
    )

    private fun engines(): List<Pair<String, (RetainingWallInput) -> RetainingWallResult>> = listOf(
        "ECP" to { i: RetainingWallInput -> ECPRetainingWall().designRetainingWall(i) },
        "ACI" to { i: RetainingWallInput -> ACIRetainingWall().designRetainingWall(i) },
        "SBC" to { i: RetainingWallInput -> SBCRetainingWall().designRetainingWall(i) }
    )

    @Test
    fun theCoefficientIsNotFlooredAtTheAngleWhereTheDrawingUsedToFloorIt() {
        // The Compose pressure diagram computed its own Ka as max(0.25, Rankine) and printed two decimals of it, so at
        // 40 degrees it stated 0.25 beside a design at 0.217. The engines' own coefficient is asserted here, at the
        // angle where the floor and the truth differ, so the number the diagram now reads is pinned where it matters.
        val r = ECPRetainingWall().designRetainingWall(input(40.0))
        assertEquals(40.0, r.frictionAngleDeg, 1e-12)
        assertEquals(0.2174, r.ka, 1e-4)
        assertTrue("the engine's coefficient at 40 degrees is below the 0.25 the drawing used to floor it at", r.ka < 0.25)
    }

    @Test
    fun everyEngineReturnsTheAngleItWasGiven() {
        listOf(25.0, 30.0, 35.0).forEach { phi ->
            engines().forEach { (name, run) ->
                val r = run(input(phi))
                assertEquals("$name: the entered angle must come back unchanged", phi, r.frictionAngleDeg, 1e-12)
                assertEquals(
                    "$name: and the coefficient it used is the Rankine one for that angle",
                    tan(Math.PI / 4 - Math.toRadians(phi) / 2).let { it * it }, r.ka, 1e-12
                )
            }
        }
    }
}
