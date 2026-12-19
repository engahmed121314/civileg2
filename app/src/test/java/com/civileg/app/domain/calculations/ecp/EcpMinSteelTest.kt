package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Test

/**
 * ECP 203-2025 minimum flexural steel, worked out by hand:
 *  - Eq 4-9, printed p.4-10: mu_min = max(0.225 sqrt(fcu)/fy, 1.1/fy) with the clause's floors;
 *  - 6-2-1-2-3 item 1, printed p.6-6 (slabs and stairs): max(0.6/fy, floor).
 *
 * fcu 30, fy 420: 0.225 x sqrt(30) / 420 = 0.225 x 5.477226 / 420 = 0.002934228; 1.1/420 = 0.002619048;
 *   floor 0.15% -> Eq 4-9 ratio 0.002934228, slab ratio 0.6/420 = 0.001428571 < 0.0015 -> 0.0015.
 * fcu 25, fy 240: 0.225 x 5 / 240 = 0.0046875; 1.1/240 = 0.004583333; floor 0.25% -> 0.0046875;
 *   slab 0.6/240 = 0.0025 = the floor -> 0.0025.
 * fcu 40, fy 420: 0.225 x 6.324555 / 420 = 0.003388155.
 */
class EcpMinSteelTest {

    @Test
    fun `Eq 4-9 ratio`() {
        assertEquals(0.002934228, EcpMinSteel.ratioEq49(30.0, 420.0), 1e-9)
        assertEquals(0.0046875, EcpMinSteel.ratioEq49(25.0, 240.0), 1e-12)
        assertEquals(0.003388155, EcpMinSteel.ratioEq49(40.0, 420.0), 1e-9)
    }

    @Test
    fun `slab ratio 6-2-1-2-3`() {
        assertEquals(0.0015, EcpMinSteel.ratioSlab(30.0, 420.0), 1e-12)
        assertEquals(0.0025, EcpMinSteel.ratioSlab(25.0, 240.0), 1e-12)
    }

    @Test
    fun `areas on the code areas`() {
        // 300 x 500 beam, gross depth 550: Eq 4-9 is 0.002934228 x 150 000 = 440.13 mm2 and the 0.15 per cent floor
        // on Ac is 0.0015 x 165 000 = 247.5, so Eq 4-9 governs and the gross depth does not move this case.
        assertEquals(440.134, EcpMinSteel.beamArea(30.0, 420.0, 300.0, 500.0, 550.0), 0.01)
        // 1000 x 200 slab on b x h: 0.0015 x 200 000 = 300.0 mm2/m
        assertEquals(300.0, EcpMinSteel.slabArea(30.0, 420.0, 1000.0, 200.0), 1e-9)
    }

    @Test
    fun `the beam floor is read on the gross area, not the effective depth`() {
        // 1000 mm wide, 200 mm gross, d 50: Eq 4-9 gives 0.002934228 x 1000 x 50 = 146.7 mm2, and the 0.15 per cent
        // floor on Ac gives 0.0015 x 1000 x 200 = 300.0. The floor governs, so the answer is the gross-area one - the
        // case the b x d form got wrong, where it returned the 146.7.
        assertEquals(300.0, EcpMinSteel.beamArea(30.0, 420.0, 1000.0, 50.0, 200.0), 1e-9)
    }

    @Test
    fun `doubly reinforced beam minimum on b x d`() {
        // The engine's former As_min, max(0.26 sqrt(fcu)/fy, 0.0013) b d, against Eq 4-9 on the same section.
        // fcu 30, fy 420, b 250, d 440:
        //   Eq 4-9:  0.002934228 x 250 x 440 = 322.77 mm2
        //   former:  0.26 x 5.477226 / 420 = 0.003390664 x 250 x 440 = 372.97 mm2
        // Gross depth 490: the floor on Ac is 0.0015 x 250 x 490 = 183.75, below Eq 4-9's 322.77, so it does not govern.
        assertEquals(322.765, EcpMinSteel.beamArea(30.0, 420.0, 250.0, 440.0, 490.0), 0.01)
        assertEquals(372.973, max(0.26 * sqrt(30.0) / 420.0, 0.0013) * 250.0 * 440.0, 0.01)
    }

    @Test
    fun `beam engines delegate to the same rule`() {
        assertEquals(EcpMinSteel.ratioEq49(30.0, 420.0), ECPBeam.muMinEq49(30.0, 420.0), 1e-12)
        assertEquals(EcpMinSteel.floorRatio(30.0, 420.0), ECPBeam.muMinFloor(30.0, 420.0), 1e-12)
    }
}
