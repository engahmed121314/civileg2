package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 22.5.6.1, printed p.174: Vc = 0.17 (1 + Nu/(14 Ag)) lambda sqrt(f'c) bw d,
 * Nu positive in compression, Ag the gross section area.
 *
 * Hand case: fcu 30 -> f'c = 0.8 x 30 = 24 MPa, sqrt(f'c) = 4.898979; bw 300 mm, d 450 mm.
 *   Vc = 0.17 x 4.898979 x 300 x 450 = 112 431.6 N = 112.432 kN.
 *   Nu = 200 kN with Ag = 300 x 550 = 165 000 mm2:
 *   Nu / (14 Ag) = 200 000 / 2 310 000 = 0.0865801,
 *   Vc = 112.4316 x 1.0865801 = 122.166 kN.
 */
class SBCBeamShearAxialTest {

    @Test
    fun `axial compression boost uses the gross area of 22_5_6_1`() {
        val r = SBCBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 100.0, axialLoad = 200.0,
            loadCombination = LoadCombination.DEAD_LIVE, grossAreaMm2 = 300.0 * 550.0
        )
        assertEquals(122.166, r.concreteShearCapacity, 0.01)
    }

    @Test
    fun `stirrup yield strength is the 420 MPa row for deformed bars`() {
        // 22.5.3.3 sends the limit to 20.2.2.4, and Table 20.2.2.4a has two rows under "Stirrups, ties, hoops".
        // The 550 MPa row says "Not permitted" in its deformed-bar cell: it is the value for welded deformed
        // wire reinforcement (A1064, A1022). A stirrup sized by bar diameter is a deformed bar and sits on the
        // 420 MPa row. fcu 30 -> f'c 24, Vc = 0.17 sqrt(24) x 300 x 450 = 112.432 kN, phi Vc = 84.324 kN at
        // phi 0.75. Vu 200 kN: Vs = (200 - 84.324)/0.75 = 154.235 kN, required = 154235/(420 x 450) x 1000 =
        // 816.06 mm2/m.
        val r = SBCBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 600.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 200.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, grossAreaMm2 = 300.0 * 550.0
        )
        assertEquals(816.06, r.requiredShearReinforcement, 0.5)
        assertTrue("the message must name the 420 MPa row: ${r.warnings}", r.warnings.any { it.contains("420 MPa") })
    }

    @Test
    fun `no axial load gives the plain Vc`() {
        val r = SBCBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 100.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, grossAreaMm2 = 300.0 * 550.0
        )
        assertEquals(112.432, r.concreteShearCapacity, 0.01)
    }
}
