package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult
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

    // The grid the page is swept over. The narrow set of five this test used before never reached the state it was
    // written for: on all five the engines form a positive phiMn, so the assertion could not fail for the right
    // reason. The grid is deliberately wide enough to reach the branch - and the failure message prints the whole
    // table, so a run that still finds nothing says so with its evidence attached.
    private val lengths = listOf(1000.0, 2000.0, 3000.0, 4000.0)
    private val thicknesses = listOf(150.0, 200.0, 250.0, 300.0)
    private val axials = listOf(500.0, 0.0, -1000.0, -3000.0, -5000.0, -8000.0, -12000.0)
    private val moments = listOf(10000.0, 30000.0, 50000.0, 100000.0)

    private fun grid(): List<ShearWallInput> = lengths.flatMap { lw ->
        thicknesses.flatMap { bw ->
            axials.flatMap { pu ->
                moments.map { mu -> input(lw, bw, pu, mu) }
            }
        }
    }

    private fun noFlexureRow(r: com.civileg.app.domain.ShearWallResult) =
        r.safetyChecks.none { it.name.startsWith("Flexure") }

    @Test
    fun theAciPagePrintsNoFlexureRatioWhenNoneWasFormed() {
        val first = grid().firstOrNull { noFlexureRow(aci(it.wallLength, it.wallThickness, it.axialLoad, it.bendingMoment)) }
        assertNotNull(
            "no input in the grid left the ACI page without a Flexure row, so this test proved nothing",
            first
        )
        val r = aci(first!!.wallLength, first.wallThickness, first.axialLoad, first.bendingMoment)
        assertTrue(
            "no Flexure (Mu/phiMn) row may be printed for a ratio that does not exist",
            noFlexureRow(r)
        )
        assertTrue(
            "the gap must be named somewhere the page prints: ${r.unassessed}",
            r.unassessed.any { it.contains("Mu/phiMn") }
        )
    }

    @Test
    fun theSbcPagePrintsNoFlexureRatioWhenNoneWasFormed() {
        val first = grid().firstOrNull { noFlexureRow(sbc(it.wallLength, it.wallThickness, it.axialLoad, it.bendingMoment)) }
        assertNotNull(
            "no input in the grid left the SBC page without a Flexure row, so this test proved nothing",
            first
        )
        val r = sbc(first!!.wallLength, first.wallThickness, first.axialLoad, first.bendingMoment)
        assertTrue("no Flexure (Mu/phiMn) row may be printed for a ratio that does not exist", noFlexureRow(r))
        assertTrue(
            "the gap must be named somewhere the page prints: ${r.unassessed}",
            r.unassessed.any { it.contains("Mu/phiMn") }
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
