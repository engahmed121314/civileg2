package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which of the two rules set the shear wall's bars, on the SBC and the ACI lane.
 *
 * The page prints the bars and then a sentence saying what they are: the code's minimum with the app choosing the
 * bar and the spacing, or an area sized from the demand. It reads that sentence from
 * [com.civileg.app.domain.ShearWallResult.verticalBarsSizedFromDemand] and
 * [com.civileg.app.domain.ShearWallResult.horizontalBarsSizedFromDemand], and a null in either field prints
 * nothing at all. The ECP engine states both; the SBC engine left both null, and the ACI engine builds its result
 * from the SBC functions, so both of those lanes printed no basis for their steel at all.
 *
 * The numbers here are the engine's own layouts, not a code check: the vertical layout meets the Table 11.6.1 row
 * when the ordinary-wall shear threshold applies, otherwise the 0.0025 minimum in 11.6.2 a, and then carries Mu at
 * Pu. The horizontal layout uses the code minimum applicable to its shear branch. A vertical flag of false means
 * the smallest layout the floor allows already carried the moment; a horizontal false flag means demand asked for
 * less than the applicable floor.
 */
class ShearWallBarBasisTest {

    private fun wall(
        wallLength: Double = 4000.0,
        wallThickness: Double = 300.0,
        axialLoad: Double = 5000.0,
        shearForce: Double = 800.0,
        bendingMoment: Double = 3000.0
    ) = ShearWallInput(
        wallLength = wallLength,
        wallThickness = wallThickness,
        axialLoad = axialLoad,
        shearForce = shearForce,
        bendingMoment = bendingMoment
    )

    // ── vertical: the smallest layout the 0.0025 floor allows ────────────────────────────────

    @Test
    fun sbc_verticalBarsAreTheMinimumLayoutWhenThatLayoutCarriesTheMoment() {
        // 2000 x 200 mm wall, Pu = 500 kN, Mu = 700 kN.m. Vu = 100 kN does not exceed 0.5 phi Vc, so Table
        // 11.6.1's row governs instead of the 0.0025 of 11.6.2 a: rho_l = 0.0012 for bars 16 mm or smaller at
        // fy >= 420, i.e. 960 mm2 on this wall. The smallest layout the engine builds over it is 12 bars of
        // 10 mm = 12 x 78.54 = 942.48 mm2, which carries Mu = 700 kN.m, so no larger layout is selected.
        val result = SBCShearWall().designWall(
            wall(wallLength = 2000.0, wallThickness = 200.0, axialLoad = 500.0, shearForce = 100.0, bendingMoment = 700.0)
        )
        val flexure = result.safetyChecks.first { it.name.startsWith("Flexure") }
        assertTrue("the minimum layout carries Mu = 700 kN.m", flexure.isSafe)
        assertEquals(942.48, result.verticalReinforcement.providedArea, 1.0)
        assertEquals("the bars are the code minimum, not an area sized from a demand",
            false, result.verticalBarsSizedFromDemand)
    }

    @Test
    fun sbc_verticalBarsAreSizedFromDemandWhenTheMomentNeedsMoreThanTheMinimumLayout() {
        // The same wall with Mu = 1000 kN.m: the 1257 mm2 layout carries only 870 kN.m, so a larger
        // layout is selected (1728 mm2, phi Mn = 1007 kN.m).
        val result = SBCShearWall().designWall(
            wall(wallLength = 2000.0, wallThickness = 200.0, axialLoad = 500.0, shearForce = 100.0, bendingMoment = 1000.0)
        )
        val flexure = result.safetyChecks.first { it.name.startsWith("Flexure") }
        assertTrue("the larger layout carries Mu = 1000 kN.m", flexure.isSafe)
        assertEquals(1728.0, result.verticalReinforcement.providedArea, 1.0)
        assertEquals("the moment, not the floor, set these bars", true, result.verticalBarsSizedFromDemand)
    }

    // ── horizontal: the shear demand against the 0.0025 floor ────────────────────────────────

    @Test
    fun sbc_horizontalBarsAreTheFloorWhenTheShearDemandAsksForLess() {
        // 4000 x 300 mm wall, Pu = 5000 kN, Vu = 1100 kN: the demand asks for less than the floor, so the
        // required area is the floor itself, 0.0025 x 300 x 1000 = 750 mm2/m.
        val result = SBCShearWall().designWall(wall(shearForce = 1100.0))
        assertEquals(750.0, result.horizontalReinforcement.requiredArea, 1e-6)
        assertEquals("a demand below the floor does not size the bars", false, result.horizontalBarsSizedFromDemand)
    }

    @Test
    fun sbc_horizontalBarsAreSizedFromDemandWhenTheShearAsksForMoreThanTheFloor() {
        // The same wall at Vu = 1200 kN: the demand needs 882.6 mm2/m, above the 750 floor.
        val result = SBCShearWall().designWall(wall(shearForce = 1200.0))
        assertEquals(882.6, result.horizontalReinforcement.requiredArea, 1.0)
        assertTrue("the required area is above the floor", result.horizontalReinforcement.requiredArea > 750.0)
        assertEquals("the shear demand set these bars", true, result.horizontalBarsSizedFromDemand)
    }

    // ── the ACI lane reads the same two functions and must state the same basis ──────────────

    @Test
    fun aci_statesBothBasesInsteadOfPrintingNothing() {
        val minimum = ACIShearWall().designWall(
            wall(wallLength = 2000.0, wallThickness = 200.0, axialLoad = 500.0, shearForce = 100.0, bendingMoment = 700.0)
        )
        assertNotNull("the page can state the vertical basis", minimum.verticalBarsSizedFromDemand)
        assertNotNull("the page can state the horizontal basis", minimum.horizontalBarsSizedFromDemand)
        assertEquals(false, minimum.verticalBarsSizedFromDemand)

        val demand = ACIShearWall().designWall(
            wall(wallLength = 2000.0, wallThickness = 200.0, axialLoad = 500.0, shearForce = 100.0, bendingMoment = 1000.0)
        )
        assertEquals("the moment set the vertical bars on the ACI lane too",
            true, demand.verticalBarsSizedFromDemand)

        val shear = ACIShearWall().designWall(wall(shearForce = 1200.0))
        assertEquals("the shear set the horizontal bars on the ACI lane too",
            true, shear.horizontalBarsSizedFromDemand)
        // The ACI lane has no flexure row to pass: its flexure is a named gap, so the basis sentence is the only claim
        // this page makes about the bars it chose.
        assertTrue("the ACI lane prints no flexure row: ${shear.safetyChecks.map { it.name }}",
            shear.safetyChecks.none { it.name.startsWith("Flexure") })
        assertTrue("and names the gap instead", shear.unassessed.any { it.startsWith("Flexure (ACI 318)") })
    }
}
