package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Test

/**
 * ECP 203-2025 minimum flexural steel, worked out by hand:
 *  - Eq 4-9, printed p.4-10: mu_min = max(0.225 sqrt(fcu)/fy, 1.1/fy) with the clause's floors;
 *  - 6-2-1-3-2 item 1, printed p.6-6 (slabs and stairs): max(0.6/fy, floor).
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
    fun `slab ratio 6-2-1-3-2`() {
        assertEquals(0.0015, EcpMinSteel.ratioSlab(30.0, 420.0), 1e-12)
        assertEquals(0.0025, EcpMinSteel.ratioSlab(25.0, 240.0), 1e-12)
    }

    @Test
    fun `areas on the code areas`() {
        // 300 x 500 beam, h 550: Eq 4-9 on b x d 0.002934228 x 150 000 = 440.13 mm2; floor 0.0015 x 300 x 550 = 247.5 mm2 is smaller, so the number is unchanged
        assertEquals(440.134, EcpMinSteel.beamArea(30.0, 420.0, 300.0, 500.0, 550.0), 0.01)
        // 1000 x 200 slab on b x h: 0.0015 x 200 000 = 300.0 mm2/m
        assertEquals(300.0, EcpMinSteel.slabArea(30.0, 420.0, 1000.0, 200.0), 1e-9)
    }

    @Test
    fun `doubly reinforced beam minimum on b x d`() {
        // The engine's former As_min, max(0.26 sqrt(fcu)/fy, 0.0013) b d, against Eq 4-9 on the same section.
        // fcu 30, fy 420, b 250, d 440:
        //   Eq 4-9:  0.002934228 x 250 x 440 = 322.77 mm2
        //   former:  0.26 x 5.477226 / 420 = 0.003390664 x 250 x 440 = 372.97 mm2
        assertEquals(322.765, EcpMinSteel.beamArea(30.0, 420.0, 250.0, 440.0, 500.0), 0.01)
        assertEquals(372.973, max(0.26 * sqrt(30.0) / 420.0, 0.0013) * 250.0 * 440.0, 0.01)
    }

    @Test
    fun `beam engines delegate to the same rule`() {
        assertEquals(EcpMinSteel.ratioEq49(30.0, 420.0), ECPBeam.muMinEq49(30.0, 420.0), 1e-12)
        assertEquals(EcpMinSteel.floorRatio(30.0, 420.0), ECPBeam.muMinFloor(30.0, 420.0), 1e-12)
    }

    @Test
    fun `floor is taken on the gross section b x h where it governs`() {
        // fy 700, fcu 40 (a pair Table 2-13 allows), b 250, d 520, h 600.
        // Eq 4-9: 0.225 x 6.324555 / 700 = 0.0020329 -> x 250 x 520 = 264.28 mm2.
        // Floor 0.18% on Ac = b x h: 0.0018 x 250 x 600 = 270.0 mm2, which now governs.
        // Old rule (everything on b x d): max(0.0020329, 0.0018) x 130 000 = 264.28 mm2.
        assertEquals(270.0, EcpMinSteel.beamArea(40.0, 700.0, 250.0, 520.0, 600.0), 1e-9)
        assertEquals(264.276, EcpMinSteel.ratioEq49(40.0, 700.0) * 250.0 * 520.0, 0.01)
    }

    @Test
    fun `beam relief branch lands on the floor of the gross section`() {
        // 250 x 600, d 520, fcu 40, fy 700, Mu 10 kN.m: the calculated steel is about 33 mm2, far below the minimum,
        // so 1.3 x calculated (about 43 mm2) is under the floor and the floor is provided.
        // Old: floor 0.0018 on b x d = 0.0018 x 250 x 520 = 234.0 mm2. New: on Ac = b x h = 0.0018 x 250 x 600 = 270.0 mm2.
        val r = ECPBeam().calculateFlexureReinforcement(
            fcu = 40.0, fy = 700.0, width = 250.0, effectiveDepth = 520.0, totalDepth = 600.0,
            designMoment = 10.0, loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE
        )
        assertEquals(270.0, r.astRequired, 1e-6)
    }
}
