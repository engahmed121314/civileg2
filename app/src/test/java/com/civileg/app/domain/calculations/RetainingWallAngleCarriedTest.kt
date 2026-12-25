package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIRetainingWall
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.base.RetainingWallResult
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.app.domain.calculations.sbc.SBCRetainingWall
import org.junit.Assert.assertEquals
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

    @org.junit.Test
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
