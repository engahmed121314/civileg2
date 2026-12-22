package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A wall that forms no flexural capacity at the steel provided has no Mu/phiMn, and the page must not print one.
 *
 * The engines fall back to 2.0 when phiMn <= 0, which printed "Mu/phiMn = 2.00" in a calculation step and, on the ACI
 * page, a "Flexure (Mu/phiMn)" row of 2.0 against a limit of 1.0. A section with no capacity is not 200% utilised: it
 * is a check that could not be formed, and the page already has the place to say so - a named gap in `unassessed`,
 * which keeps the verdict short of safe.
 *
 * The case is a wall under net tension with a moment far past its capacity, which is where the engine's own steel
 * iteration bottoms out on the four-bar default and the capacity goes negative. The sweep asserts on the case that
 * actually forms no capacity and fails loudly if none does, so it cannot quietly prove nothing.
 */
class ShearWallRatioNotFormedTest {

    private fun aci(length: Double, thickness: Double, pu: Double, mu: Double) = ACIShearWall().designWall(
        ShearWallInput(
            wallLength = length,
            wallThickness = thickness,
            wallHeight = 3000.0,
            numberOfStories = 5,
            axialLoad = pu,
            shearForce = 200.0,
            bendingMoment = mu,
            fcu = 30.0,
            fy = 420.0,
            fyv = 280.0,
            clearCover = 40.0
        )
    )

    private fun sbc(length: Double, thickness: Double, pu: Double, mu: Double) = SBCShearWall().designWall(
        ShearWallInput(
            wallLength = length,
            wallThickness = thickness,
            wallHeight = 3000.0,
            numberOfStories = 5,
            axialLoad = pu,
            shearForce = 200.0,
            bendingMoment = mu,
            fcu = 30.0,
            fy = 420.0,
            fyv = 280.0,
            clearCover = 40.0
        )
    )

    private val cases = listOf(
        Triple(2000.0, 150.0, -5000.0) to listOf(10000.0, 30000.0, 50000.0),
        Triple(3000.0, 200.0, -10000.0) to listOf(30000.0, 50000.0)
    )

    @Test
    fun theAciPagePrintsNoFlexureRatioWhenNoneWasFormed() {
        val notFormed = cases.flatMap { (geom, moments) ->
            moments.map { mu -> aci(geom.first, geom.second, geom.third, mu) }
        }.firstOrNull { it.momentCapacity <= 0.0 }
        assertNotNull(
            "no case in the sweep formed no flexural capacity, so this test proved nothing",
            notFormed
        )
        val r = notFormed!!
        assertTrue(
            "no Flexure (Mu/phiMn) row may be printed for a ratio that does not exist",
            r.safetyChecks.none { it.name.startsWith("Flexure") }
        )
        assertTrue(
            "the gap is named where the page prints its gaps",
            r.unassessed.any { it.contains("Mu/phiMn has no value") }
        )
        assertFalse(
            "no calculation step prints a fabricated 2.00",
            r.calculationSteps.any { it.result.contains("= 2.00") }
        )
    }

    @Test
    fun theSbcPagePrintsNoFlexureRatioWhenNoneWasFormed() {
        val notFormed = cases.flatMap { (geom, moments) ->
            moments.map { mu -> sbc(geom.first, geom.second, geom.third, mu) }
        }.firstOrNull { it.momentCapacity <= 0.0 }
        assertNotNull(
            "no case in the sweep formed no flexural capacity, so this test proved nothing",
            notFormed
        )
        val r = notFormed!!
        assertFalse(
            "no calculation step prints a fabricated 2.00",
            r.calculationSteps.any { it.result.contains("= 2.00") }
        )
        // When the shared flexure could not run at all the engine reports no flexure step and names the reason in
        // unassessed; when it did run, its step must say why there is no ratio.
        val flexStep = r.calculationSteps.firstOrNull { it.title == "Flexural capacity" }
        assertTrue(
            "a flexure step, when one is reported, says why there is no ratio: ${flexStep?.result}",
            flexStep == null || flexStep.result.contains("no Mu/phiMn")
        )
    }

    @Test
    fun aWallWithCapacityKeepsItsRatio() {
        val r = aci(4000.0, 300.0, 5000.0, 3000.0)
        assertTrue("this wall has a flexural capacity", r.momentCapacity > 0.0)
        val row = r.safetyChecks.firstOrNull { it.name.startsWith("Flexure") }
        assertNotNull("and it keeps its flexure row", row)
        assertTrue("with a real ratio", row != null && row.value != 2.0)
    }
}
