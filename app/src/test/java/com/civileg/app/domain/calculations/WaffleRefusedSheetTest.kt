// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slabs page drew a waffle sheet for a design the engine refused: the ECP waffle engine refuses a slab carried
 * directly on columns, and the page drew the member anyway, so a refusal reached the engineer as a drawing of a
 * slab nobody designed. The sheet and the DXF now stand behind the engine's own assessment, and the reason the
 * engine gave takes their place.
 *
 * The first two cases prove the state the gate keys on, on the engine the page calls: a refused waffle carries no
 * checks to draw and a reason to print, and a designed one still carries its checks, so the gate cannot hide a
 * sheet that has a design behind it.
 */
class WaffleRefusedSheetTest {

    private fun design(case: WaffleSlabDesign.SupportCase, live: Double) =
        ECPWaffleSlabDesign().design(
            WaffleSlabDesign.WaffleSlabInput(
                lx = 6000.0, ly = 6000.0, ribSpacing = 600.0, ribWidth = 150.0,
                ribHeight = 220.0 - 50.0, toppingThickness = 50.0,
                solidHeadSize = 500.0, columnWidth = 500.0,
                fcu = 30.0, fy = 360.0, liveLoad = live, deadLoad = 4.0,
                designCode = DesignCode.ECP, supportCase = case
            )
        )

    @Test
    fun `a refused waffle carries no design and a reason to print`() {
        // The case the slabs page asks for: carried directly on columns.
        val r = design(WaffleSlabDesign.SupportCase.ON_COLUMNS, 3.0)
        assertTrue("the case has to refuse, or this test proves nothing", r.refusalReason != null)
        assertTrue("a refusal has no checks, so there is nothing for a sheet to report", r.safetyChecks.isEmpty())
        assertTrue(
            "the reason has to be printable where the sheet was: ${r.warnings}",
            r.warnings.any { it.startsWith("Not designed: ") }
        )
    }

    @Test
    fun `a designed waffle still carries the checks its sheet reports`() {
        // The case the reference covers. A failing design is still a design and must still draw.
        val r = design(WaffleSlabDesign.SupportCase.ON_BEAMS, 3.0)
        assertNull("the designed case must not refuse", r.refusalReason)
        assertTrue("a designed waffle carries checks", r.safetyChecks.isNotEmpty())
    }

    @Test
    fun `the page does not offer a waffle it can only refuse, and still opens one a project saved`() {
        val screen = java.io.File("src/main/java/com/civileg/app/ui/compose/screens/SlabScreen.kt").readText()
        assertTrue(
            "the type list no longer offers the waffle",
            screen.contains(".filter { it.designedBySlabEngine && it != CalculatorEngine.SlabType.WAFFLE }")
        )
        assertTrue(
            "a disabled row says where the waffle is designed",
            screen.contains("R.string.slab_waffle_redirect") && screen.contains("enabled = false")
        )
        // A saved project still opens: the selector prints the type it holds, never an entry from the offered list,
        // so a waffle row that is no longer offered still names itself and still reaches the refusal branch above.
        assertTrue("the selector shows the type it holds", screen.contains("value = selectedType.displayName"))
        assertTrue(
            "and never looks its value up in the offered list",
            !screen.contains("values().filter { it.designedBySlabEngine") ||
                !screen.contains("first { it == selectedType }")
        )
        val en = java.io.File("src/main/res/values/strings.xml").readText()
        val row = Regex("""<string name="slab_waffle_redirect">([^<]*)</string>""").find(en)?.groupValues?.get(1)
            ?: error("the disabled row has no English text")
        assertEquals(
            "the row names the page by the name on it",
            "Waffle is designed on the Waffle Slab Design page, where the support case is chosen", row
        )
        assertTrue("the row carries no number", row.none { it.isDigit() })
        val ar = java.io.File("src/main/res/values-ar/strings.xml").readText()
        assertTrue(
            "the row is not English-only",
            ar.contains("""<string name="slab_waffle_redirect">""")
        )
    }

    @Test
    fun `the sheet and the export are gated on the engine's assessment`() {
        val screen = java.io.File("src/main/java/com/civileg/app/ui/compose/screens/SlabScreen.kt").readText()
        assertEquals(
            "both waffle drawing call sites are gated on a design the engine attempted", 2,
            Regex("""if \(res\.assessment == CalculatorEngine\.SlabAssessment\.NOT_ATTEMPTED\) \{""")
                .findAll(screen).count()
        )
        assertEquals(
            "and both print the engine's reason where the sheet was", 2,
            Regex("""WaffleRefusalNote\(res\.warnings\)""").findAll(screen).count()
        )
        assertTrue(
            "the note reads the engine's own refusal line",
            screen.contains("""startsWith("Not designed: ")""")
        )
        val vm = java.io.File("src/main/java/com/civileg/app/viewmodel/SlabViewModel.kt").readText()
        assertTrue(
            "the DXF build refuses a waffle nobody designed",
            vm.contains(
                "res.type == CalculatorEngine.SlabType.WAFFLE && res.assessment == " +
                    "CalculatorEngine.SlabAssessment.NOT_ATTEMPTED"
            )
        )
        assertTrue(
            "and the export says why instead of failing silently",
            vm.contains("""it.startsWith("Not designed: ")""")
        )
    }
}
