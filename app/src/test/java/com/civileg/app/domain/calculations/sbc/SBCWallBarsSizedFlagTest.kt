package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.aci.ACIShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the bars were sized from the demand is a fact on the result, not a reading of whether some check ran.
 * The ECP engine states it; this holds the ACI and SBC engines to the same statement, on the same wall, so the three
 * pages cannot disagree about the same bars.
 *
 * The wall: 4000 x 300, 3 m storey, Mu 3000 kN.m, Pu 2000 kN - a demand the minimum ratio covers, so both flags are
 * false. At Mu 60000 kN.m the vertical steel is sized from the moment, so the vertical flag turns true while the
 * horizontal one stays false unless the shear demand sets it.
 */
class SBCWallBarsSizedFlagTest {

    private fun wall(mu: Double, vu: Double = 800.0) = ShearWallInput(
        wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 1, axialLoad = 2000.0, shearForce = vu, bendingMoment = mu,
        fcu = 30.0, fy = 400.0, fyv = 400.0
    )

    @Test
    fun `both engines state the flags instead of leaving them null`() {
        listOf(ACIShearWall(), SBCShearWall()).forEach { engine ->
            val r = engine.designWall(wall(3000.0))
            assertTrue("${engine::class.simpleName} leaves verticalBarsSizedFromDemand null",
                r.verticalBarsSizedFromDemand != null)
            assertTrue("${engine::class.simpleName} leaves horizontalBarsSizedFromDemand null",
                r.horizontalBarsSizedFromDemand != null)
        }
    }

    @Test
    fun `a minimum-ratio wall says its bars were not sized from the demand`() {
        listOf(ACIShearWall(), SBCShearWall()).forEach { engine ->
            val r = engine.designWall(wall(3000.0))
            assertEquals("${engine::class.simpleName} claims a demand-sized vertical layout at the minimum",
                false, r.verticalBarsSizedFromDemand)
        }
    }

    @Test
    fun `a wall whose moment sizes the vertical steel says so`() {
        listOf(ACIShearWall(), SBCShearWall()).forEach { engine ->
            val r = engine.designWall(wall(60000.0))
            assertEquals("${engine::class.simpleName} does not report the demand-sized vertical steel",
                true, r.verticalBarsSizedFromDemand)
        }
    }
}
