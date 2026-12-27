// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.slab

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

/** Hand-checked values for SbcSolidSlab. Clause numbers are SBC 304-CR-2018 as printed. */
class SbcSolidSlabTest {

    @Test fun beta1_table_22_2_2_4_3() {
        assertEquals(0.85, SbcSolidSlab.beta1(24.0), 1e-12)          // (a) f'c <= 28
        assertEquals(0.80, SbcSolidSlab.beta1(35.0), 1e-12)          // (b) 0.85 - 0.05*(35-28)/7
        assertEquals(0.65, SbcSolidSlab.beta1(60.0), 1e-12)          // (c) f'c >= 55
    }

    @Test fun asMin_table_7_6_1_1() {
        assertEquals(300.0, SbcSolidSlab.asMin(360.0, 150.0), 1e-9)       // fy < 420: 0.0020 b h
        assertEquals(270.0, SbcSolidSlab.asMin(420.0, 150.0), 1e-9)       // fy = 420: max(0.0018, 0.0014) b h
        assertEquals(226.8, SbcSolidSlab.asMin(500.0, 150.0), 1e-9)       // fy = 500: 0.0018*420/500 = 0.001512 > 0.0014
    }

    @Test fun hMin_table_7_3_1_1_with_fy_factor() {
        assertEquals(200.0, SbcSolidSlab.hMinOneWaySimple(4000.0, 420.0), 1e-9)                // l/20, factor 0.4 + 420/700 = 1
        assertEquals(4000.0 / 20.0 * (0.4 + 500.0 / 700.0), SbcSolidSlab.hMinOneWaySimple(4000.0, 500.0), 1e-9) // 222.857 (7.3.1.1.1)
    }

    @Test fun spacing_limits() {
        assertEquals(450.0, SbcSolidSlab.maxSpacingOneWay(150.0), 1e-9)
        assertEquals(300.0, SbcSolidSlab.maxSpacingTwoWay(150.0), 1e-9)                          // min(2*150, 450)
        assertEquals(450.0, SbcSolidSlab.maxSpacingTwoWay(300.0), 1e-9)                          // min(600, 450)
        // Table 24.3.2, fs = 2/3 fy: fy 420 -> fs 280: min(380 - 2.5*20 = 330, 300) = 300
        assertEquals(300.0, SbcSolidSlab.crackSpacingLimit(420.0, 20.0), 1e-9)
        // fy 500, cc 25 -> fs 333.33, 280/fs = 0.84: min(380*0.84 - 62.5 = 256.7, 300*0.84 = 252) = 252
        assertEquals(252.0, SbcSolidSlab.crackSpacingLimit(500.0, 25.0), 1e-9)
    }

    @Test fun phiVc_22_5_6_1_Nu_zero() {
        // 0.75 * 0.17 * sqrt(24) * 1000 * 124 / 1000 = 77.45 kN/m
        assertEquals(0.75 * 0.17 * sqrt(24.0) * 124.0, SbcSolidSlab.phiVc(24.0, 124.0), 1e-9)
        assertEquals(77.45, SbcSolidSlab.phiVc(24.0, 124.0), 0.01)
    }

    @Test fun flexure_tension_controlled() {
        // Mu 24 kN.m/m, f'c 24, fy 420, h 150, cover 20, db 12: d = 124, Rn = 1.7344, rho = 0.004321, As = 535.87, strain 0.0257, phi 0.9
        val f = SbcSolidSlab.flexure(24.0, 24.0, 420.0, 150.0, 20.0, 12.0)
        assertEquals(124.0, f.d, 1e-9)
        assertEquals(535.87, f.asReq, 0.05)
        assertEquals(0.9, f.phi, 1e-9)
        assertEquals(0.02566, f.epsT, 1e-4)
        assertTrue(f.ok)
    }

    @Test fun flexure_minimum_steel_governs() {
        // h 250: d = 224, As(calc) is small, Table 7.6.1.1 gives 0.0018*1000*250 = 450
        val f = SbcSolidSlab.flexure(24.0, 24.0, 420.0, 250.0, 20.0, 12.0)
        assertEquals(450.0, f.asReq, 1e-9)
        val zero = SbcSolidSlab.flexure(0.0, 24.0, 420.0, 150.0, 20.0, 12.0)
        assertEquals(270.0, zero.asReq, 1e-9)
    }

