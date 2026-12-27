package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP minimum shear reinforcement is 0.4·b/fy, and the helper now returns that.
 *
 * It divided by a further 1.7, with the comment that the extra factor was "conservative" for gamma_s. It is the
 * opposite: this is a minimum AREA, so dividing it lowers the floor and asks for 59 per cent of the steel the rule asks
 * for. The partial factor is already inside the 0.4 the rule is written with, and no clause divides the minimum.
 *
 * This helper has no caller today - nothing in the app computes a stirrup minimum through it - so there is no page to
 * test through and this pins the helper itself. That is also why the defect was harmless in effect and still worth
 * fixing: a correct-looking helper with a wrong constant is what the next caller wires up.
 */
class MinShearReinforcementRatioTest {

    private val provisions = CodeProvisions

    @Test
    fun `the ECP minimum is 0_4 b over fy and nothing divides it`() {
        val ratio = provisions.minShearReinforcementRatio(DesignCode.ECP, b = 1000.0, fcu = 30.0, fy = 400.0)
        assertEquals("0.4 x 1000 / 400", 1.0, ratio, 1e-12)
        assertTrue(
            "the 1.7 that used to divide this asked for ${"%.4f".format(1.0 / 1.7)} mm2/mm, 59 per cent of the rule",
            ratio > 1.0 / 1.7 + 1e-9
        )
    }

    @Test
    fun `the ECP minimum falls as fy rises, and it is the rule's own arithmetic`() {
        val at400 = provisions.minShearReinforcementRatio(DesignCode.ECP, b = 1000.0, fcu = 30.0, fy = 400.0)
        val at280 = provisions.minShearReinforcementRatio(DesignCode.ECP, b = 1000.0, fcu = 30.0, fy = 280.0)
        assertEquals("0.4 x 1000 / 280", 0.4 * 1000.0 / 280.0, at280, 1e-12)
        assertTrue("a lower grade asks for more steel", at280 > at400)
    }

    @Test
    fun `the ACI and SBC minimum is unchanged`() {
        // max(0.062 sqrt(f'c), 0.35) x b / fy with f'c = 0.8 fcu: 0.062 sqrt(24) = 0.3037, so 0.35 governs.
        val ratio = provisions.minShearReinforcementRatio(DesignCode.ACI, b = 1000.0, fcu = 30.0, fy = 400.0)
        assertEquals("0.35 x 1000 / 400", 0.875, ratio, 1e-12)
    }
}
