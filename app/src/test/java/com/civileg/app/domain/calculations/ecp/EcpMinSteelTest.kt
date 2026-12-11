package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Test

/**
 * ECP 203-2025 minimum flexural steel, worked out by hand:
 *  - Eq 4-9, printed p.4-10: mu_min = max(0.225 sqrt(fcu)/fy, 1.1/fy), the equation alone;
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
        // 1000 x 200 slab on b x h: 0.0015 x 200 000 = 300.0 mm2/m
        assertEquals(300.0, EcpMinSteel.slabArea(30.0, 420.0, 1000.0, 200.0), 1e-9)
    }

    @Test
    fun `the governing steel is 1_30 times the computed, capped by Eq 4-9`() {
        // 250 x 500, d 440, fcu 25, fy 360. Eq 4-9 area = 0.003125 x 250 x 440 = 343.75;
        // the percentage floor = 0.0015 x 250 x 500 = 187.5.
        // As,required 148.0: 1.30 x 148.0 = 192.4, below the Eq 4-9 area, so 192.4 governs and the floor does not.
        assertEquals(192.4, EcpMinSteel.governingSteel(25.0, 360.0, 250.0, 500.0, 440.0, 148.0), 0.05)
        // As,required 300.0: 1.30 x 300.0 = 390.0 exceeds the Eq 4-9 area, so the Eq 4-9 value caps it at 343.75.
        assertEquals(343.75, EcpMinSteel.governingSteel(25.0, 360.0, 250.0, 500.0, 440.0, 300.0), 0.01)
        // The printed ratio at fcu 30 and fy 420 is the cap that bites there: 0.225 sqrt(30)/420 = 0.293 per cent,
        // and 0.002934228 x 250 x 440 = 322.77 on the same section.
        assertEquals(322.765, EcpMinSteel.governingSteel(30.0, 420.0, 250.0, 500.0, 440.0, 300.0), 0.01)
    }

    @Test
    fun `the Eq 4-9 ratio carries no floor, and the floor never entered it at real grades`() {
        // The folded form this helper used to be, max(equation, floor) in one expression, reconstructed here rather than
        // called, because the helper no longer folds the floor in.
        val fcus = listOf(20.0, 25.0, 30.0, 35.0, 40.0, 45.0, 50.0, 55.0, 60.0)
        val grades = listOf(240.0, 280.0, 300.0, 350.0, 400.0, 420.0, 450.0, 500.0, 550.0, 600.0, 611.0, 700.0)
        for (fcu in fcus) for (fy in grades) {
            val folded = max(EcpMinSteel.ratioEq49(fcu, fy), EcpMinSteel.floorRatio(fcu, fy))
            assertEquals("fcu $fcu fy $fy", folded, EcpMinSteel.ratioEq49(fcu, fy), 1e-12)
        }
        // Where the fold does bite: it needs the equation below the floor, so above
        // fy = max(1.1, 0.225 sqrt(fcu)) / floorRatio, which at fcu 40 on the 0.18 per cent floor is 790.6. At fy 800
        // the equation gives 0.0017788 against the 0.18 per cent floor, so the old form raised the b x d ratio by
        // 0.0000212 that the print does not ask for.
        val pure = EcpMinSteel.ratioEq49(40.0, 800.0)
        assertEquals(0.001778781, pure, 1e-9)
        assertEquals(0.0018, EcpMinSteel.floorRatio(40.0, 800.0), 1e-12)
        assertTrue("the floor is above the equation there", pure < EcpMinSteel.floorRatio(40.0, 800.0))
        assertEquals(0.000021219, max(pure, EcpMinSteel.floorRatio(40.0, 800.0)) - pure, 1e-9)
    }

    @Test
    fun `the percentage floor on Ac governs when it is the larger`() {
        // Mild steel, fy 240 at fcu 25: the floor is 0.25 per cent of 250 x 500 = 312.5, above the 1.30 value of
        // 1.30 x 148.0 = 192.4, so the floor on the gross area is what the section carries.
        assertEquals(312.5, EcpMinSteel.governingSteel(25.0, 240.0, 250.0, 500.0, 440.0, 148.0), 0.01)
    }

    @Test
    fun `the floor can be taken on the area a T section actually has`() {
        // T section: effective flange 1200 wide and 150 thick over a 300 wide web 550 deep, so
        // Ac = 1200 x 150 + 300 x (550 - 150) = 300 000 mm2, where the web alone is 300 x 550 = 165 000.
        // fcu 25, fy 240, d 480: the floor is 0.0025 x 300 000 = 750, against 412.5 on web x h.
        val acArea = 1200.0 * 150.0 + 300.0 * (550.0 - 150.0)
        assertEquals(750.0, EcpMinSteel.governingSteel(25.0, 240.0, 300.0, 550.0, 480.0, 0.0, acArea = acArea), 1e-9)
        val note = EcpMinSteel.governingSteelNote(
            25.0, 240.0, 300.0, 550.0, 480.0, 0.0, acArea = acArea, acLabel = "beff x hf + bw x (h - hf)"
        )
        assertTrue("the note names the area the percentage was taken on", note.contains("beff x hf + bw x (h - hf)"))
        assertTrue("and its size", note.contains("300000"))
    }

    @Test
    fun `the note names the term that governed, with its numbers`() {
        val thirty = EcpMinSteel.governingSteelNote(25.0, 360.0, 250.0, 500.0, 440.0, 148.0)
        assertTrue(thirty, thirty.contains("192") && thirty.contains("1.30") && thirty.contains("Eq 4-9"))
        val floor = EcpMinSteel.governingSteelNote(25.0, 240.0, 250.0, 500.0, 440.0, 148.0)
        assertTrue(floor, floor.contains("percentage floor") && floor.contains("313"))
    }

    @Test
    fun `the Eq 4-9 area is one term of the rule, and the former coefficient was larger`() {
        // The engines' former minimum, max(0.26 sqrt(fcu)/fy, 0.0013) b d, against the Eq 4-9 area on the same
        // section, fcu 30, fy 420, b 250, d 440:
        //   Eq 4-9 area: 0.002934228 x 250 x 440 = 322.77 mm2
        //   former:      0.26 x 5.477226 / 420 = 0.003390664 x 250 x 440 = 372.97 mm2
        assertEquals(322.765, EcpMinSteel.beamArea(30.0, 420.0, 250.0, 440.0), 0.01)
        assertEquals(372.973, max(0.26 * sqrt(30.0) / 420.0, 0.0013) * 250.0 * 440.0, 0.01)
    }

    @Test
    fun `beam engines delegate to the same rule`() {
        assertEquals(EcpMinSteel.ratioEq49(30.0, 420.0), ECPBeam.muMinEq49(30.0, 420.0), 1e-12)
        assertEquals(EcpMinSteel.floorRatio(30.0, 420.0), ECPBeam.muMinFloor(30.0, 420.0), 1e-12)
    }
}
