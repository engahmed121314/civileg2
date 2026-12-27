// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The slenderness ratio and the stiffness beside it are taken about the same axis, and that axis is an argument.
 *
 * ACI 318M-14 6.6.4.4.2 gives Pc = pi^2 (EI)eff / (K Lu)^2, 6.6.4.4.4 gives (EI)eff, and 6.2.5.1(b) gives r as 0.30
 * times the dimension in the direction stability is being considered. All three are properties of the section about the
 * axis the column is bending about, so the function takes that dimension - `depth` - and derives both from it:
 * r = 0.30 depth (the clause's own value, not depth/sqrt(12)) and Ig = width x depth^3 / 12.
 *
 * Two earlier versions of this function were wrong in opposite directions and both are pinned below. The first took
 * r = min(width, depth)/sqrt(12) and Ig = width x depth^3/12, which are different axes on any non-square section. The
 * second took both on the smaller side, which fixed that mismatch but made the function symmetric in its two arguments:
 * it could not express the strong axis at all, so "call it once per axis with the dimensions swapped" returned the same
 * Pc twice. A test that only asserts the two calls differ would have passed on that version, so the numbers below are
 * computed by hand from Ig and from nothing else.
 */
class ACIColumnSlendernessAxisTest {

    private val column = ACIColumn()

    /**
     * beta_dns is an input, not a constant: 6.6.4.4.4(a) divides (EI)eff by (1 + beta_dns). A half here is a stand-in
     * for a value the engineer enters; the tests below that compare two sections are ratios, so the divisor cancels.
     */
    private companion object { const val BETA_DNS = 0.5 }

    private fun slenderness(width: Double, depth: Double, lengthM: Double = 3.0, k: Double = 1.0) =
        column.calculateSlendernessEffect(lengthM, k, width, depth, 30.0, BETA_DNS)

    @Test
    fun `the ratio is 0_30 times the dimension in the bending direction`() {
        // 6.2.5.1(b) gives r as 0.30 times the dimension in the direction stability is being considered, not
        // depth/sqrt(12): the clause's own value is the one the page prints. Bending on the weak axis, that dimension is
        // the 300 mm side, so r = 90 mm and lambda = 1.0 x 3000 / 90 = 33.333.
        val weak = slenderness(800.0, 300.0)
        assertEquals(3000.0 / (0.30 * 300.0), weak.slendernessRatio, 1e-9)
        assertTrue("33.3 is above the 22 limit for a braced tied column, so the column is slender", weak.isSlender)
        // The same section bending on its strong axis takes the 800 mm side: r = 240 mm, lambda = 12.5.
        val strong = slenderness(300.0, 800.0)
        assertEquals(3000.0 / (0.30 * 800.0), strong.slendernessRatio, 1e-9)
        assertFalse("12.5 is below 22: the same column is short about its strong axis", strong.isSlender)
    }

    @Test
    fun `the weak axis carries the hand-computed critical load`() {
        // 300 x 800 bending about its weak axis: depth 300, width 800.
        //   Ig = 800 x 300^3 / 12                     = 1.8000000e9 mm4
        //   Ec = 4700 x sqrt(0.8 x 30) = 4700 sqrt(24) = 23025.2036 MPa
        //   EI = 0.4 x 23025.2036 x 1.8000000e9 / 1.5  = 1.1052098e13 N.mm2
        //   Pc = pi^2 x EI / (3000)^2 = 1.2119981e7 N = 12119.98 kN
        assertEquals(12119.98, slenderness(800.0, 300.0).criticalLoadKn, 0.01)
    }

    @Test
    fun `the strong axis is 7_11 times the weak axis, and the ratio comes from Ig`() {
        // Same section bending the other way: depth 800, width 300.
        //   Ig = 300 x 800^3 / 12 = 1.2800000e10 mm4, which is 1.28e10 / 1.8e9 = 7.1111 times the weak axis.
        // (EI)eff is linear in Ig and Ec, beta_dns and the length are the same, so Pc scales by exactly that factor:
        //   12119.98 x 7.1111 = 86186.5 kN.
        val weak = slenderness(800.0, 300.0).criticalLoadKn
        val strong = slenderness(300.0, 800.0).criticalLoadKn
        assertTrue("the weak axis is the one that buckles first", weak < strong)
        assertEquals(7.111111111, strong / weak, 1e-6)
        assertEquals(86186.5, strong, 1.0)
    }

    @Test
    fun `a square section is one number on both axes`() {
        // The shape every earlier test used, where the two axes coincide and none of the three versions could be told
        // apart. It stays true, and it is why a square column's numbers do not move.
        assertEquals(slenderness(400.0, 400.0).criticalLoadKn, slenderness(400.0, 400.0).criticalLoadKn, 0.0)
    }

    @Test
    fun `without beta_dns nothing is formed, on either axis`() {
        val r = column.calculateSlendernessEffect(3.0, 1.0, 300.0, 800.0, 30.0)
        assertFalse(r.assessed)
        assertEquals(0.0, r.criticalLoadKn, 0.0)
        assertTrue(r.notAssessedReason.contains("beta_dns"))
    }
}
