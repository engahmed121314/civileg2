package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The same gate on the ACI caller: one review object, two labels, so a change proven on one caller is half-proven.
 *
 * This test asserts the behaviour the gate controls - the factor present when the geometry holds, absent and explained
 * when it does not - and deliberately does not assert a clause number for the ACI side: no ACI print is held here, so the
 * note's numbers are the ones the SBC text carries, and naming an ACI number would be inventing one.
 */
class SBCWaffleAciRibShearFactorTest {

    private val sup = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun waffle(totalThickness: Double) = SlabType.Waffle(
        totalThickness = totalThickness, ribWidth = 150.0, ribDepth = 200.0, ribSpacing = 600.0,
        shortSpan = 6.0, longSpan = 7.5, supportConditions = sup,
        analysisMomentKnMPerM = 25.0, adoptedEffectiveDepthMm = 260.0, adoptedSteelAreaMm2PerRib = 450.0,
        analysisShearKnPerM = 40.0
    )

    // The call as ACIAdvancedSlab writes it (ACIAdvancedSlab.kt:77): positional, aci flag last.
    private fun shear(totalThickness: Double) = SBCWaffleReview.advanced(waffle(totalThickness), 30.0, 420.0, true)

    @Test
    fun `the ACI caller takes the factor only where the geometry holds`() {
        val ok = shear(300.0)
        val fail = shear(600.0)
        assertTrue("the 1.1 note is missing on the ACI caller: ${ok.codeNotes.takeLast(4)}",
            ok.codeNotes.any { it.contains("Vc = 1.1 x least of Table 22.5.5.1") })
        assertEquals("the factor is exactly 1.1 on the ACI caller too", 1.1,
            ok.shearCheck.shearCapacity / fail.shearCheck.shearCapacity, 1e-9)
        val note = fail.codeNotes.firstOrNull { it.contains("Rib shear, 8.8.1.5") } ?: ""
        assertTrue("the failing ACI case has to say the factor was not taken: $note",
            note.contains("the 1.1 is NOT taken"))
        assertTrue("and name the condition that failed: $note", note.contains("8.8.1.3"))
    }
}
