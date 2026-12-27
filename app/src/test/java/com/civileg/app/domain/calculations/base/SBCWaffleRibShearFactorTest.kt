package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 8.8.1.5 factor is taken only where the conditions it rests on hold.
 *
 * 8.8.1.5 permits Vc as 1.1 times the 22.5 value, inside section 8.8, which is nonprestressed two-way joist systems.
 * 8.8.1.8 sends a system that does not satisfy 8.8.1.1 to 8.8.1.4 to a slabs-and-beams design. The note used to say the
 * 1.1 was taken because this is a two-way joist system even when the geometry checks on the same path failed, so the
 * sentence asserted a basis the data contradicted.
 *
 * The two slabs below differ in one input only, the total depth: 300 mm passes 8.8.1.3 (300 <= 3.5 x 150 = 525 mm) and
 * 600 mm fails it. Everything the shear arithmetic reads - rib width, spacing, d, As, Vu, Mu - is identical, so the
 * capacity differs by exactly the factor and nothing else.
 */
class SBCWaffleRibShearFactorTest {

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

    private fun shear(totalThickness: Double) = SBCWaffleReview.advanced(waffle(totalThickness), 30.0, 420.0)

    @Test
    fun `geometry that satisfies 8_8_1_2 to 8_8_1_4 gets the 1_1`() {
        val r = shear(300.0)
        assertTrue("the 1.1 note is missing: ${r.codeNotes.takeLast(4)}",
            r.codeNotes.any { it.contains("Vc = 1.1 x least of Table 22.5.5.1") })
        val phiOk = r.shearCheck.shearCapacity
        val phiFail = shear(600.0).shearCheck.shearCapacity
        assertEquals("the factor is exactly 1.1 and nothing else moved", 1.1, phiOk / phiFail, 1e-9)
    }

    @Test
    fun `a failing 8_8_1_3 takes the plain 22_5 value and the note names the condition and 8_8_1_8`() {
        val r = shear(600.0)
        val note = r.codeNotes.firstOrNull { it.contains("Rib shear, 8.8.1.5") } ?: ""
        assertTrue("the note has to say the factor was not taken: $note", note.contains("the 1.1 is NOT taken"))
        assertTrue("it has to name the condition that failed: $note", note.contains("8.8.1.3"))
        assertTrue("and the consequence: $note", note.contains("8.8.1.8"))
        assertEquals("no 1.1 in the capacity", shear(300.0).shearCheck.shearCapacity / 1.1,
            r.shearCheck.shearCapacity, 1e-9)
    }
}
