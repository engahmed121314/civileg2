package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The formula lines that name a quantity are Arabic on the Arabic page, and the statement they make does not move.
 *
 * The rule these five lines are cut against: symbols stay Latin (Fw, FEXX, Aw, phi, the numbers, the operators), a
 * quantity name is Arabic, and a quantity name is spelled the same way everywhere it appears on the sheet. So throat is
 * سُمك الحلق in the capacity identity and in the throat line below it, and this test asserts the two occurrences are
 * byte-identical, because the failure mode is a second translation of the same word two lines apart.
 *
 * The numbers are the statement. A translator who tidies 0.707, or turns a multiplication into a word, has changed what
 * the engineer reads, so each Arabic line must carry the same digits in the same order as its English line, and the
 * operators must survive.
 */
class SteelFormulaLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    /** English line as the page printed it, to the key that now carries it. %1$s is the engine's value. */
    private val formulas = mapOf(
        "Interaction: (Vu/φVn)² + (Tu/φTn)² ≤ 1.0" to "steel_formula_interaction",
        "φRn = φ × Fw × Aw = 0.75 × Fw × throat × length" to "steel_formula_weld_capacity",
        "Fw = 0.60 × FEXX (electrode tensile strength)" to "steel_formula_weld_strength",
        "Throat = 0.707 × weld size = %1\$s mm" to "steel_formula_throat",
        "Pocket depth = 1.5 × bolt diameter + 50 mm" to "steel_formula_pocket_depth"
    )

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    private fun numbers(s: String): List<String> = Regex("""[0-9]+(?:\.[0-9]+)?""").findAll(s).map { it.value }.toList()

    @Test
    fun everyFormulaIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        formulas.forEach { (english, key) ->
            assertEquals("$key must carry the line the page printed", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
        }
    }

    @Test
    fun theArabicLineCarriesTheSameNumbersInTheSameOrder() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        formulas.forEach { (english, key) ->
            val en = stringValue(values, key)!!
            val ar = stringValue(arabic, key)!!
            assertEquals("$key must not move a number", numbers(en), numbers(ar))
            listOf("×", "≤", "+", "φ").filter { en.contains(it) }.forEach { op ->
                assertTrue("$key must keep the operator $op", ar.contains(op))
            }
        }
    }

    @Test
    fun aQuantityNameIsSpelledTheSameWayEverywhereItAppears() {
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        val throatInIdentity = stringValue(arabic, "steel_formula_weld_capacity")!!
        val throatInLine = stringValue(arabic, "steel_formula_throat")!!
        val word = "سُمك الحلق"
        assertTrue("the capacity identity must name the throat in Arabic", throatInIdentity.contains(word))
        assertTrue("the throat line must name the throat in Arabic", throatInLine.contains(word))
        // Identical, not merely similar: a second translation of the same word is the failure this guards.
        assertEquals("the identity must use the same word", word,
            throatInIdentity.substringAfterLast("× Fw × ").substringBefore(" ×"))
        assertEquals("the throat line must use the same word", word, throatInLine.substringBefore(" ="))
    }

    @Test
    fun thePageUsesTheResourcesAndHoldsNoFormulaLiteralForThem() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        formulas.forEach { (english, key) ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
            val literal = english.replace("%1\$s", "\${String.format(\"%.2f\", throat)}")
            assertFalse("the formula is back as a literal: $literal", page.contains(literal))
        }
        assertTrue("the throat line still prints the engine's value",
            page.contains("stringResource(R.string.steel_formula_throat, String.format(\"%.2f\", throat))"))
    }
}
