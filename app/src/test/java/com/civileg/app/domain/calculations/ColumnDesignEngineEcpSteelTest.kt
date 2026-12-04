package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP column steel in the comprehensive engine: from the P-M interaction (ECP 203-2025 Table 4-1),
 * no silent cap on the bar count.
 * 300 x 300, fcu 25, fy 420, Pu 1000 kN, in-plane Mu 90 kN.m (short column, e = 90 mm > e_min = 20 mm).
 *
 * The interaction is built at the ECP 203-2025 3-2-1-2 Eq 3-16-a/b material factors for bending with axial
 * compression, not the flat Eq 3-15-a/b 1.5 and 1.15: e/t = 90 / 300 = 0.30, brace = 7/6 - 0.30/3 = 1.0667,
 * gamma_c = 1.600, gamma_s = 1.2267.
 * Hand result at those factors: required steel 2970 mm2, the first 45 mm2 step (0.05 % Ag) of the diagram search
 * whose capacity at Pu = 1000 kN is 90.04 kN.m and covers the 90 kN.m demand. One step below, 2925 mm2, gives
 * 88.71 kN.m and fails; the flat-factor area 2655 mm2 gives 80.72 kN.m at these factors.
 */
class ColumnDesignEngineEcpSteelTest {
    private fun run(dia: Int, mu: Double = 90.0) = ColumnDesignEngine.designColumn(
        b = 300.0, t = 300.0, H = 3000.0, beamDepthIn = 500.0, beamDepthOut = 500.0, cover = 40.0,
        Pu = 1000.0, MextIn = mu, MextOut = 0.0, fcu = 25.0, fy = 420.0, isBraced = true,
        topCond = 1, botCond = 1, preferredDia = dia, code = DesignCode.ECP
    )

    @Test fun `required steel comes from the interaction`() {
        // 2655 mm2 was the flat 1.5 / 1.15 result. With Eq 3-16 at e/t = 0.30 the same section needs 2970 mm2:
        // 2655 x (gamma 1.5 -> 1.6 on the concrete, 1.15 -> 1.2267 on the steel) lowers the diagram to 80.72 kN.m
        // at that steel, so the search climbs the 45 mm2 grid to the first area that carries 90 kN.m, 2970 mm2 (90.04 kN.m).
        assertEquals(2970.0, run(25).AsRequired, 60.0)
    }

    @Test fun `provided steel is never below required and misfit is reported`() {
        // 16 mm bars: 2970 / 201.06 = 14.8 -> 15 bars (3015.9 mm2), but only 12 fit in 300 mm with 50 mm cover.
        // Before: the count was capped at 12 (2413 mm2 < the required area) and no check failed.
        val r = run(16)
        assertTrue(r.AsProvided >= r.AsRequired)
        assertEquals(15, r.finalBarCount)
        val fit = r.safetyChecks.first { it.name == "Bars fit in section" }
        assertFalse(fit.isSafe)
        assertFalse(r.isSafe)
    }

    @Test fun `25 mm bars fit and the column passes`() {
        val r = run(25)
        assertTrue(r.safetyChecks.first { it.name == "Bars fit in section" }.isSafe)
        assertTrue(r.safetyChecks.first { it.name == "P-M interaction" }.isSafe)
    }
}
