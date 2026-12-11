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

    /**
     * Eq 4-12-a is a guard in this engine, not a live rule, and these are the two pairs the source comment quotes.
     *
     * The arithmetic is done here from the clause rather than read off the engine: fcu 25, fy 400, 300 x 300, so
     * 0.35 fcu Ag = 787 500 N and each mm2 of steel buys 0.67 x 400 - 0.35 x 25 = 259.25 N. On both pairs the figure
     * is below what the P-M diagram at e_min requires, which is why the branch does not bind. If a future change moves
     * either side, one of these assertions goes red instead of the source comment quietly becoming untrue.
     */
    @Test fun `Eq 4-12-a figure stays below the P-M requirement on both measured pairs`() {
        fun eq412a(puKn: Double): Double = (puKn * 1000.0 - 787_500.0) / 259.25
        assertEquals(856.1, eq412a(1009.45), 0.5)
        assertEquals(1627.6, eq412a(1209.45), 0.5)
        assertTrue(
            "at 1009.45 kN the axial figure ${eq412a(1009.45)} must stay below the diagram's requirement",
            eq412a(1009.45) < run(300.0, 300.0, 1009.45).astRequired
        )
        assertTrue(
            "at 1209.45 kN the axial figure ${eq412a(1209.45)} must stay below the diagram's requirement",
            eq412a(1209.45) < run(300.0, 300.0, 1209.45).astRequired
        )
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
