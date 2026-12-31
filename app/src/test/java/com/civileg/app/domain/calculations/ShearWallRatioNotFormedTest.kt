package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A ratio is printed only where the section it belongs to was formed, and a page with no flexural model prints none.
 *
 * The engines fell back to 2.0 when phiMn <= 0, which printed "Mu/phiMn = 2.00" in a calculation step and a
 * "Flexure (Mu/phiMn)" row of 2.0 against a limit of 1.0 on the page. A section with no capacity is not 200% utilised:
 * it is a check that could not be formed.
 *
 * The ACI page has since gone further than dropping the row on a zero: it has no ACI wall flexural model at all, so
 * its flexure row is gone for every wall, its moment capacity is not reported, and the gap is named in `unassessed`.
 * The SBC page does have the model, and there the row is still printed with a real ratio when the section forms one.
 * Both halves are pinned here, because the failure this file was written for is a page printing a ratio for a check it
 * did not do.
 */
class ShearWallRatioNotFormedTest {

    private fun input(length: Double, thickness: Double, pu: Double, mu: Double) = ShearWallInput(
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

    private fun aci(length: Double, thickness: Double, pu: Double, mu: Double) =
        ACIShearWall().designWall(input(length, thickness, pu, mu))

    @Test
    fun theAciPagePrintsNoFlexureRatioAndNoCapacity() {
        val r = aci(4000.0, 300.0, 5000.0, 3000.0)
        assertTrue("no ACI wall flexural capacity is reported", r.momentCapacity.isNaN())
        assertNull("and no flexure row is printed", r.safetyChecks.firstOrNull { it.name.startsWith("Flexure") })
        assertTrue("the gap is named instead: ${r.unassessed}", r.unassessed.any { it.startsWith("Flexure (ACI 318)") })
    }

    @Test
    fun theSbcPageKeepsItsRatioWhereTheSectionFormsOne() {
        val r = SBCShearWall().designWall(input(4000.0, 300.0, 5000.0, 3000.0))
        assertTrue("the SBC page has the model, so it has a capacity", r.momentCapacity > 0.0)
        val row = r.safetyChecks.firstOrNull { it.name.startsWith("Flexure") }
        assertNotNull("and it keeps its flexure row", row)
        assertTrue("with a real ratio", row != null && row.value != 2.0)
    }
}
