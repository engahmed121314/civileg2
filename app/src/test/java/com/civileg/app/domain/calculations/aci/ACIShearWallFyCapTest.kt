package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shear steel in an ACI wall is credited at no more than 420 MPa.
 *
 * SBC 304-CR-18 22.5.3.3 sends the fy and fyt used to calculate Vs to 20.2.2.4, which sends deformed reinforcement to
 * Table 20.2.2.4a; the only deformed-bar row under Shear there is 420 MPa. So raising the entered yield above 420 must
 * not add capacity: the design at fy 500 has to come out the same as the design at 420, and it did not before.
 */
class ACIShearWallFyCapTest {

    private val wall = ACIShearWall()

    private fun wallInput(fyv: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = fyv
    )

    @Test
    fun wallWebSteel_creditsNoMoreThan420() {
        // Asserted on the page, not on a helper: the ACI engine has no shear helper of its own any more, and the
        // row and the bars a user reads are the shared SBC 304 function's. The entered fyv changes nothing the
        // page prints above 420 MPa, which is what the cap means.
        // A special wall no longer carries the wall-shear row: 21.2.4.1's factor turns on the nominal moment strength,
        // and this page reports no flexural capacity to give it, so the shared function states the condition as not
        // assessed instead of printing a row at an assumed 0.75. What the cap still governs is the steel, and that is
        // what the page prints, so the cap is asserted on the bars.
        val at420 = wall.designWall(wallInput(420.0))
        val at500 = wall.designWall(wallInput(500.0))
        assertEquals("the bar diameter the page prints", at420.horizontalReinforcement.diameter,
            at500.horizontalReinforcement.diameter)
        assertEquals("the bar spacing the page prints", at420.horizontalReinforcement.spacing,
            at500.horizontalReinforcement.spacing)
        assertEquals("and the area it prints", at420.horizontalReinforcement.providedArea,
            at500.horizontalReinforcement.providedArea, 1e-9)
        assertTrue("the steel must actually carry shear for this to mean anything",
            at420.horizontalReinforcement.providedArea > 0.0)

        // The ordinary wall keeps the row, so the cap is asserted there on the capacity itself: the same 420 limit
        // with a row that exists, which is the assertion this test was written for.
        val ordinary420 = wall.designWall(wallInput(420.0).copy(wallType = WallType.ORDINARY))
        val ordinary500 = wall.designWall(wallInput(500.0).copy(wallType = WallType.ORDINARY))
        val row420 = ordinary420.safetyChecks.first { it.name.startsWith("Wall shear") }
        val row500 = ordinary500.safetyChecks.first { it.name.startsWith("Wall shear") }
        assertTrue("the steel must actually carry shear for this to mean anything", row420.limit > 0.0)
        assertEquals("phi Vn must not credit yield above the 420 MPa row", row420.limit, row500.limit, 1e-9)
    }
}