    @Test fun flexure_transition_zone_phi() {
        // Mu 76 kN.m/m, f'c 24, fy 420, h 150, cover 20, bar 12: d = 150 - 20 - 6 = 124. Es = 200000 (20.2.2.2) so eps_ty = 420/200000 = 0.0021; phi = 0.65 + 0.25 (eps_t - 0.0021)/(0.005 - 0.0021) for eps_ty < eps_t < 0.005 (SBC 304-CR-18 Table 21.2.2 row d, printed).
        // The engine now solves phi by bisection; plain substitution stops short (60 passes gave 0.82863, still moving). Fixed point checked by hand: phi 0.82507: converged phi 0.8251 (Table 21.2.2 row d: 0.65 + 0.25 (eps - 0.0021)/(0.005 - 0.0021)), strain 0.004131 >= 0.004 (7.3.3.1), As 2153.8.
        // phi 0.82507 gives eps_t 0.004131: 0.65 + 0.25 x (0.004131 - 0.0021)/0.0029 = 0.65 + 0.25 x 0.70034 = 0.82509, consistent. Check: Rn = 76e6/(0.8251*1000*124^2) = 5.9908, rho = 0.85*24/420*(1 - sqrt(1 - 2*5.9908/20.4)) = 0.017371, As = 2153.9; c = 2153.8*420/20400/0.85 = 52.17; eps = 0.003*(124 - 52.17)/52.17 = 0.004131
        val f = SbcSolidSlab.flexure(76.0, 24.0, 420.0, 150.0, 20.0, 12.0)
        assertEquals(0.82507, f.phi, 1e-4)
        // The old delta of 1e-4 around 0.00413 spanned 0.00403 to 0.00423 and straddled the tension-controlled line of
        // 7.3.3.1 at eps_t = 0.004, so a section on the wrong side of that line passed this assertion. The value is
        // pinned to the engine's own precision, and the side of the line is asserted on its own, because that is the
        // half of this case the tolerance used to hide.
        assertEquals(0.004131, f.epsT, 1e-5)
        assertTrue("eps_t must be at or above the 0.004 line of 7.3.3.1: ${f.epsT}", f.epsT >= 0.004)
        assertEquals(2153.8, f.asReq, 1.0)
        assertTrue(f.ok)
    }

    @Test fun flexure_strain_below_0_004_fails() {
        // Mu 77: phi falls to 0.65, strain 0.00205 < 0.004 -> not allowed (7.3.3.1)
        val f = SbcSolidSlab.flexure(77.0, 24.0, 420.0, 150.0, 20.0, 12.0)
        assertFalse(f.ok)
        // The other side of the same line, pinned explicitly: a boundary is only tested if both sides are.
        assertEquals(0.00205, f.epsT, 1e-5)
        assertTrue("eps_t must be below the 0.004 line of 7.3.3.1: ${f.epsT}", f.epsT < 0.004)
        // Mu 120 exceeds the section (disc <= 0)
        val g = SbcSolidSlab.flexure(200.0, 24.0, 420.0, 150.0, 20.0, 12.0)
        assertFalse(g.ok)
        assertTrue(g.asReq.isNaN())
    }

    @Test fun strip_shear_uses_phiVc() {
        val ok = SbcSolidSlab.strip(24.0, 24.0, 24.0, 420.0, 150.0, 4000.0, 20.0, 12.0, "s", "س")
        assertEquals(77.45, ok.shearCapacity, 0.01)   // phi Vc, not Vc
        assertTrue(ok.isSafe)
        val bad = SbcSolidSlab.strip(24.0, 90.0, 24.0, 420.0, 150.0, 4000.0, 20.0, 12.0, "s", "س")  // 90 > 77.45
        assertFalse(bad.isSafe)
    }

    @Test fun deflection_exemption_rules() {
        // not confirmed: never exempt
        assertFalse(SbcSolidSlab.deflectionExemption(true, 4000.0, 250.0, 420.0, false).exempt)
        // one-way confirmed: 250 >= 200 exempt, 150 < 200 not exempt (not a failure)
        assertTrue(SbcSolidSlab.deflectionExemption(true, 4000.0, 250.0, 420.0, true).exempt)
        assertFalse(SbcSolidSlab.deflectionExemption(true, 4000.0, 150.0, 420.0, true).exempt)
        // two-way: Table 8.3.1.2 needs beam stiffness, never exempt
        assertFalse(SbcSolidSlab.deflectionExemption(false, 4000.0, 400.0, 420.0, true).exempt)
    }
}
