// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-NSF-1 hand check: negative skin friction in clay was 36.5 kPa of unit friction, above the pile's own
 * positive unit shaft resistance, because the adhesion factor was applied to the effective stress instead of
 * to cu.
 *
 * Default page inputs: BORED (alpha = 0.35, PILE-ALPHA-1: the design reference; was 0.5), D = 600 mm, L = 15 m, embedment 1.5 m, clay cu = 50 kPa.
 *   perimeter          = pi * 0.6              = 1.8849556 m
 *   settling depth     = entered as 13.5 m (PILE-NSF-5: the depth is an input now; the shaft above the tip
 *                        is 15 - 1.5 = 13.5 m, so the entered depth is used unchanged)
 *   unit friction      = alpha * cu = 0.35 * 50 = 17.5 kPa (<= 100 kPa cap); PILE-NSF-1 was 25.0, originally 36.52
 *   dragload           = 17.5 * 1.8849556 * 13.5 = 445.321 kN   (PILE-NSF-1: 636.172; original 929.229 kN)
 * The dragload stays below the positive shaft resistance 0.35 * 50 * 1.8849556 * 15 = 494.801 kN.
 */
class ECPPileDragloadHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun clayDragloadUsesAdhesionNotEffectiveStress() {
        val input = PileInput(settlingLayerDepth = 13.5)
        val dragload = engine.calculateNegativeSkinFriction(input)
        assertEquals(445.321, dragload, 1e-2)
        val positive = engine.calculatePileCapacity(input).shaftResistance
        assertEquals(494.801, positive, 1e-2)
        assertTrue(dragload <= positive)
    }

    /** PILE-ALPHA-1: the design reference, Fs = alpha * c_soil but not more than 100 kN/m2. BORED, cu 400: 0.35*400 = 140 -> 100. */
    @Test
    fun unitFrictionIsCappedAt100kPa() {
        val input = PileInput(cu = 400.0, settlingLayerDepth = 13.5)
        // dragload = 100 * 1.8849556 * 13.5 = 2544.690 kN; positive shaft = 100 * 1.8849556 * 15 = 2827.433 kN
        assertEquals(2544.690, engine.calculateNegativeSkinFriction(input), 1e-2)
        assertEquals(2827.433, engine.calculatePileCapacity(input).shaftResistance, 1e-2)
    }

    /**
     * PILE-NSF-2: the design reference sand: Fs = 0.3 * K_HC * sigma' (K_HC table 4-6, bored 0.7).
     * SAND, BORED, D 0.6, L 15, embedment 1.5 (compressible 13.5 m, mid 6.75 m), water table 5 m, gamma 18:
     * sigma' = 18*5 + (18-9.81)*1.75 = 104.3325 kPa; Fs = 0.3*0.7*104.3325 = 21.9098 kPa;
     * dragload = 21.9098 * 1.8849556 * 13.5 = 557.54 kN (was 0.7*104.3325*tan(0.67*30) = 26.73 kPa, 680.10 kN).
     */
    @Test
    fun sandDragloadUsesPointThreeKSigma() {
        val input = PileInput(soilType = com.civileg.app.domain.SoilType.SAND, settlingLayerDepth = 13.5)
        assertEquals(557.537, engine.calculateNegativeSkinFriction(input), 0.01)
    }
}
