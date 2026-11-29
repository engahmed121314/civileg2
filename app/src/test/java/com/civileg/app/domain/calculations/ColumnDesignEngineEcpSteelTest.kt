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
 * Interaction hand result: required steel about 2655 mm2 (capacity 90.9 kN.m at that steel).
 */
class ColumnDesignEngineEcpSteelTest {
    private fun run(dia: Int, mu: Double = 90.0) = ColumnDesignEngine.designColumn(
        b = 300.0, t = 300.0, H = 3000.0, beamDepthIn = 500.0, beamDepthOut = 500.0, cover = 40.0,
        Pu = 1000.0, MextIn = mu, MextOut = 0.0, fcu = 25.0, fy = 420.0, isBraced = true,
        topCond = 1, botCond = 1, preferredDia = dia, code = DesignCode.ECP
    )

    @Test fun `required steel comes from the interaction`() {
        assertEquals(2655.0, run(25).AsRequired, 60.0)
    }

    @Test fun `provided steel is never below required and misfit is reported`() {
        // 16 mm bars: 2655 / 201.06 -> 14 bars, but only 12 fit in 300 mm with 50 mm cover.
        // Before: the count was capped at 12 (2413 mm2 < 2655 mm2) and no check failed.
        val r = run(16)
        assertTrue(r.AsProvided >= r.AsRequired)
        assertEquals(14, r.finalBarCount)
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
