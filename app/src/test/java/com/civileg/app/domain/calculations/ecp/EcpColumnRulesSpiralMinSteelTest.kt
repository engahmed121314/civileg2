// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * ECP 203-2025 6-4-7 (أ-٢): a spiral column carries not less than 1.00% of the gross section or 1.20% of
 * the core bounded by the spiral, whichever is greater.
 *
 * Both cases are exercised, so the "whichever is greater" is measured rather than asserted: a normal cover where the
 * gross limit governs, and a thin cover where the core limit does. A rule that always returns the same one of the two
 * passes one of these and fails the other.
 */
class EcpColumnRulesSpiralMinSteelTest {

    private fun area(d: Double) = PI * d * d / 4.0

    @Test
    fun `gross section governs when the cover is normal`() {
        // D 600 with 40 mm cover: core 520 mm. 1.20% of the core is 2548 mm2, 1.00% of the gross is 2827 mm2.
        val ag = area(600.0)
        val ac = area(520.0)
        val min = EcpColumnRules.spiralMinSteelArea(ag, ac)
        assertEquals(0.010 * ag, min, 1e-9)
        assertTrue("the core limit must be the lower one here", 0.012 * ac < 0.010 * ag)
    }

    @Test
    fun `core governs when the cover is thin`() {
        // D 600 with 20 mm cover: core 560 mm. 1.20% of the core is 2956 mm2, 1.00% of the gross is 2827 mm2.
        val ag = area(600.0)
        val ac = area(560.0)
        val min = EcpColumnRules.spiralMinSteelArea(ag, ac)
        assertEquals(0.012 * ac, min, 1e-9)
        assertTrue("the gross limit must be the lower one here", 0.010 * ag < 0.012 * ac)
    }

    @Test
    fun `the spiral minimum is not the tied minimum`() {
        // The tied rule at the same section asks 0.80% of Ag = 2262 mm2; the spiral rule asks 2827 mm2. A spiral column
        // checked against the tied rule is under-checked, which is the gap this rule closes.
        val ag = area(600.0)
        val tied = EcpColumnRules.minSteelArea(requiredConcreteArea = ag, actualArea = ag, slender = false)
        val spiral = EcpColumnRules.spiralMinSteelArea(ag, area(520.0))
        assertEquals(0.0080 * ag, tied, 1e-9)
        assertTrue("the spiral minimum must exceed the tied minimum at this section", spiral > tied)
    }
}
