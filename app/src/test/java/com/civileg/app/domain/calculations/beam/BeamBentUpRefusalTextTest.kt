// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The refusal a beam page prints when a bent-up bar would not change the stirrup design.
 *
 * The sentence this replaces said "the stirrups alone carry the shear at the spacing the design adopts", and that was
 * true of every beam: the engine designs the stirrups for the whole Vu before it asks for a bent bar, so the stirrups
 * always carry it. It read as a reason and was a restatement of the premise. What decides the refusal is that the bar
 * cannot widen the stirrup spacing, and the sentence now says which of the two ways that happened.
 */
class BeamBentUpRefusalTextTest {

    private val circular = "stirrups alone carry the shear"

    @Test
    fun theRefusalNamesTheCodeMaximumWhenTheStirrupsAreAlreadyThere() {
        val text = BeamBentUpBars.stirrupsBuyNothing(
            stirrupDiaMm = 8.0, spacingMm = 200.0, maxSpacingMm = 200.0, carriedKn = 153.9, vuKn = 129.75
        )
        assertTrue(text, text.contains("widest spacing the code allows"))
        assertTrue(text, text.contains("200 mm maximum"))
        // The numbers the reader needs to check the claim are on the line.
        assertTrue(text, text.contains("153.9"))
        assertTrue(text, text.contains("129.8"))
        assertFalse(text, text.contains(circular))
    }

    /**
     * The residual case, and the reason the sentence is not one sentence: a spacing below the maximum is not at the
     * maximum, and saying it was would be a false reason for a true refusal. It happens when the shear the bars carry
     * does not move the stirrup design far enough to change the spacing it adopts.
     */
    @Test
    fun theRefusalDoesNotClaimTheMaximumWhenTheStirrupsAreBelowIt() {
        val text = BeamBentUpBars.stirrupsBuyNothing(
            stirrupDiaMm = 8.0, spacingMm = 150.0, maxSpacingMm = 200.0, carriedKn = 170.0, vuKn = 160.0
        )
        assertTrue(text, text.contains("any wider than 150 mm"))
        assertTrue(text, text.contains("allows 200 mm here"))
        assertFalse(text, text.contains("widest spacing the code allows"))
        assertFalse(text, text.contains(circular))
    }

    @Test
    fun bothRefusalsAreWordedInArabic() {
        val atMaximum = BeamBentUpBars.stirrupsBuyNothing(8.0, 200.0, 200.0, 153.9, 129.75)
        val belowMaximum = BeamBentUpBars.stirrupsBuyNothing(8.0, 150.0, 200.0, 170.0, 160.0)
        for (english in listOf(atMaximum, belowMaximum)) {
            val arabic = BeamNoteArabic.note(english)
            assertNotEquals("unworded, so the card would print English: $english", english, arabic)
            assertTrue("no Arabic in: $arabic", arabic!!.any { it.code in 0x0600..0x06FF })
        }
    }
}
