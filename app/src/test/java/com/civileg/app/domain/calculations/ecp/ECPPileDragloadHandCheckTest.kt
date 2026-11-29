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
 * Default page inputs: BORED (alpha = 0.35, PILE-ALPHA-1: El-Leithy Deep Foundations p.40; was 0.5), D = 600 mm, L = 15 m, embedment 1.5 m, clay cu = 50 kPa.
 *   perimeter          = pi * 0.6              = 1.8849556 m
 *   compressible depth = 15 - 1.5              = 13.5 m
 *   unit friction      = alpha * cu = 0.35 * 50 = 17.5 kPa (<= 100 kPa cap, p.40); PILE-NSF-1 was 25.0, originally 36.52
 *   dragload           = 17.5 * 1.8849556 * 13.5 = 445.321 kN   (PILE-NSF-1: 636.172; original 929.229 kN)
 * The dragload stays below the positive shaft resistance 0.35 * 50 * 1.8849556 * 15 = 494.801 kN.
 */
class ECPPileDragloadHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun clayDragloadUsesAdhesionNotEffectiveStress() {
        val input = PileInput()
        val dragload = engine.calculateNegativeSkinFriction(input)
        assertEquals(445.321, dragload, 1e-2)
        val positive = engine.calculatePileCapacity(input).shaftResistance
        assertEquals(494.801, positive, 1e-2)
        assertTrue(dragload <= positive)
    }

    /** PILE-ALPHA-1: El-Leithy p.40, Fs = alpha * c_soil but not more than 100 kN/m2. BORED, cu 400: 0.35*400 = 140 -> 100. */
    @Test
    fun unitFrictionIsCappedAt100kPa() {
        val input = PileInput(cu = 400.0)
        // dragload = 100 * 1.8849556 * 13.5 = 2544.690 kN; positive shaft = 100 * 1.8849556 * 15 = 2827.433 kN
        assertEquals(2544.690, engine.calculateNegativeSkinFriction(input), 1e-2)
        assertEquals(2827.433, engine.calculatePileCapacity(input).shaftResistance, 1e-2)
    }
}
