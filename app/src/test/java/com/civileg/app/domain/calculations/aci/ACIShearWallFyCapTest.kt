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
        numberOfStories = 10,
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

    private fun coupledInput(fy: Double) = ShearWallInput(
        numberOfStories = 10,
        wallType = WallType.COUPLED,
        wallLength = 4000.0,
        wallThickness = 300.0,
        axialLoad = 5000.0,
        shearForce = 3000.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = fy,
        fyv = 400.0,
        couplingBeamLength = 2000.0,
        couplingBeamHeight = 800.0,
        couplingBeamClearSpan = 2000.0
    )

    @Test
    fun wallWebSteel_creditsNoMoreThan420() {
        val at420 = wall.calculateShearStrength(wallInput(420.0))
        val at500 = wall.calculateShearStrength(wallInput(500.0))

        assertTrue("the steel must actually carry shear for this to mean anything", at420.second > 0.0)
        assertEquals("Vc does not depend on fyv", at420.first, at500.first, 1e-9)
        assertEquals("Vs must not credit yield above the 420 MPa row", at420.second, at500.second, 1e-9)
    }

    @Test
    fun couplingBeamDiagonalBars_creditNoMoreThan420() {
        val at420 = requireNotNull(wall.designCouplingBeam(coupledInput(420.0)))
        val at500 = requireNotNull(wall.designCouplingBeam(coupledInput(500.0)))

        assertTrue("the case must need diagonal bars", at420.diagonalBars > 0)
        assertEquals(at420.diagonalBars, at500.diagonalBars)
        assertEquals(at420.diagonalBarDiameter, at500.diagonalBarDiameter)
        assertEquals(at420.utilizationRatio, at500.utilizationRatio, 1e-9)
    }
}
