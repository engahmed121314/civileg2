package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The friction-class picker shows the class and the coefficient, in both languages, and the stored value stays the
 * identifier.
 *
 * Why the coefficient is pinned to the engine's source: the label carries a number, and a number in a string drifts
 * from the number in the code the first time one of them is edited. The test reads the engine's own table and asserts
 * the label ends with the same digits, so the page cannot print a coefficient the engine does not use.
 *
 * Why the descriptive gloss is asserted absent: a friction class names a surface preparation, and the wording for that
 * lives in AISC 360 Table J3.8, which the engine cites, or in a printed ECP friction table. Neither is available, so
 * the page prints the class and the coefficient and no description. The last assertion keeps a paraphrase from being
 * slipped back in without the source that would justify it.
 */
class SteelFrictionClassTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private val labels = mapOf(
        "CLASS_A" to "steel_friction_class_a",
        "CLASS_B" to "steel_friction_class_b",
        "CLASS_C" to "steel_friction_class_c"
    )

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    /** The coefficient the engine holds for a class, as written in its own table. */
    private fun engineCoefficient(cls: String): String? =
        Regex(""""$cls"\s+to\s+([0-9.]+)""")
            .find(res("main/java/com/civileg/app/domain/calculations/ecp/SteelConnectionDesign.kt")
                .readText(charset = Charsets.UTF_8))?.groupValues?.get(1)

    @Test
    fun everyClassShowsItsCoefficientInBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        labels.forEach { (cls, key) ->
            val coefficient = engineCoefficient(cls)
            assertTrue("$cls must have a coefficient in the engine's table", coefficient != null)
            val en = stringValue(values, key)
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values", en != null && en.isNotBlank())
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key must print the engine's coefficient $coefficient", en!!.endsWith(coefficient!!))
            assertTrue("$key's Arabic must print the same coefficient", ar!!.endsWith(coefficient))
            assertTrue("$key's Arabic must differ from its English", ar != en)
        }
    }

    @Test
    fun thePickerShowsTheLabelAndNeverTheIdentifier() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        labels.values.forEach { key ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
        }
        // The field was bound to the state, which is the identifier. The display path is the label now.
        assertFalse("the field prints the identifier again", page.contains("value = frictionClass,"))
        assertTrue("the field resolves the label", page.contains("value = frictionClassLabel(frictionClass)"))
        assertTrue("the menu resolves the same label", page.contains("text = { AppText(frictionClassLabel(cls)) }"))
        // The identifier is still what the design stores and what the engine is given.
        assertTrue("the state keeps the identifier",
            page.contains("var frictionClass by remember { mutableStateOf(\"CLASS_A\") }"))
    }

    @Test
    fun noDescriptiveGlossIsPrinted() {
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        labels.values.forEach { key ->
            val ar = stringValue(arabic, key) ?: ""
            val en = stringValue(values, key) ?: ""
            assertFalse("$key must not carry a surface description in Arabic", ar.contains("سطح") || ar.contains("مجلفن"))
            assertFalse("$key must not carry a surface description in English",
                en.contains("clean") || en.contains("galvanized") || en.contains("blast"))
        }
    }
}
