package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The calculation basis is a mapping of the record to labelled rows, so it can be checked without Compose. What this file pins: the
 * rows run from the inputs through the steps to the verdict, both directions appear, every value is left-to-right wrapped, no engine
 * note string reaches a row, and a refused result has no basis at all.
 */
class FootingBasisRowsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun footing() = engine.calculateFooting(
        CalculatorEngine.FootingType.ISOLATED, 1500.0, 30.0, 400.0, 200.0, 400.0, 400.0, DesignCode.ECP
    )

    @Test
    fun `rows run from the inputs through the steps to the verdict`() {
        val rows = footingBasisRows(footing(), null)
        assertTrue("the section is empty", rows.isNotEmpty())
        assertEquals("the verdict is not the last row", "Verdict", rows.last().labelEn)
        assertTrue("no derived step row", rows.any { !it.isInput })
    }

    @Test
    fun `both directions appear`() {
        val labels = footingBasisRows(footing(), null).map { it.labelEn }
        assertTrue("the first direction is missing", labels.any { it.contains("first direction") })
        assertTrue("the second direction is missing", labels.any { it.contains("second direction") })
    }

    @Test
    fun `every value is left to right wrapped`() {
        val rows = footingBasisRows(footing(), null)
        assertTrue("a value is not wrapped for left-to-right rendering", rows.all { it.value.startsWith("\u200E") && it.value.endsWith("\u200E") })
    }

    @Test
    fun `no engine note string reaches a row`() {
        val r = footing()
        val values = footingBasisRows(r, null).map { it.value }.toSet()
        assertTrue("an engine note string is printed in the section", r.codeNotes.none { note -> values.any { it.contains(note) } })
        assertTrue("an engine warning string is printed in the section", r.warnings.none { w -> values.any { it.contains(w) } })
    }

    @Test
    fun `a refused result has no basis`() {
        val refused = footing().copy(refusalReason = "refused / مرفوض")
        assertTrue("a refused design produced basis rows", footingBasisRows(refused, null).isEmpty())
    }
}
