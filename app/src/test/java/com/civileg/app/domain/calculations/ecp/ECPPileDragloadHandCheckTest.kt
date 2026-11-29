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
 * Default page inputs: BORED (alpha = 0.5), D = 600 mm, L = 15 m, embedment 1.5 m, clay cu = 50 kPa.
 *   perimeter          = pi * 0.6              = 1.8849556 m
 *   compressible depth = 15 - 1.5              = 13.5 m
 *   unit friction      = alpha * cu = 0.5 * 50 = 25.0 kPa   (was 0.7 * 104.33 * 0.5 = 36.52 kPa)
 *   dragload           = 25.0 * 1.8849556 * 13.5 = 636.172 kN   (was 929.229 kN)
 * The dragload stays below the positive shaft resistance 0.5 * 50 * 1.8849556 * 15 = 706.858 kN.
 */
class ECPPileDragloadHandCheckTest {
    private val engine = ECPPileFoundation()

    @Test
    fun clayDragloadUsesAdhesionNotEffectiveStress() {
        val input = PileInput()
        val dragload = engine.calculateNegativeSkinFriction(input)
        assertEquals(636.172, dragload, 1e-2)
        val positive = engine.calculatePileCapacity(input).shaftResistance
        assertEquals(706.858, positive, 1e-2)
        assertTrue(dragload <= positive)
    }
}
