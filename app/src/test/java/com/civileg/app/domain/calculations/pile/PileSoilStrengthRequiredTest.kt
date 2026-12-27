// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.pile

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A pile is designed from a soil strength, and the page accepts either one: a cohesive strength cu for a clay, a
 * friction angle phi for a sand. Neither is required on its own - a sand has cu = 0 by definition - so the refusal is
 * for the case where the design has neither, which is the case that used to reach the capacity with nothing to divide
 * by and print a utilization of 200 percent.
 */
class PileSoilStrengthRequiredTest {

    @Test
    fun `no soil strength is refused by every code rather than designed on`() {
        val none = PileInput(cu = 0.0, phi = 0.0)
        listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation()).forEach { engine ->
            val e = assertThrows(IllegalArgumentException::class.java) { engine.designPile(none) }
            val message = e.message ?: ""
            assertTrue(
                "the refusal must name the soil strength, not a parameter: $message",
                message.contains("soil strength", ignoreCase = true)
            )
        }
    }

    /**
     * The case a blanket "cu must be positive" guard would have broken: a sand, with no cohesion and a friction angle.
     * It must design, and it is here so that the refusal above cannot be widened without a test going red.
     */
    @Test
    fun `a sand with no cohesion and a friction angle still designs`() {
        val sand = PileInput(cu = 0.0, phi = 30.0)
        listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation()).forEach { engine ->
            val r = engine.designPile(sand)
            assertNotNull(
                "a cohesionless pile with phi 30 must design, not be refused for having no cohesion",
                r
            )
            assertTrue("the design must state a pile diameter", r.pileDiameterMm > 0.0)
        }
    }
}
