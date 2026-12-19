package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank base carries the moment its own wall delivers to it at the junction.
 *
 * A base bearing on soil is carried by the soil: the water and the slab's own weight go into the ground under them, so
 * the slab has no span moment from the water. What the structure puts into it is the wall's fixed-end moment at the
 * junction, and that is the moment the wall itself is designed for - gamma_w*h^3/15 for the circular shell,
 * gamma_w*h^3/6 for the rectangular cantilever strip.
 *
 * The circular base used to be designed as a cantilever to the centre (p*R^2/2), a water-pressure span moment on a slab
 * that is not spanning. On the 50 m3 case below that was 73.5 kN.m/m against the wall's 21.4.
 */
class TankBaseModelTest {

    // The 50 m3 case: 3.9528 m clear side, 3.5 m wall, 3.20 m water depth.
    private val sideMm = 3952.8
    private val heightMm = 3500.0
    private val waterDepthMm = 3200.0
    private val fcu = 30.0
    private val fy = 400.0

    private fun design(type: TankType) =
        ECPTank().calculateTank(sideMm, sideMm, heightMm, waterDepthMm, fcu, fy, type)

    private fun circularWallJunctionMoment() = 9.81 * 3.2 * 3.2 * 3.2 / 15.0
    private fun rectangularWallJunctionMoment() = 9.81 * 3.2 * 3.2 * 3.2 / 6.0

    @Test
    fun circularBaseTakesTheCircularWallsJunctionMoment() {
        val r = design(TankType.CIRCULAR_GROUND)
        assertEquals(circularWallJunctionMoment(), r.maxMomentWall, 1e-6)
        assertEquals("the base carries the wall's junction moment", r.maxMomentWall, r.maxMomentBase, 1e-6)
    }

    @Test
    fun rectangularBaseTakesTheRectangularWallsJunctionMoment() {
        // On this square case the wall's moment governs the base (the span term is negative), so the two are equal.
        val r = design(TankType.RECTANGULAR_GROUND)
        assertEquals(rectangularWallJunctionMoment(), r.maxMomentWall, 1e-6)
        assertEquals(rectangularWallJunctionMoment(), r.maxMomentBase, 1e-6)
    }

    @Test
    fun circularBaseIsNotDesignedForTheCantileverToTheCentre() {
        val r = design(TankType.CIRCULAR_GROUND)
        val p = 9.81 * 3.2 + (r.baseThickness / 1000.0) * 25.0
        val radiusM = (sideMm / 1000.0) / 2.0
        val cantilever = p * radiusM * radiusM / 2.0
        assertTrue(
            "the base still designs on the cantilever to the centre: ${r.maxMomentBase} vs $cantilever",
            r.maxMomentBase < cantilever * 0.9
        )
    }

    @Test
    fun circularBaseIsMinimumSteelGovernedOnThisCase() {
        // At the corrected moment the 400 mm circular base is minimum-steel governed (0.225% of b.t, 4-3-2-7 item 1);
        // the cantilever model had just exceeded it at 944 mm2/m. A future change that moves this number is a change to
        // the minimums, not to the model.
        val r = design(TankType.CIRCULAR_GROUND)
        val minArea = 0.00225 * 1000.0 * r.baseThickness // 4-3-2-7 item 1 at t = 400 mm
        assertEquals(minArea, r.baseReinforcement.astRequired, 1.0)
    }
}
