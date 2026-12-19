package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rectangular base carries the wall's fixed-end moment at the junction, the same model the circular base uses.
 *
 * A base bearing on soil is carried by the soil: the water and the slab's own weight go into the ground under them, so
 * the slab has no span moment from the water. The base used to take the greater of the junction moment and a suspended
 * floor's span moment (alpha*wf*Ls^2/8 - M_support), and on a tank with a short span above about 4.6 m the span term
 * governed - a floor moment on a slab that is not spanning.
 *
 * The 12 x 6 m case below is where the two models disagree: a 6 m short span gives a floor-span moment of 129.9 kN.m/m
 * against the wall's 53.6.
 */
class TankRectangularBaseModelTest {

    private val lMm = 12000.0
    private val bMm = 6000.0
    private val heightMm = 3500.0
    private val waterDepthMm = 3200.0

    private fun design() = ECPTank().calculateTank(lMm, bMm, heightMm, waterDepthMm, 30.0, 400.0, TankType.RECTANGULAR_GROUND)

    private fun junction() = 9.81 * 3.2 * 3.2 * 3.2 / 6.0

    @Test
    fun rectangularBaseCarriesTheWallsJunctionMoment() {
        val r = design()
        assertEquals(junction(), r.maxMomentWall, 1e-6)
        assertEquals("the base carries the wall's junction moment", r.maxMomentWall, r.maxMomentBase, 1e-6)
    }

    @Test
    fun rectangularBaseNoLongerDesignsForTheFloorSpanMoment() {
        val r = design()
        // alpha = 1 at long/short = 2; wf is the water head plus the slab's own weight at the designed thickness.
        val wf = r.baseThickness / 1000.0 * 25.0 + 9.81 * 3.2
        val floorSpan = wf * 6.0 * 6.0 / 8.0 - junction()
        assertTrue("the rejected floor-span moment was $floorSpan", floorSpan > junction() * 2.0)
        assertEquals(junction(), r.maxMomentBase, 1e-6)
    }

    @Test
    fun squareTankIsUnchanged() {
        // On the square 50 m3 case the junction moment already governed, so this case moves no steel: it is here so a
        // future reader can see that the change was confined to the cases where the span term won.
        val r = ECPTank().calculateTank(3952.8, 3952.8, 3500.0, 3200.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND)
        assertEquals(junction(), r.maxMomentBase, 1e-6)
    }
}
