package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.calculations.base.FootingThicknessRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The minimum-thickness row of the single-column footing page.
 *
 * ECP 203 6-7-1 item 5 sets the thickness at not less than 300 mm and not less than the smaller column dimension, and
 * ECP2025FootingRules.sizedThickness applies it before anything is designed. So the row cannot fail: it says which
 * bound set the section, and when the page's own starting depth was below that bound it says the design ran at the
 * minimum instead. The page collects no depth for this footing type, which is why the sentence names the page's start
 * and never an entered value.
 */
class FootingThicknessRowTest {

    @Test
    fun `both bounds are the thickness row and nothing else is`() {
        assertTrue(FootingThicknessRow.isThicknessRow(FootingThicknessRow.FLOOR_NAME))
        assertTrue(FootingThicknessRow.isThicknessRow(FootingThicknessRow.COLUMN_NAME))
        assertFalse(FootingThicknessRow.isThicknessRow("Soil Bearing"))
        assertFalse(FootingThicknessRow.isThicknessRow("Flexure Steel"))
        assertFalse("the ceiling row is not the thickness row", FootingThicknessRow.isThicknessRow(FootingBarSpacingCeiling.ROW_NAME))
    }

    @Test
    fun `the floor case names the minimum and its bound and claims no substitution`() {
        // 300 mm floor, page start 600: the start already meets the minimum, so nothing was substituted.
        val text = FootingThicknessRow.basisTextEn(placedMm = 600.0, minMm = 300.0, columnBound = false)
        assertTrue(text, text.contains("Governing minimum 300 mm"))
        assertTrue(text, text.contains("300 mm floor"))
        // The page start is named as the page's start, and nothing here sizes the thickness for shear.
        assertTrue(text, text.contains("the depth the page starts from"))
        assertTrue(text, text.contains("nothing here sizes the thickness for shear"))
        assertTrue("the sentence must say what decides sufficiency: $text", text.contains("punching shear row"))
        assertFalse("nothing was substituted, so nothing may say it was: $text", text.contains("below that minimum"))
    }

    @Test
    fun `a column above the page start says the design ran at the minimum and not at the start`() {
        // 700 mm column: the minimum is 700, the page starts at 600, so the design ran at 700 and not at 600.
        val text = FootingThicknessRow.basisTextEn(placedMm = 700.0, minMm = 700.0, columnBound = true)
        assertTrue(text, text.contains("Governing minimum 700 mm"))
        assertTrue(text, text.contains("smaller column dimension"))
        assertTrue(text, text.contains("ran at 700 mm and not at 600 mm"))
        assertTrue(text, text.contains("not a size found for shear"))
        assertTrue("the sentence must name what decides sufficiency: $text", text.contains("punching shear row"))
    }

    @Test
    fun `the page start is the depth the engine actually starts a single footing at`() {
        assertEquals(600.0, FootingThicknessRow.PAGE_START_DEPTH_MM, 1e-9)
        val engine = File(mainRoot(), "domain/calculations/utils/CalculatorEngine.kt").readText()
        assertTrue(
            "the engine must still start a single footing at the depth this row names, or the sentence names a number " +
                "nothing uses",
            engine.contains("combinedThickness else 600.0")
        )
    }

    @Test
    fun `no edition year and no printed page in the sentence`() {
        listOf(
            FootingThicknessRow.basisTextEn(600.0, 300.0, false),
            FootingThicknessRow.basisTextEn(700.0, 700.0, true)
        ).forEach { text ->
            // The rule is about edition years and printed page locators, not about the word "page": this sentence
            // says "the page starts from 600 mm" and that is prose, not a citation.
            listOf("2025", "2018", "2014", "edition").forEach { banned ->
                assertFalse("sentence carries '$banned': $text", text.contains(banned, ignoreCase = true))
            }
            assertFalse("sentence carries a page locator: $text", Regex("p\\.\\s*\\d").containsMatchIn(text))
        }
    }

    private fun mainRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/civileg/app"),
            File("app/src/main/java/com/civileg/app"),
            File("../app/src/main/java/com/civileg/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("source tree not found from " + File(".").absolutePath)
    }
}
