package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The steel warehouse screens must not read a missing design as a pass.
 *
 * Both the frame visualiser and the shop drawing preview were told `isSafe = finalResult?.safetyStatus ?: true`, and the
 * visualiser's own signature defaulted `isSafe` to true. So before a design had run - or after a run that produced no
 * result - the frame was drawn in its passing colour and the shop drawing read as passing, for a design that did not
 * exist. A false verdict would have been the same lie pointing the other way, so the flag is now three-state: true, false,
 * and null for "no design has run", which draws the geometry in neutral grey and says so in words.
 *
 * The tests are source scans because the defect is a default and a fallback, and a default is invisible at runtime until
 * a caller forgets to pass anything.
 */
class SteelNoResultStateTest {

    private fun file(path: String): File {
        val candidates = listOf(File(path), File("app/$path"), File("../app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
    }

    private val screen = "src/main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt"

    @Test
    fun theTwoVerdictsAreThreeState() {
        val text = file(screen).readText()
        assertTrue(
            "SteelFrameVisualizer must take isSafe: Boolean? so no design is its own state",
            text.contains("isSafe: Boolean?,")
        )
        assertTrue(
            "a Boolean default of true on the visualiser is a pass claim whenever a caller forgets",
            !text.contains("isSafe: Boolean = true")
        )
    }

    @Test
    fun noCallerSpellsAMissingResultAsAPass() {
        val text = file(screen).readText()
        assertTrue(
            "a null result is being passed to a screen as a pass",
            !text.contains("?: true")
        )
    }

    @Test
    fun theThirdStateSaysSoInBothLanguages() {
        fun strings(path: String): Map<String, String> {
            val text = file(path).readText()
            return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(text)
                .associate { it.groupValues[1] to it.groupValues[2] }
        }
        val english = strings("src/main/res/values/strings.xml")
        val arabic = strings("src/main/res/values-ar/strings.xml")
        assertTrue("steel_no_design_yet missing in English", english.containsKey("steel_no_design_yet"))
        assertTrue("steel_no_design_yet missing in Arabic", arabic.containsKey("steel_no_design_yet"))
        assertNotEquals(
            "the Arabic third state repeats the English sentence",
            english.getValue("steel_no_design_yet"),
            arabic.getValue("steel_no_design_yet")
        )
    }
}
