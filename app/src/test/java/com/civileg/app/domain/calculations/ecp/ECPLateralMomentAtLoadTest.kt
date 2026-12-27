// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileGeotechSourced
import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shaft is designed for the bending moment at the APPLIED lateral load, not at the ultimate
 * lateral capacity.
 *
 * Clay, defaults: B 0.6 m, su 50 kPa, head moment 12.5 kN.m per pile, applied lateral 25 kN per pile.
 *   f = H / (9 su B) = 25 / (9 x 50 x 0.6) = 0.092593 m
 *   Mmax = Mt + H (1.5 B + 0.5 f) = 12.5 + 25 x (0.9 + 0.046296) = 12.5 + 23.657 = 36.157 kN.m
 *   zero-shear check: 9 su B f = 9 x 50 x 0.6 x 0.092593 = 25.000 kN, the applied load.
 * Sand, B 0.6 m, L 15 m, gamma 18, water table 5 m, phi 30, head moment 12.5, applied lateral 25:
 *   gamma' = (18 x 5 + 8.19 x 10) / 15 = 11.46 kN/m3;  Kp = tan2(45 + 15) = 3.0000
 *   f = sqrt(H / (1.5 B gamma' Kp)) = sqrt(25 / 30.942) = 0.89887 m
 *   Mmax = Mt + H f - B gamma' f^3 Kp / 2 = 12.5 + 22.472 - 7.491 = 27.481 kN.m
 *   zero-shear check: 1.5 B gamma' Kp f^2 = 25.000 kN.
 *
 * The engine used to take the larger of the entered head moment and the moment at the ULTIMATE
 * lateral capacity - 5,171.52 kN.m on the same default pile, 143 times the applied-load moment -
 * and sized the shaft for it. Both numbers here come out of the same expressions evaluated at
 * Pt = H, so the identity below is a check on the arithmetic, not a mirror of the code.
 */
class ECPLateralMomentAtLoadTest {
    private val tol = 1e-6

    @Test fun clayMomentAtTheAppliedLoad() {
        val b = 0.6; val su = 50.0; val mt = 12.5; val h = 25.0
        val m = PileGeotechSourced.lateralClayMomentAtLoad(b, su, mt, h)
        assertEquals(36.157, m, 0.01)
        // The zero-shear depth implied by the returned moment must balance the applied load.
        val f = 2.0 * (m - mt) / h - 3.0 * b
        assertEquals(0.092593, f, 1e-5)
        assertEquals(h, 9.0 * su * b * f, 1e-6)
    }

    @Test fun sandMomentAtTheAppliedLoad() {
        val b = 0.6; val gamma = 18.0; val wt = 5.0; val l = 15.0; val phi = 30.0; val mt = 12.5; val h = 25.0
        val gammaEff = PileGeotechSourced.effectiveGamma(gamma, wt, l)
        assertEquals(11.46, gammaEff, 0.01)
        val kp = kotlin.math.tan(Math.PI / 4.0 + phi * Math.PI / 360.0).let { it * it }
        assertEquals(3.0, kp, 1e-6)
        val m = PileGeotechSourced.lateralSandMomentAtLoad(b, gammaEff, phi, mt, h)
        assertEquals(27.481, m, 0.01)
        val f = 0.89887
        assertEquals(h, 1.5 * b * gammaEff * kp * f * f, 1e-3)
    }

    @Test fun theEngineUsesTheAppliedLoadMomentOnTheDefaultPile() {
        val r = ECPPileFoundation().designPile(PileInput())
        // 36.157 kN.m is below the concrete term, so the shaft sits on the 0.5% minimum.
        assertEquals(1413.72, r.pileReinforcement.requiredLongitudinalArea, 0.5)
        assertTrue(r.codeNotes.any { it.contains("36.2 kN.m per pile") })
        assertTrue(r.codeNotes.none { it.contains("ULTIMATE lateral capacity") })
    }
}
