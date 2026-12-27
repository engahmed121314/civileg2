// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.SupportCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.calculations.sbc.SBCSlab
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression tests for Worker C audit fixes on SBCSlab (SBC 304-CR-2018).
 * Hand-computed expectations from printed pages:
 *  - Table 7.6.1.1 (printed p.48): 0.0020Ag for fy<420; max(0.0018x420/fy, 0.0014)Ag for fy>=420
 *  - 7.3.1.1.1 (printed p.43): Table 7.3.1.1 thickness x (0.4 + fy/700) for fy != 420
 */
class SBCSlabFixAuditCTest {

    private val engine = SBCSlab()

    @Test
    fun minSteel_lowGradeFy_uses0020Gross() {
        // fy=280 < 420 -> 0.0020 * 1000 * 140 = 280 mm2/m (seed case)
        val r = engine.designOneWaySlab(30.0, 280.0, 140.0, 4000.0, 0.5, 0.0, LoadCombination.DEAD_LIVE)
        assertEquals(280.0, r.requiredReinforcement, 1.0)
    }

    @Test
    fun minSteel_grade420_uses0018Gross() {
        // fy=420 -> 0.0018 * 1000 * 140 = 252 mm2/m
        val r = engine.designOneWaySlab(30.0, 420.0, 140.0, 4000.0, 0.5, 0.0, LoadCombination.DEAD_LIVE)
        assertEquals(252.0, r.requiredReinforcement, 1.0)
    }

    @Test
    fun minSteel_highGradeFy_usesTableInterpolation() {
        // fy=500 -> max(0.0018*420/500, 0.0014) = 0.001512 -> * 1000 * 140 = 211.7 mm2/m
        val r = engine.designOneWaySlab(30.0, 500.0, 140.0, 4000.0, 0.5, 0.0, LoadCombination.DEAD_LIVE)
        assertEquals(211.7, r.requiredReinforcement, 1.0)
    }

    @Test
    fun thicknessFactor_fy520_increases() {
        // span 4000 simply supported -> L/20 = 200; x (0.4 + 520/700) = 228.6
        val r = engine.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 520.0, 500.0, false)
        assertEquals(228.6, r.requiredThickness, 0.5)
    }

    @Test
    fun thicknessFactor_fy420_unchanged() {
        val r = engine.checkSlabThickness(4000.0, SupportCondition.SIMPLY_SUPPORTED, 420.0, 500.0, false)
        assertEquals(200.0, r.requiredThickness, 0.5)
    }
}
