// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 3-2-1-2, Eq 3-16-a/b: bending with axial compression, e/t >= 0.05,
 * gamma_c = 1.5 {7/6 - (e/t)/3} >= 1.5 and gamma_s = 1.15 {7/6 - (e/t)/3} >= 1.15.
 * Flat Eq 3-15-a/b values 1.5 and 1.15 stay for pure bending and for shear.
 */
class EcpMaterialFactorsEq316Test {
    @Test fun `e over t 0_2 gives brace 1_1, gamma_c 1_65 and gamma_s 1_265`() {
        // Pu 1000 kN, Mu 60 kN.m, t 300: e = 60 mm (above e_min = 20), e/t = 0.2, brace = 7/6 - 0.0667 = 1.1
        val f = EcpColumnRules.bendingWithAxialFactors(1_000_000.0, 60e6, 300.0)
        assertEquals(60.0, f.eMm, 1e-9)
        assertEquals(1.65, f.gammaC, 1e-9)
        assertEquals(1.265, f.gammaS, 1e-9)
        assertTrue(f.applied)
    }

    @Test fun `e over t below 0_05 is taken as 0_05`() {
        // e_min = max(0.05 t, 20 mm) gives e/t <= 0.0667 for t = 300, so use t = 1000: e_min = 50 mm, e/t = 0.05 exactly,
        // and an applied moment smaller than Pu e_min is raised to it. Brace = 7/6 - 0.05/3 = 1.15.
        val f = EcpColumnRules.bendingWithAxialFactors(1_000_000.0, 1e6, 1000.0)
        assertEquals(1.725, f.gammaC, 1e-9)
        assertEquals(1.3225, f.gammaS, 1e-9)
    }

    @Test fun `e over t at or above 0_5 and Pu zero keep the flat values`() {
        val a = EcpColumnRules.bendingWithAxialFactors(1_000_000.0, 150e6, 300.0) // e/t = 0.5, brace = 1
        assertEquals(1.5, a.gammaC, 1e-9); assertEquals(1.15, a.gammaS, 1e-9); assertFalse(a.applied)
        val b = EcpColumnRules.bendingWithAxialFactors(1_000_000.0, 300e6, 300.0) // e/t = 1, floor
        assertEquals(1.5, b.gammaC, 1e-9); assertFalse(b.applied)
        val c = EcpColumnRules.bendingWithAxialFactors(0.0, 60e6, 300.0)
        assertEquals(1.5, c.gammaC, 1e-9); assertEquals(1.15, c.gammaS, 1e-9)
    }

    @Test fun `hand case 300 x 300, fcu 25, fy 420, As 2000, Pu 1000 kN, moment capacity before and after`() {
        // Before (flat 1.5 / 1.15): 66.36 kN.m at Pu 1000 kN with the steel centroid at d = 60, the cover 40 plus the
        // tie and half a bar. It was 70.60 when the diagram placed the steel at a flat 50 that ignored the cover.
        // After (gamma_c 1.65, gamma_s 1.265 for e = 60 mm, t = 300): 53.99 kN.m, 18.6 % lower.
        // The 60 kN.m demand passed with the flat factors (66.36) and fails with Eq 3-16 (53.99).
        val col = ECPColumn(40.0)
        val before = col.uniaxialMomentCapacity(25.0, 420.0, 300.0, 300.0, 2000.0, 1000.0)
        val f = EcpColumnRules.bendingWithAxialFactors(1_000_000.0, 60e6, 300.0)
        val after = col.uniaxialMomentCapacity(25.0, 420.0, 300.0, 300.0, 2000.0, 1000.0, f.gammaC, f.gammaS)
        assertEquals(66.36, before, 0.1)
        assertEquals(53.99, after, 0.1)
        assertEquals(0.189, 1.0 - after / before, 0.003)
        assertTrue(60.0 > after && 60.0 <= before)
    }

    @Test fun `column design note shows gammas, e and t when the factors apply`() {
        val r = ECPColumn(40.0).calculateReinforcement(25.0, 420.0, 300.0, 300.0, 1000.0, 60.0, 0.0,
            com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE)
        assertTrue(r.codeNotes.any { it.contains("3-2-1-2, Eq 3-16-a/b") && it.contains("gamma_c = 1.650") && it.contains("gamma_s = 1.265") })
    }
}
