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
 * The thrust each engine's checks are computed from, returned with the result.
 *
 * The page printed its active thrust from its own dry formula - 0.5 x ka x gamma x H^2 + ka x q x H - whatever the
 * water table did, while the stability factors beside it came from the engine's effective-stress sum. Today the page
 * passes a dry water table (RetainingWallDerivedGeometry gives H + 1.0), so the two agree and nothing moves; the
 * moment a water level reaches the page they would not, and a page showing a dry thrust beside a wet factor of safety
 * is showing two thrusts for one wall.
 *
 * So the engines return the number they used, and these tests pin it: the dry case equals the formula the page printed
 * before, and a water table above the base raises it by the submerged terms - the soil above the water still pushing
 * on the wedge, the submerged triangle and the water itself.
 */
class RetainingWallActiveThrustTest {

    private val heightM = 4.0
    private val gamma = 18.0
    private val phiDeg = 30.0
    private val surcharge = 10.0
    private val geometry = RetainingWallDerivedGeometry.forHeight(heightM)

    private fun input(waterDepthM: Double) = RetainingWallInput(
        wallHeight = heightM,
        stemBaseThickness = geometry.stemBaseThicknessM, stemTopThickness = geometry.stemTopThicknessM,
        baseWidth = geometry.baseWidthM, baseThickness = geometry.baseThicknessM,
        toeLength = geometry.toeLengthM, heelLength = geometry.heelLengthM,
        soilDensity = gamma, frictionAngle = phiDeg, surchargeLoad = surcharge,
        waterTableDepth = waterDepthM, fcu = 30.0, fy = 400.0, isCohesiveBackfill = false
    )

    private val ka = tan(Math.PI / 4 - Math.toRadians(phiDeg) / 2).let { it * it }

    /** The dry Rankine resultant the page printed before this change: what the thrust must still be with no water. */
    private fun dryThrust() = 0.5 * ka * gamma * heightM * heightM + ka * surcharge * heightM

    /** The effective-stress sum: soil above the water, the submerged triangle, the water, and the surcharge. */
    private fun effectiveThrust(waterDepthM: Double): Double {
        val hSoil = minOf(waterDepthM, heightM)
        val hWater = maxOf(0.0, heightM - hSoil)
        return 0.5 * ka * gamma * hSoil * hSoil +
            ka * gamma * hSoil * hWater +
            0.5 * ka * (gamma - 9.81) * hWater * hWater +
            0.5 * 9.81 * hWater * hWater +
            ka * surcharge * heightM
    }

    private fun engines(): List<Pair<String, (RetainingWallInput) -> RetainingWallResult>> = listOf(
        "ECP" to { i: RetainingWallInput -> ECPRetainingWall().designRetainingWall(i) },
        "ACI" to { i: RetainingWallInput -> ACIRetainingWall().designRetainingWall(i) },
        "SBC" to { i: RetainingWallInput -> SBCRetainingWall().designRetainingWall(i) }
    )

    @Test
    fun withNoWaterTheThrustIsTheFormulaThePagePrinted() {
        // Water below the base: the dry case the page runs today, which must not move.
        engines().forEach { (name, run) ->
            val r = run(input(heightM + 1.0))
            assertEquals(
                "$name: the dry thrust must be the formula the page printed before",
                dryThrust(), r.activeThrustKnPerM, 1e-9
            )
        }
    }

    @Test
    fun aWaterTableAboveTheBaseRaisesTheThrustToTheEffectiveStressSum() {
        engines().forEach { (name, run) ->
            val r = run(input(2.0))
            assertEquals(
                "$name: the thrust must be the engine's effective-stress sum",
                effectiveThrust(2.0), r.activeThrustKnPerM, 1e-9
            )
            assertTrue(
                "$name: water above the base must raise the thrust above the dry one (${r.activeThrustKnPerM} vs ${dryThrust()})",
                r.activeThrustKnPerM > dryThrust() + 1.0
            )
        }
    }

    @Test
    fun theThrustRisesAsTheWaterRisesAndTheSlidingFactorFallsWithIt() {
        engines().forEach { (name, run) ->
            val depths = listOf(heightM + 1.0, 2.0, 1.0)
            val thrusts = depths.map { run(input(it)).activeThrustKnPerM }
            val slides = depths.map { run(input(it)).slidingFS }
            assertTrue("$name: thrust must rise as the water rises: $thrusts", thrusts.zipWithNext().all { (a, b) -> b > a })
            // The water is doing real work: the wall that slides at 0.991 dry slides less with water in it.
            assertTrue("$name: sliding must fall as the water rises: $slides", slides.zipWithNext().all { (a, b) -> b < a })
            depths.forEachIndexed { i, d ->
                assertEquals("$name: thrust at ${d} m", effectiveThrust(d), thrusts[i], 1e-9)
            }
        }
    }
}
