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
        // Eq 3-16-a/b). The P-M diagram at those factors needs 1080 mm2: 720 mm2 of minimum steel plus 8 steps of
        // 0.05 % Ag = 45 mm2, hand port of the diagram at d' = 62.5 (cover 40 + tie 10 + half a D25 bar, the largest bar
        // the search can end on). It governs.
        val r = run(300.0, 300.0, 1009.45)
        assertEquals(1080.0, r.astRequired, 0.5)
        assertTrue(r.isSafe)
    }

    @Test fun `axial load of 1209 kN needs 1890 mm2 by Eq 3-16 P-M, Eq 4-12-a alone gives 1628 mm2`() {
        // Eq 4-12-a: (1 209 450 - 787 500) / 259.25 = 1627.6 mm2. Same e/t, gamma_c 1.7167, gamma_s 1.3161: P-M needs
        // 1890 mm2 (720 + 26 steps of 45), which is the same area at d' = 62.5 as it was at the old literal 50.
        val r = run(300.0, 300.0, 1209.45)
        assertEquals(1890.0, r.astRequired, 0.5)
        assertTrue(r.astProvided >= r.astRequired)
        assertTrue(r.isSafe)
    }

    @Test fun `the Eq 4-12-a guard never binds, and the two pairs its comment carries are pinned`() {
        // The comment on the Eq 4-12-a branch says it is a guard rather than a live rule and carries these two pairs. The
        // demand is pinned here and the diagram's answer is pinned by the two tests above, so the comment cannot go stale
        // without a test failing: 300 x 300 at fcu 25 and fy 400, 0.35 fcu Ag = 787500 N and 0.67 x 400 - 0.35 x 25 = 259.25 N
        // per mm2, so (1 009 450 - 787 500) / 259.25 = 856.1 mm2 and (1 209 450 - 787 500) / 259.25 = 1627.6 mm2.
        assertEquals(856.1, EcpColumnRules.eq412aAxialSteelDemand(1009.45 * 1000.0, 25.0, 90000.0, 400.0), 0.1)
        assertEquals(1627.6, EcpColumnRules.eq412aAxialSteelDemand(1209.45 * 1000.0, 25.0, 90000.0, 400.0), 0.1)
        assertTrue(
            "the axial rule asks less than the diagram on the first pair",
            EcpColumnRules.eq412aAxialSteelDemand(1009.45 * 1000.0, 25.0, 90000.0, 400.0) < 1080.0
        )
        assertTrue(
            "the axial rule asks less than the diagram on the second pair",
            EcpColumnRules.eq412aAxialSteelDemand(1209.45 * 1000.0, 25.0, 90000.0, 400.0) < 1890.0
        )
    }

    @Test fun `moment above Pu e_min keeps the P-M steel`() {
        // 300 x 400, Pu 1012.6, M = 50 kN.m: e = 49 mm > e_min = 20 mm, so Eq 4-12-a does not apply.
        val r = run(300.0, 400.0, 1012.6, 40.0, 30.0)
        assertEquals(960.0, r.astRequired, 0.5)
        assertTrue(r.isSafe)
    }

    @Test fun `section that cannot carry the load reports the measured ratio not 200 percent`() {
        // 250 x 250, Pu 1806.56: Eq 4-12-a capacity at 4% steel = 0.35 x 25 x 60000 + 268 x 2500 = 1 195 000 N, axial ratio 1.512
        val r = run(250.0, 250.0, 1806.5625)
        assertFalse(r.isSafe)
        assertEquals(4859.0, r.astRequired, 1.0) // (1 806 562.5 - 0.35 x 25 x 62500) / 259.25, not clamped to the 2500 maximum
        // The reported ratio moved when the P-M envelope was closed, and the section still cannot carry: the required
        // 4859 mm2 is above the 4% maximum of 2500, and the sizing loop finds no area within that maximum that works.
        // What changed is the P-M row at the provided steel: the curve used to end at 1754 kN, below this column's
        // 1806 kN, so that row had no capacity to divide by, printed its 2.0 marker, and the axial 1.512 was reported.
        //
        // The ratio is the P-M one at the provided steel, design moment over capacity, against a limit of 1.0:
        //   provided steel   10 x 25 mm bars = 4908.85 mm2
        //   d'               62.5 mm = cover 40 + tie 10 + half a D25 bar. It used to be the literal 50 mm, which put the
        //                    steel 12.5 mm nearer the face than it sits and gave this section a d of 200 mm where it has
        //                    187.5 - a longer lever arm, so more capacity than the section has.
        //   e_min            max(0.05 x 250, 20) = 20 mm, so the design moment is Pu x e_min = 36.13125 kN.m
        //   Eq 3-16-a/b      e/t = 20/250 = 0.08, brace = 7/6 - 0.08/3 = 1.14,
        //                    gamma_c = 1.5 x 1.14 = 1.71, gamma_s = 1.15 x 1.14 = 1.311
        //   curve            fc = 0.67 x 25 / 1.71 = 9.795 N/mm2, fs = 400 / 1.311 = 305.1 N/mm2, d = 250 - 62.5 = 187.5 mm
        //   capacity at Pu  18.42 kN.m, from the 48-point walk the sizing loop uses. By hand at c = 287.5 mm the section
        //                    gives 18.91 kN.m at Pu = 1800.2 kN and at c = 293.75 mm 16.32 kN.m at Pu = 1832.8 kN, and the
        //                    Pu here is between them: 18.91 - 0.195 x 2.59 = 18.40. The walk is this section's curve.
        //   36.13125 / 18.42 = 1.9616
        // This comment has carried two earlier ratios, both on a centroid the section does not have: 1.633 (d' = 40, the
        // cover) and 1.7876 (the engine's literal d' = 50). 1.9616 is the row for the bars this column actually holds.
        assertEquals(1.9616, r.utilizationRatio, 0.005)
    }
}
