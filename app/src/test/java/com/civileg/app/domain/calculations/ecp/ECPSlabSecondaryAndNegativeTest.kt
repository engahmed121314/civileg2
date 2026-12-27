// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.base.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * C-7 / C-8: ECP 203-2025 solid-slab gaps.
 * C-7: two-way negative support moments are now designed (top steel). Eqs 6-7b/c
 *   (printed p.6-8) give ±M of equal magnitude at continuous edges.
 * C-8: one-way distribution (secondary) steel per 6-2-1-2-3 item 7 (printed p.6-7):
 *   >= 1/5 of the main steel and >= 4 bars/m.
 * Expected values hand-computed from the engine's K-method with the printed inputs.
 */
class ECPSlabSecondaryAndNegativeTest {

    private lateinit var slab: ECPSlab

    @Before
    fun setup() {
        slab = ECPSlab()
    }

    @Test
    fun `one-way strip returns distribution steel of one fifth of main with at least 4 bars per m`() {
        // fcu=25, fy=400, t=150, span=3000, Mu=12 kN.m/m:
        // d = 124, K = 0.03122, z(uncapped) = 119.50 but capped at 0.95d = 117.80
        // (ECP 203-2025 4-1-2-2-a, p.4-5) → As = 292.87 mm2/m (> min 225).
        // sec = As/5 = 58.6 -> 4 phi8/m = 201.1 mm2/m at spacing 250.
        val r = slab.designOneWaySlab(
            25.0, 400.0, 150.0, 3000.0, 12.0, 5.0, LoadCombination.DEAD_LIVE
        )
        assertEquals(292.87, r.requiredReinforcement, 0.5)
        assertEquals(201.06, r.secondaryReinforcement, 0.5)
        assertEquals(8.0, r.secondaryBarDiameter, 1e-9)
        assertEquals(250.0, r.secondaryBarSpacing, 1e-9)
    }

    @Test
    fun `two-way continuous edges get designed top steel for the negative moment`() {
        // a=4000, b=5000 (r=1.25): alpha=0.475, beta=0.224 (Eq 6-8, printed 6-8).
        // Short direction continuous both sides: d=12, M = ±0.475/12·w·a² = ±6.333 kN.m/m.
        // Top strip As = 149.7 -> min steel 225 governs.
        // Long direction simply supported both sides: d=8, no negative -> no top strip.
        val supports = SlabSupportConditions(
            EdgeCondition.CONTINUOUS, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.CONTINUOUS, EdgeCondition.SIMPLY_SUPPORTED
        )
        val r = slab.designTwoWaySlab(
            25.0, 400.0, 150.0, 4000.0, 5000.0, supports, 10.0, LoadCombination.DEAD_LIVE
        )
        assertNotNull(r.shortDirectionTop)
        assertEquals(225.0, r.shortDirectionTop!!.requiredReinforcement, 0.5)
        assertNull(r.longDirectionTop)
        // Two-way strips carry main steel in both directions: no distribution field.
        assertEquals(0.0, r.shortDirection.secondaryReinforcement, 1e-9)
        assertTrue(r.isSafe)
    }

    @Test
    fun `two-way simply supported panel has no top strips`() {
        val supports = SlabSupportConditions(
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
            EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
        )
        val r = slab.designTwoWaySlab(
            25.0, 400.0, 150.0, 4000.0, 5000.0, supports, 10.0, LoadCombination.DEAD_LIVE
        )
        assertNull(r.shortDirectionTop)
        assertNull(r.longDirectionTop)
    }
}
