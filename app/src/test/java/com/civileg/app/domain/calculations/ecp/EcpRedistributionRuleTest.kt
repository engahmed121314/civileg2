// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The redistribution percentage the printed rule allows, at the three boundaries it draws: half the Table 4-2
 * mu_max opens 20%, the full mu_max holds it at 10%, and above mu_max nothing is redistributed. The 20% end
 * also needs the engineer's Chapter 8 assertion, so without that assertion the ceiling is 10% everywhere.
 *
 * fcu 25 with fy 420 gives Table 4-2 mu_max = 3.03e-4 x 25 = 0.007575 as a steel ratio, so half of it is
 * 0.0037875 and a ratio three quarters of the way up the band is 0.00568125.
 */
class EcpRedistributionRuleTest {

    private val engine = ECPAdvancedBeam()
    private val fcu = 25.0
    private val fy = 420.0
    private val muMax42 = ECP2025FlexureLimits.muMaxRedistributed(fcu, fy)

    @Test
    fun `Table 4-2 mu_max is the printed coefficient times fcu`() {
        assertEquals(3.03e-4 * 25.0, muMax42, 1e-12)
    }

    @Test
    fun `Table 4-2 Rmax is the printed value and below the Table 4-1 row of the same grade`() {
        assertEquals(0.146, ECP2025FlexureLimits.rMaxRedistributed(fy), 1e-12)
        assertTrue(ECP2025FlexureLimits.rMaxRedistributed(fy) < ECP2025FlexureLimits.rMax(fy))
    }

    @Test
    fun `at half mu_max the 20 percent end opens only on the Chapter 8 assertion`() {
        assertEquals(0.20, engine.maxRedistributionRatio(0.5 * muMax42, muMax42, true), 1e-12)
        assertEquals(0.10, engine.maxRedistributionRatio(0.5 * muMax42, muMax42, false), 1e-12)
    }

    @Test
    fun `at the full mu_max the ceiling is 10 percent with or without the assertion`() {
        assertEquals(0.10, engine.maxRedistributionRatio(muMax42, muMax42, true), 1e-12)
        assertEquals(0.10, engine.maxRedistributionRatio(muMax42, muMax42, false), 1e-12)
    }

    @Test
    fun `between half and full mu_max the percentage is by proportion`() {
        assertEquals(0.15, engine.maxRedistributionRatio(0.75 * muMax42, muMax42, true), 1e-9)
        assertEquals(0.10, engine.maxRedistributionRatio(0.75 * muMax42, muMax42, false), 1e-12)
    }

    @Test
    fun `above mu_max nothing is redistributed`() {
        assertEquals(0.0, engine.maxRedistributionRatio(1.5 * muMax42, muMax42, true), 1e-12)
        assertEquals(0.0, engine.maxRedistributionRatio(1.5 * muMax42, muMax42, false), 1e-12)
    }

    @Test
    fun `a moment past the singly reinforced range asks for no redistribution`() {
        val mu = engine.steelRatioRequired(10_000.0, fcu, fy, 250.0, 550.0)
        assertEquals(0.0, engine.maxRedistributionRatio(mu, muMax42, true), 1e-12)
    }

    @Test
    fun `the steel ratio for a moment reproduces Eq 4-5 at the Table 4-2 limit`() {
        // a/d at the Table 4-2 c_max/d, then the moment that K = (0.67/gamma_c)(a/d)(1 - a/(2d)) gives for
        // b x d = 250 x 550. The printed coefficient is rounded, so the two agree to that rounding.
        val aOverD = 0.8 * 0.31
        val k = (0.67 / 1.5) * aOverD * (1.0 - aOverD / 2.0)
        val moment = k * fcu * 250.0 * 550.0 * 550.0 / 1e6
        assertEquals(muMax42, engine.steelRatioRequired(moment, fcu, fy, 250.0, 550.0), 1e-5)
    }
}
