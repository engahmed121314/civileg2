package com.civileg.app.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing sheet prints the minimum steel the DESIGN was sized against, not one it computes for itself.
 *
 * The design's minimum is max(Eq 4-9 on b x d, the ECP 6-7-1 item 2 section-area ratio on b x t). The sheet took only
 * the first term, so it printed a weaker requirement than the design met - and a mesh under the section-area floor
 * could be called OK against it. That is a wrong number on a deliverable, which is why it is fixed before the
 * two-direction half of the same row.
 */
class FootingSheetMinimumSourceTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        return tried.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
    }

    @Test
    fun `the sheet does not recompute a minimum of its own`() {
        val sheet = source("com/civileg/app/utils/ElementDxfDrawings.kt")
        assertFalse(
            "ElementDxfDrawings still recomputes a footing minimum from Eq 4-9 alone, which is weaker than the design's",
            sheet.contains("FootingMeshMinSteel.ecp(") || sheet.contains("FootingMeshMinSteel.sbc(")
        )
        assertTrue(
            "ElementDxfDrawings.footingSheet does not take the design's minimum",
            sheet.contains("minimumSteel: com.civileg.app.domain.calculations.base.MinimumSteel")
        )
    }

    @Test
    fun `the sheet is called with the result's own minimum`() {
        val vm = source("com/civileg/app/viewmodel/FootingViewModel.kt")
        assertTrue("FootingViewModel does not pass res.minimumSteel to the sheet", vm.contains("minimumSteel = res.minimumSteel"))
        val engine = source("com/civileg/app/domain/calculations/utils/CalculatorEngine.kt")
        assertTrue("CalculatorEngine.FootingResult does not carry the minimum", engine.contains("val minimumSteel: com.civileg.app.domain.calculations.base.MinimumSteel"))
        assertTrue("the isolated result does not echo the engine's minimum", engine.contains("minimumSteel = res.minimumSteel"))
    }
}
