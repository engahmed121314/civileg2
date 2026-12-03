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

    @Test fun `axial load of 1009 kN needs 856 mm2 not the 720 mm2 minimum`() {
        val r = run(300.0, 300.0, 1009.45)
        assertEquals(856.1, r.astRequired, 0.5) // (1 009 450 - 787 500) / 259.25
        assertTrue(r.isSafe)
    }

    @Test fun `axial load of 1209 kN needs 1628 mm2 and is safe with the bars provided`() {
        val r = run(300.0, 300.0, 1209.45)
        assertEquals(1627.6, r.astRequired, 0.5) // (1 209 450 - 787 500) / 259.25
        assertTrue(r.astProvided >= r.astRequired)
        assertTrue(r.isSafe)
    }

    @Test fun `moment above Pu e_min keeps the P-M steel`() {
        // 300 x 400, Pu 1012.6, M = 50 kN.m: e = 49 mm > e_min = 20 mm, so Eq 4-12-a does not apply.
        val r = run(300.0, 400.0, 1012.6, 40.0, 30.0)
        assertEquals(960.0, r.astRequired, 0.5)
        assertTrue(r.isSafe)
    }

    @Test fun `section that cannot carry the load reports the measured axial ratio not 200 percent`() {
        // 250 x 250, Pu 1806.56: Eq 4-12-a capacity at 4% steel = 0.35 x 25 x 60000 + 268 x 2500 = 1 195 000 N, ratio 1.512
        val r = run(250.0, 250.0, 1806.5625)
        assertFalse(r.isSafe)
        assertEquals(4859.0, r.astRequired, 1.0) // (1 806 562.5 - 0.35 x 25 x 62500) / 259.25, not clamped to the 2500 maximum
        assertEquals(1.512, r.utilizationRatio, 0.005)
    }
}
