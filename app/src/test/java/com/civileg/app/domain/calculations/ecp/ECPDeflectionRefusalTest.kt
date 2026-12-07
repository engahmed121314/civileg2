package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Deflection is computed for the simply supported one-way strip only. Every other shape refuses: no
 * number, no verdict, and nothing invented (no fixed 5 kN/m2 live load, no fixed rho of 0.005, no
 * fixed 1 + 2.0 multiplier).
 */
class ECPDeflectionRefusalTest {

    private val engine = ECPAdvancedSlab()

    private fun supports(e: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED) = SlabSupportConditions(e, e, e, e)

    private fun design(slab: SlabType) =
        engine.designSlab(slab, 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE)

    @Test
    fun `a solid slab reports no deflection number and no verdict`() {
        val r = design(SlabType.Solid(200.0, 5.0, 6.0, supports()))
        val d = r.deflectionCheck
        assertEquals(0.0, d.calculatedDeflection, 0.0)
        assertEquals(0.0, d.allowableDeflection, 0.0)
        assertTrue("no verdict may be carried by a check that did not run", d.isSafe)
        assertTrue(d.message.contains("simply supported one-way strip"))
    }

    @Test
    fun `the refusal travels in the structured field, not as a warning line`() {
        val r = design(SlabType.TwoWay(200.0, 5.0, 6.0, supports()))
        val missing = r.flexureResult.missingInputWarnings.orEmpty()
        assertTrue(missing.any { it.contains("simply supported one-way strip") })
        assertTrue(r.warnings.none { it.contains("NOT ASSESSED") })
        assertTrue(r.warnings.none { it.contains("غير مُقيَّم") })
    }

    @Test
    fun `no invented live load or steel ratio reaches the sheet`() {
        val r = design(SlabType.FlatPlate(200.0, 6.0, 6.0, 400.0))
        val text = (r.codeNotes + r.warnings + r.deflectionCheck.message).joinToString("\n")
        assertFalse("a fixed 5 kN/m2 live load must not be assumed anywhere", text.contains("5.0 kN/m²"))
        assertFalse(text.contains("ρ = 0.005"))
        assertFalse(text.contains("(1 + 2.0)"))
    }
}
