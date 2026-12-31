package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The neutral axis depth both shear wall engines design from, pinned against the section equilibrium by hand.
 *
 * The engines solve, for a rectangular wall of width bw and effective depth d = 0.8 lw with the compression block
 * a = beta1 c at a/2 from the compression face, tension steel T at d and the factored axial load Pu at the centroid:
 *     C = block force,  C = T + Pu,
 *     Mu / phi = C (lw/2 - a/2) + T (d - lw/2)
 * which collects to the quadratic in a
 *     C (d - a/2) = Mu / phi + Pu (d - lw/2),  C = 0.85 fc bw a
 * and then c = a / beta1. Where the block implies compression steel (T < 0) the section is in compression over its
 * whole depth and the block carries Pu alone: a = Pu / (0.85 fc bw).
 *
 * Wall 4000 x 300, fcu 30, fy 420 in every case.
 *
 * 1. SBC, Mu 10000 kN.m, Pu 500 kN. fcDesign = 0.85 x 0.8 x 30 = 20.4, k = fcDesign x bw = 6120, d = 3200.
 *    rhs = 10.0e9 + 5.0e5 x 1200 = 1.06e10; a = 3200 - sqrt(3200^2 - 2 x 1.06e10 / 6120) = 596.93 mm.
 *    C = 6120 x 596.93 = 3653.2 kN, T = C - Pu = 3153.2 kN, c = 596.93 / 0.85 = 702.28 mm.
 *    Check the moment about the centroid: 3653.2 x (2000 - 298.47) + 3153.2 x 1200 = 10.00e6 kN.mm = 10000 kN.m.
 *    Boundary element = max(c - 400, c/2) = 351.14 mm.
 * 2. SBC, Mu 2000 kN.m, Pu 5000 kN: the quadratic's block gives T < 0, so the block carries Pu alone,
 *    a = 5.0e6 / 6120 = 816.99 mm, c = 961.17 mm. C = 5000 kN = Pu, T = 0, which is the equilibrium of a section in
 *    compression over its whole depth. Zone = max(961.17 - 400, 961.17/2) = 561.17 mm.
 * 3. ACI, Mu 10000 kN.m, Pu 500 kN. fc = 24, k = 0.85 x 24 x 300 = 6120, phi 0.9, d = 3200.
 *    rhs = 10.0e9 / 0.9 + 5.0e5 x 1200 = 1.1711e10; a = 3200 - sqrt(3200^2 - 2 x 1.1711e10 / 6120) = 667.64 mm.
 *    C = 4086.0 kN, T = 3586.0 kN, c = 785.46 mm. Moment about the centroid:
 *    4086.0 x (2000 - 333.82) + 3586.0 x 1200 = 11.111e6 kN.mm = Mu / 0.9. Zone = max(c, lw/6) = 785.46 mm under the
 *    ACI boundary formula still on master, so the 1% minimum is 2356.38 mm2.
 */
class ShearWallNeutralAxisEquilibriumTest {

    private fun input(mu: Double, pu: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = pu,
        shearForce = 600.0,
        bendingMoment = mu,
        fcu = 30.0,
        fy = 420.0,
        fyv = 250.0,
        clearCover = 25.0
    )

    @Test
    fun `SBC flexure equilibrium gives c = 702_3 mm and a 351 mm zone`() {
        val design = SBCShearWall().designBoundaryElements(input(10000.0, 500.0))
        assertEquals(BoundaryElementType.SPECIAL, design.type)
        assertEquals("max(702.28 - 400, 702.28/2)", 351.14, design.lengthMm, 0.5)
    }

    @Test
    fun `SBC compression-only branch still carries the axial load alone, c = 961_2 mm`() {
        val design = SBCShearWall().designBoundaryElements(input(2000.0, 5000.0))
        assertEquals("max(961.17 - 400, 961.17/2)", 561.17, design.lengthMm, 0.5)
    }

    @Test
    fun `the ACI boundary element is not sized from a length nobody sourced`() {
        // This case used to read the required area back out of the length the engine invented, max(c, Lw/6), and so
        // pinned the fabricated number instead of the equilibrium. The element is now reported as not assessed until
        // the engineer enters the zone length (see ACIShearWallBoundaryElementNotAssessedTest), so what is asserted
        // here is that no area is claimed without one.
        val (type, be) = ACIShearWall().designBoundaryElements(input(10000.0, 500.0))
        assertNull("no element steel without an entered zone", be)
        assertNotNull("the type is still decided", type)
    }
}
