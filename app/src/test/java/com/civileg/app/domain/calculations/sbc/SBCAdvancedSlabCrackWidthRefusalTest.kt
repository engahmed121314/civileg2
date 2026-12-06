package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC cantilever slab's crack width check had no guard on the section it was given. With an effective depth of
 * zero or less the Gergely-Lutz expression returns a negative width, and `width <= allowable` then reads as safe, so
 * the sheet carried a crack check that passed without a crack width ever being computed. At exactly zero it returned
 * an infinite width instead. The check is now refused by name, in the missing-input field the verdict readers use.
 *
 * 40 mm slab, coastal exposure (65 mm cover): d = 40 - 65 - 8 = -33 mm, which the page accepted.
 */
class SBCAdvancedSlabCrackWidthRefusalTest {

    private val engine = SBCAdvancedSlab()

    @Test
    fun aSlabWithNoEffectiveDepthRefusesTheCrackCheckByName() {
        val r = engine.designCantileverSlab(
            30.0, 420.0, 40.0, 1500.0, 3000.0, 10.0, SBCAdvancedSlab.ExposureClass.COASTAL
        )
        val refusal = (r.flexureResult.missingInputWarnings ?: emptyList())
            .firstOrNull { it.contains("crack width not computed") }
        assertNotNull("a crack width that cannot be computed must be refused by name", refusal)
        assertTrue(refusal!!, refusal.contains("d = -33.0 mm"))
        assertTrue(refusal, refusal.contains("8.7"))
        assertTrue("the refusal says what to do", refusal.contains("Increase the thickness"))
    }

    @Test
    fun aNormalCantileverStillComputesTheCrackWidth() {
        val r = engine.designCantileverSlab(
            30.0, 420.0, 200.0, 1500.0, 3000.0, 10.0, SBCAdvancedSlab.ExposureClass.NORMAL
        )
        val refusal = (r.flexureResult.missingInputWarnings ?: emptyList())
            .firstOrNull { it.contains("crack width not computed") }
        assertNull("a slab with a real effective depth is checked, not refused", refusal)
    }
}
