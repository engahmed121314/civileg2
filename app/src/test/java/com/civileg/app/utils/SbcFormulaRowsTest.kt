// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The SBC lane's Reference Equations rows, checked against the engine they describe and against the card they sit
 * on.
 *
 * Three rules: the rows are the five equations SBC301SeismicElf applies and nothing else, each renders on one line
 * at the width the card actually gets on a phone, and both lanes render through the same text style so the two
 * cards cannot drift into two registers.
 */
class SbcFormulaRowsTest {

    private val rows = SbcFormulaRows.rows()

    /**
     * The card on a 320dp phone: 320dp screen, 12dp page padding each side (AppDimens:101 below 360dp) gives a
     * 296dp card, and the card's Column pads 12dp each side, so the text has 272dp. FormulaItem sets 12sp in the
     * platform monospace, whose advance is 0.6 em = 7.2dp at that size, so a row fits while it is at most 37
     * characters. Both bounds are asserted: the character count is the one the code can see, the width is the one
     * the reader sees.
     */
    private val textWidthDp = 272.0
    private val dpPerChar = 7.2
    private val maxChars = (textWidthDp / dpPerChar).toInt()

    @Test
    fun `the rows are the five equations the SBC engine applies`() {
        assertEquals(
            listOf(
                "V = Cs W",
                "Cs = SDS / (R/Ie)",
                "Ta = Ct hn^x, T = Cu Ta",
                "Fx = wx hx^k / Σ(wi hi^k) × V",
                "Vx = Σ Fx"
            ),
            rows
        )
    }

    @Test
    fun `every row renders on one line at the card's width`() {
        for (row in rows) {
            assertTrue("$row is ${row.length} characters, over $maxChars", row.length <= maxChars)
            val widthDp = row.length * dpPerChar
            assertTrue("$row renders ${widthDp}dp wide, over ${textWidthDp}dp", widthDp <= textWidthDp)
        }
    }

    @Test
    fun `no row carries a clause, a label or a derivation`() {
        // The ECP card carries no clause on any of its five rows either: the clause lives on the result card, where
        // the engine's own reference line sits next to the number it produced.
        for (row in rows) {
            assertTrue("clause on '$row'", !row.contains("Eq ") && !Regex("""\b12-\d\d\b|\b12\.\d""").containsMatchIn(row))
            assertTrue("label on '$row'", !row.contains(":"))
            assertTrue("blank row", row.isNotBlank())
        }
    }

    @Test
    fun `no ECP formula appears on this lane`() {
        val forbidden = listOf("Sd(T", "Ct * H^0.75", "W * λ", "8-13", "Table B-1", "Table B-3", "λ")
        for (row in rows) {
            for (bad in forbidden) {
                assertTrue("ECP text '$bad' on the SBC card: '$row'", !row.contains(bad))
            }
        }
    }

    @Test
    fun `both lanes render through the same text style`() {
        val screen = screenSource()
        assertTrue(
            "the SBC rows do not go through FormulaItem",
            screen.contains("SbcFormulaRows.rows().forEach { FormulaItem(it) }")
        )
        // The ECP card prints Fb, not V: Eq. (8-16) is Fb = Sd(T1) x lambda x W / g, and Eq. (8-18) is the
        // floor force as a share of that Fb. The row that used to read "V = Sd(T1) x W" is gone because it was
        // not that equation: it carried the wrong symbol and it dropped lambda, which (8-16) defines as part of it.
        assertTrue(
            "the ECP rows are not all still there",
            listOf(
                "FormulaItem(stringResource(R.string.seismic_formula_period))",
                "FormulaItem(\"Fi = (Wi × hi) / Σ(Wj × hj) × Fb  (Eq. 8-18)\")",
                "FormulaItem(stringResource(R.string.seismic_formula_v))",
                "FormulaItem(stringResource(R.string.seismic_formula_mot))"
            ).all { screen.contains(it) }
        )
        assertTrue(
            "the row that dropped lambda is back on the card",
            !screen.contains("FormulaItem(\"V = Sd(T₁) × W\")")
        )
        assertTrue(
            "a floor force row still multiplies by V",
            !screen.contains("× hj) × V\")")
        )
        // The symbol and the correction factor are pinned on the printed row itself, in both languages, because a
        // row count is what let a wrong equation sit on this card: five rows were there, one of them was not (8-16).
        for (locale in listOf("values/strings.xml", "values-ar/strings.xml")) {
            val row = stringsSource(locale).substringAfter("name=\"seismic_formula_v\"").substringBefore("</string>")
            assertTrue("$locale: the base shear row does not print Fb: $row", row.contains("Fb = Sd(T1)"))
            assertTrue("$locale: the base shear row drops lambda: $row", row.contains("λ"))
        }
        assertEquals("one FormulaItem, one text style", 1, Regex("""private fun FormulaItem\(""").findAll(screen).count())
        // One function, one size, no lane inside it: both lanes' rows are drawn by the same FormulaItem, so the two
        // cards cannot end up in two registers.
        val formulaItem = screen.substringAfter("private fun FormulaItem(").substringBefore("\n}")
        assertTrue("FormulaItem's own size moved off 12sp", formulaItem.contains("fontSize = 12.sp"))
        assertTrue("FormulaItem branches on the lane", !formulaItem.contains("selectedCode"))
    }

    /** The screen's source, found from the repo root or from the app module, whichever this test runs under. */
    private fun screenSource(): String {
        val relative = "app/src/main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt"
        val candidates = listOf(File(relative), File("src/main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt"))
        val file = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("SeismicScreen.kt not found from " + File(".").absolutePath)
        return file.readText()
    }

    /** A strings file's source, found the same two ways as the screen. */
    private fun stringsSource(relative: String): String {
        val candidates = listOf(File("app/src/main/res/$relative"), File("src/main/res/$relative"))
        val file = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("$relative not found from " + File(".").absolutePath)
        return file.readText()
    }
}
