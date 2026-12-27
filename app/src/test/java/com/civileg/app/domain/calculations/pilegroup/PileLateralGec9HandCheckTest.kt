// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileGeotechSourced
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-02 lateral hand check: FHWA GEC-9 (HIF-18-031) section 6.5, short pile with a free head in
 * uniform soil (limit-equilibrium method). Rock sockets have no lateral row (no sourced method).
 *
 * CLAY (Eq 6-8..6-12), Bb = 0.6 m, L = 15 m, su = 50 kPa, Mt = 0:
 *   f = Pt / (9 su Bb) = Pt / 270; Mmax = Pt (1.5 Bb + 0.5 f); g = sqrt(Mmax / (2.25 su Bb)) = sqrt(Mmax / 67.5)
 *   the capacity is the Pt whose required length 1.5 Bb + f + g equals 15 m:
 *   Pt = 1444.865 kN -> f = 5.35135 m; Mmax = 1444.865 x (0.9 + 2.67568) = 5166.37 kN.m;
 *   g = sqrt(5166.37 / 67.5) = 8.74866 m; 0.9 + 5.35135 + 8.74866 = 15.0000 m (bisection closes)
 *
 * SAND (Eq 6-14..6-17), gamma' averaged over the length = (18 x 5 + 8.19 x 10) / 15 = 11.46 kN/m3,
 * phi = 30 deg: Kp = tan2(45 + 15) = 3.0
 *   Pt = gamma' Bb L Kp / 2 = 11.46 x 0.6 x 15 x 3 / 2            = 154.710 kN
 *   f  = sqrt(Pt / (1.5 Bb gamma' Kp)) = sqrt(154.710 / 30.942)   = 2.23607 m
 *   Mmax = Pt f - Bb gamma' f^3 Kp / 2 = 345.945 - 115.317        = 230.628 kN.m
 */
class PileLateralGec9HandCheckTest {

    @Test fun clayShortFreeHead() {
        val (pt, mmax) = PileGeotechSourced.lateralClay(0.6, 15.0, 50.0, 0.0)
        assertEquals(1444.865, pt, 0.01)
        assertEquals(5166.37, mmax, 0.01)
    }

    @Test fun sandShortFreeHead() {
        val gammaEff = PileGeotechSourced.effectiveGamma(18.0, 5.0, 15.0)
        assertEquals(11.46, gammaEff, 1e-9)
        val (pt, mmax) = PileGeotechSourced.lateralSand(0.6, 15.0, gammaEff, 30.0, 0.0)
        assertEquals(154.710, pt, 0.01)
        assertEquals(230.628, mmax, 0.01)
    }

    @Test fun headMomentReducesTheClayCapacity() {
        val free = PileGeotechSourced.lateralClay(0.6, 15.0, 50.0, 0.0)
        val loaded = PileGeotechSourced.lateralClay(0.6, 15.0, 50.0, 200.0)
        assert(loaded.first < free.first)
    }
}
