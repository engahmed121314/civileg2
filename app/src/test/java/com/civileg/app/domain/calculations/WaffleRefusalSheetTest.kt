package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refused waffle case produces a reason and no sheet.
 *
 * The engine used to throw. The page had nothing to print and the caller could not tell a refusal from a crash,
 * so a case the reference does not cover reached the screen as a stack-trace-shaped line or as silence. The
 * refusal now travels as a sentence, in both languages, and nothing else: no check rows, no notes, no
 * reinforcement, no quantities, no drawing.
 */
class WaffleRefusalSheetTest {

    private val supports = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    /** Clear cover equal to the rib height: the input both pages used to throw on. */
    private val refusedInput = WaffleSlabDesign.WaffleSlabInput(
        clearCover = 300.0,
        supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
    )

    @Test
    fun `a refused input returns the reason in both languages instead of throwing`() {
        val r = SBCWaffleSlabDesign().design(refusedInput)
        assertNotNull(r.refusalReason)
        assertNotNull(r.refusalReasonAr)
        assertTrue(r.refusalReason!!.contains("Clear cover"))
        assertTrue(r.refusalReasonAr!!.contains("الغطاء"))
        assertEquals("Not designed: ${r.refusalReason}", r.verdict)
        assertNotNull(r.verdictAr)
    }

    @Test
    fun `a refused design has no sheet and no rows, notes or quantities`() {
        val r = SBCWaffleSlabDesign().design(refusedInput)
        assertTrue(r.safetyChecks.isEmpty())
        assertTrue(r.codeNotes.isEmpty())
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertEquals(0.0, r.steelWeight, 0.0)
        assertEquals(0.0, r.cost, 0.0)
        assertFalse(r.assessed)
        assertFalse(r.hasFailedChecks)
    }

    @Test
    fun `the ACI page refuses the same input the same way`() {
        val r = ACIWaffleSlabDesign().design(refusedInput)
        assertNotNull(r.refusalReason)
        assertNotNull(r.refusalReasonAr)
        assertTrue(r.safetyChecks.isEmpty())
        assertTrue(r.codeNotes.isEmpty())
    }

    @Test
    fun `a refused advanced review carries no reinforcement and no quantities`() {
        val slab = SlabType.Waffle(350.0, 150.0, 300.0, 600.0, 6.0, 7.5, supports)
        val r = SBCWaffleReview.advanced(slab, 0.0, 400.0)
        assertTrue(r.waffleReview!!.refused)
        assertTrue(r.waffleReview!!.geometryChecks.isEmpty())
        assertTrue(r.codeNotes.isEmpty())
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertEquals(0.0, r.formworkArea, 0.0)
        assertEquals(0, r.reinforcementLayout.topBars.numberOfBars)
    }

    @Test
    fun `a computed review still carries its numbers`() {
        val slab = SlabType.Waffle(350.0, 150.0, 300.0, 600.0, 6.0, 7.5, supports)
        val r = SBCWaffleReview.evaluate(slab, 30.0, 400.0)
        assertFalse(r.refused)
        assertEquals(100.0, r.toppingMinMm2PerM, 1e-9)
        assertEquals(200.0, r.toppingMaxSpacingMm, 0.0)
    }
}
