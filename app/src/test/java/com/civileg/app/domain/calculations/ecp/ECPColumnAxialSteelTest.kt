package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 4-2-1-3 item ج: with M <= Pu x e_min the member resists Eq 4-12-a, Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc.
 * fcu 25, fy 400, 300 x 300: Ag = 90000, 0.35 fcu Ag = 787500 N, steel gain per mm2 = 0.67 x 400 - 0.35 x 25 = 259.25 N.
 */
class ECPColumnAxialSteelTest {
    private fun run(b: Double, d: Double, pu: Double, mx: Double = 0.0, my: Double = 0.0) =
        ECPColumn().calculateReinforcement(25.0, 400.0, b, d, pu, mx, my, LoadCombination.DEAD_LIVE, false)

    @Test fun `axial load of 1009 kN is governed by the Eq 3-16 P-M check, above the Eq 4-12-a 856 mm2`() {
        // Eq 4-12-a alone gives (1 009 450 - 787 500) / 259.25 = 856.1 mm2. The design moment Pu x e_min = 20.2 kN.m has
        // e = 20 mm, t = 300, e/t = 0.0667, brace 7/6 - 0.0222 = 1.1444, gamma_c 1.7167, gamma_s 1.3161 (ECP 203-2025 3-2-1-2,
        // Eq 3-16-a/b). The P-M diagram at those factors needs 1035 mm2 (23 steps of 0.05 % Ag, hand port of the diagram), so it governs.
        val r = run(300.0, 300.0, 1009.45)
        assertEquals(1035.0, r.astRequired, 0.5)
        assertTrue(r.isSafe)
    }

    @Test fun `axial load of 1209 kN needs 1890 mm2 by Eq 3-16 P-M, Eq 4-12-a alone gives 1628 mm2`() {
        // Eq 4-12-a: (1 209 450 - 787 500) / 259.25 = 1627.6 mm2. Same e/t, gamma_c 1.7167, gamma_s 1.3161: P-M needs 1890 mm2.
        val r = run(300.0, 300.0, 1209.45)
        assertEquals(1890.0, r.astRequired, 0.5)
        assertTrue(r.astProvided >= r.astRequired)
        assertTrue(r.isSafe)
    }

    @Test fun `moment above Pu e_min keeps the P-M steel and a sub-minimum second axis changes nothing`() {
        // 300 x 400, Pu 1012.6 kN, Mx = 40 kN.m: e_x = 39.5 mm, above the 6-4-3 minimum of 20 mm, so the diagram
        // governs about x. My = 15 kN.m gives e_y = 14.8 mm, below that minimum, so 6-4-6-1 item 2 drops the axis and
        // the section is the uniaxial one: the same steel as My = 0. Pu e_min = 1012.6 x 0.020 = 20.25 kN.m, so Mx
        // stays above the minimum and Eq 4-12-a does not apply. The minimum steel 0.8 % of 120 000 = 960 mm2 carries it.
        val uniaxial = run(300.0, 400.0, 1012.6, 40.0, 0.0)
        val droppedAxis = run(300.0, 400.0, 1012.6, 40.0, 15.0)
        assertEquals(960.0, uniaxial.astRequired, 0.5)
        assertEquals(uniaxial.astRequired, droppedAxis.astRequired, 1e-9)
        assertTrue(uniaxial.isSafe)
    }

    @Test fun `section that cannot carry the load reports the measured axial ratio not 200 percent`() {
        // 250 x 250, Pu 1806.56: Eq 4-12-a capacity at 4% steel = 0.35 x 25 x 60000 + 268 x 2500 = 1 195 000 N, ratio 1.512
        val r = run(250.0, 250.0, 1806.5625)
        assertFalse(r.isSafe)
        assertEquals(4859.0, r.astRequired, 1.0) // (1 806 562.5 - 0.35 x 25 x 62500) / 259.25, not clamped to the 2500 maximum
        assertEquals(1.512, r.utilizationRatio, 0.005)
    }
}
