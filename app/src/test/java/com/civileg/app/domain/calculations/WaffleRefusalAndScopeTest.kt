package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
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
        // The sentence must not tell the engineer the code requires a structure it does not require. It names the
        // clause that makes this a flat-slab case and the family the page does not perform, and nothing else.
        val reason = r.refusalReason.orEmpty()
        assertFalse("the refusal claims a drop panel is required: $reason", reason.contains("drop panel", ignoreCase = true))
        assertTrue("the refusal does not name the clause that makes this a flat-slab case: $reason", reason.contains("6-2-2-6-3"))
        assertTrue("the refusal does not name the family the page does not perform: $reason", reason.contains("6-2-5-7"))
        assertTrue(r.verdict.startsWith("Not designed: slab carried directly on columns"))
        // A none {} over the warnings is true of an empty list, and the refusal is the one path that always writes a
        // warning: WaffleSlabDesign.kt:214 returns warnings = listOf("Not designed: $reason").
        assertTrue("the refusal must carry its warning: ${r.warnings}", r.warnings.isNotEmpty())
        assertFalse(r.warnings.any { it.contains("NOT ASSESSED", ignoreCase = true) })
        assertFalse(r.verdict.contains("NOT ASSESSED", ignoreCase = true))
    }

    @Test
    fun `the refusal has an Arabic twin that names the same two clauses and no drop panel`() {
        val src = java.io.File("src/main/java/com/civileg/app/domain/calculations/ecp/ECPWaffleSlabDesign.kt").readText()
        assertTrue("the refusal has no Arabic twin", src.contains("بلاطة محمولة مباشرة على الأعمدة"))
        assertTrue("the Arabic twin does not name 6-2-2-6-3", src.contains("6-2-2-6-3"))
        assertTrue("the Arabic twin does not name 6-2-5-7", src.contains("6-2-5-7"))
        assertFalse("the source still claims a drop panel is required", src.contains("drop panel"))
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
}
