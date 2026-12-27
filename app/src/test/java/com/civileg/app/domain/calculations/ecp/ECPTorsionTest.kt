// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 torsion, hand values from Eq 4-27, 4-28, 4-57 to 4-63 (printed pp.4-18, 4-43 to 4-47).
 * Section 300 x 600, stirrup centre line 50 mm from the face, fcu 30, fy = fy,st = 400.
 * Aoh = 200 x 500 = 100 000 mm2, Ph = 1400 mm, Ao = 85 000 mm2, te = 71.43 mm.
 */
class ECPTorsionTest {
    private fun run(tu: Double, qu: Double = 0.606) = ECPTorsion.design(tu, qu, 300.0, 600.0, 50.0, 30.0, 400.0)

    @Test fun `neglect limit is on stress 0_06 sqrt(fcu over gc)`() {
        assertEquals(0.26833, ECPTorsion.qtuNeglectLimit(30.0), 1e-4)       // 0.06 x sqrt(20)
        assertEquals(3.1305, ECPTorsion.qumax(30.0), 1e-3)                  // 0.70 x sqrt(20), Table 4-3 gives 3.13
        assertEquals(4.4, ECPTorsion.qumax(60.0), 1e-9)                     // capped at 4.4
    }

    @Test fun `torque of 3 kNm is neglected and 10 kNm is designed`() {
        // qtu = Tu / (2 x 85000 x 71.43) = Tu x 8.235e-8 N/mm2 per N.mm: 3 kN.m -> 0.2471 <= 0.2683
        assertTrue(run(3.0).torsionNeglected)
        assertEquals(0.2471, run(3.0).qtu, 1e-4)
        // old engine neglected anything up to 0.083 sqrt(20) x 300^2 x 600 = 20.0 kN.m; 10 kN.m is above the code limit
        assertFalse(run(10.0).torsionNeglected)
    }

    @Test fun `design for 30 kNm`() {
        val r = run(30.0)
        assertEquals(2.4706, r.qtu, 1e-3)                    // 30e6 / (2 x 85000 x 71.43)
        assertEquals(2.5439, r.combinedStress, 1e-3)         // sqrt(0.606^2 + 2.4706^2)
        assertTrue(r.combinedOk)                             // <= 3.13
        assertEquals(0.50735, r.astrOverS, 1e-4)             // 30e6 / (2 x 85000 x 400/1.15), Eq 4-60
        assertEquals(8.0, r.stirrupDia, 1e-9)                // 50.27 / 0.50735 = 99 mm >= 75
        assertEquals(75.0, r.stirrupSpacing, 1e-9)           // 99 rounded down to 25, <= min(1400/8, 200)
        assertEquals(710.3, r.asl, 0.5)                      // 0.50735 x 1400 x (400/400), Eq 4-63-a
        assertEquals(5, r.longBars)                          // 5 x 14 mm: perimeter >= 1400/300 and 4 corner bars
        assertEquals(14.0, r.longDia, 1e-9)
    }

    @Test fun `combined stress above qumax is reported`() {
        assertFalse(run(60.0).combinedOk)                    // qtu = 4.94 N/mm2 > 3.13
    }
}
