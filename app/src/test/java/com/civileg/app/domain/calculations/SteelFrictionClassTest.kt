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
 * Why the coefficients are pinned to the print and not only to the engine: the engine carried 0.35 for Class A and a
 * Class C at 0.40 while citing "AISC 360 Table J3.8". AISC 360-16 Section J3.8 - a section, not a table - prints
 * mu = 0.30 for Class A and mu = 0.50 for Class B, and defines no third class. The engine now matches that print, so
 * the numbers here are asserted against the clause and the absence of Class C is asserted too. If a later ECP 205
 * reading changes them, this test fails and the change is deliberate.
 *
 * Why the descriptive gloss is still asserted absent: a friction class names a surface preparation, and the wording for
 * that lives in the clause now in hand. Writing the gloss is its own deliberate change, not a side effect of a
 * coefficient correction, so the last assertion keeps a paraphrase from being slipped in unnoticed.
 */
class SteelFrictionClassTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private val labels = mapOf(
        "CLASS_A" to "steel_friction_class_a",
        "CLASS_B" to "steel_friction_class_b"
    )

    /** AISC 360-16 Section J3.8 prints these two values; they are the pin, not the engine's current output. */
    private val printedCoefficients = mapOf("CLASS_A" to "0.30", "CLASS_B" to "0.50")

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    /** The coefficient the engine holds for a class, as written in its own table. */
    private fun engineCoefficient(cls: String): String? =
        Regex(""""$cls"\s+to\s+([0-9.]+)""")
            .find(res("main/java/com/civileg/app/domain/calculations/ecp/SteelConnectionDesign.kt")
                .readText(charset = Charsets.UTF_8))?.groupValues?.get(1)

    @Test
    fun theEngineMatchesTheClauseItCites() {
        val engine = res("main/java/com/civileg/app/domain/calculations/ecp/SteelConnectionDesign.kt")
            .readText(charset = Charsets.UTF_8)
        printedCoefficients.forEach { (cls, printed) ->
            assertEquals("$cls must hold the coefficient AISC 360-16 J3.8 prints", printed, engineCoefficient(cls))
        }
        assertFalse("AISC 360-16 J3.8 defines no Class C", engine.contains("CLASS_C"))
        assertFalse("J3.8 is a section, not a table", engine.contains("Table J3.8"))
        assertTrue("the engine must cite the section", engine.contains("J3.8"))
        // An unknown class is refused, never replaced by another coefficient.
        assertTrue("an undefined class must be refused, not defaulted",
            engine.contains("FRICTION_COEFFICIENTS[frictionClass] ?: throw IllegalArgumentException"))
    }

    @Test
    fun anUndefinedClassHasItsOwnLabelInBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        assertTrue("values must carry the undefined-class label",
            stringValue(values, "steel_friction_class_unknown")?.contains("AISC 360-16 J3.8") == true)
        assertTrue("values-ar must carry the undefined-class label",
            stringValue(arabic, "steel_friction_class_unknown")?.contains("AISC 360-16 J3.8") == true)
        assertFalse("a Class C label must not survive", values.contains("steel_friction_class_c"))
        assertFalse("a Class C label must not survive in Arabic", arabic.contains("steel_friction_class_c"))
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertTrue("an unknown stored class must not be shown as Class A",
            page.contains("else -> R.string.steel_friction_class_unknown"))
        assertTrue("the picker offers the two classes the clause defines",
            page.contains("listOf(\"CLASS_A\", \"CLASS_B\").forEach { cls ->"))
    }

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
