package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A case whose missing piece would make the number invalid is refused with its reason; a page that only
 * leaves out a deliverable says what it leaves out and still shows its result. Neither says "not assessed".
 */
class WaffleRefusalAndScopeTest {
    private fun input(case: SupportCase, code: DesignCode) = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0, ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0, columnWidth = 400.0,
        fcu = 25.0, fy = 360.0, liveLoad = 3.0, deadLoad = 4.0, clearCover = 25.0, designCode = code, supportCase = case
    )

    @Test
    fun `ECP slab on columns is refused with the reason, and no hedge wording`() {
        val r = ECPWaffleSlabDesign().design(input(SupportCase.ON_COLUMNS, DesignCode.ECP))
        assertTrue(r.refusalReason!!.contains("drop panel and a flat-slab analysis"))
        assertTrue(r.verdict.startsWith("Not designed: slab carried directly on columns"))
        // A none {} over the warnings is true of an empty list, and the refusal is the one path that always writes a
        // warning: WaffleSlabDesign.kt:214 returns warnings = listOf("Not designed: $reason").
        assertTrue("the refusal must carry its warning: ${r.warnings}", r.warnings.isNotEmpty())
        assertFalse(r.warnings.any { it.contains("NOT ASSESSED", ignoreCase = true) })
        assertFalse(r.verdict.contains("NOT ASSESSED", ignoreCase = true))
    }

    @Test
    fun `SBC and ACI page states what it produces and leaves out, with no hedge wording`() {
        val r = ACIWaffleSlabDesign().design(input(SupportCase.ON_BEAMS, DesignCode.ACI))
        assertTrue(r.warnings.any { it.startsWith("Checks run: geometry limits and topping temperature steel") })
        assertTrue(r.verdict.startsWith("Nothing on this page's own checks failed") || r.verdict.startsWith("FAIL"))
        assertFalse(r.warnings.any { it.contains("NOT ASSESSED", ignoreCase = true) })
        assertFalse(r.verdict.contains("NOT ASSESSED", ignoreCase = true))
        assertFalse(r.verdict.contains("pass", ignoreCase = true))
    }

    @Test
    fun `the advanced waffle result states that no rib reinforcement is designed, and names the analysis it needs`() {
        // The advanced page used to render geometry checks and an optional section card and nothing about rib steel:
        // a page with no rib row reads as a page whose ribs need none. The statement is the result's, so the page,
        // the notes and any later surface print the same sentence.
        val slab = SlabType.Waffle(
            totalThickness = 400.0, ribWidth = 120.0, ribDepth = 325.0, ribSpacing = 600.0,
            shortSpan = 6.0, longSpan = 6.0,
            supportConditions = SlabSupportConditions(
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
            )
        )
        listOf(false, true).forEach { aci ->
            val r = SBCWaffleReview.advanced(slab, 25.0, 360.0, aci)
            val statement = r.warnings.firstOrNull { it.startsWith("Rib reinforcement: ") }
            assertTrue("the rib statement must lead the warnings, aci=$aci: ${r.warnings}", statement != null)
            // It names both halves: the check the page does run, and the analysis it does not, by the printed clause
            // numbers. The shear check can be on the same page, so a statement naming only the absence would leave a
            // reader reconciling the two.
            assertTrue(statement!!, statement.contains("rib shear check runs"))
            assertTrue(statement, statement.contains("no rib bar is selected"))
            assertTrue(statement, statement.contains("8.10.2"))
            assertTrue(statement, statement.contains("8.11"))
            // And it is a statement, not a hedge word the app forbids.
            assertFalse(statement.contains("NOT ASSESSED", ignoreCase = true))
        }
        // The Arabic twin says the same thing and carries the same two clause numbers.
        assertTrue(SBCWaffleReview.RIB_NOT_DESIGNED_AR.contains("8.10.2"))
        assertTrue(SBCWaffleReview.RIB_NOT_DESIGNED_AR.contains("8.11"))
    }
}
