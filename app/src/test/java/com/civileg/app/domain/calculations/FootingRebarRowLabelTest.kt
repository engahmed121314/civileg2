// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The footing page no longer takes a bar diameter or a spacing: the engine selects both from its own layout and the
 * result card prints them. This pins the label of that row in both languages, and pins that the two inputs are gone
 * from the page source, so the control that mostly did nothing cannot come back quietly.
 *
 * The strings are read as text, not through a resource table: a plain JVM test has none. This is the route the app's
 * other string tests take, and it is why nothing here needs Robolectric.
 */
class FootingRebarRowLabelTest {

    private fun resFile(path: String): File {
        val candidates = listOf(File(path), File("app/$path"), File("../app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
    }

    private fun stringsIn(path: String): Map<String, String> {
        val text = resFile(path).readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun theSelectedRebarRowIsLabelledInBothLanguages() {
        val english = stringsIn("src/main/res/values/strings.xml")
        val arabic = stringsIn("src/main/res/values-ar/strings.xml")
        assertTrue("footing_rebar_selected is missing from values/strings.xml", english.containsKey("footing_rebar_selected"))
        assertTrue("footing_rebar_selected is missing from values-ar/strings.xml", arabic.containsKey("footing_rebar_selected"))
        assertTrue("the English label is blank", english.getValue("footing_rebar_selected").isNotBlank())
        assertTrue("the Arabic label is blank", arabic.getValue("footing_rebar_selected").isNotBlank())
        assertNotEquals(
            "the Arabic label repeats the English one",
            english.getValue("footing_rebar_selected"),
            arabic.getValue("footing_rebar_selected")
        )
    }

    @Test
    fun thePageTakesNoBarDiameterOrSpacing() {
        val screen = resFile("src/main/java/com/civileg/app/ui/compose/screens/FootingScreen.kt").readText()
        assertTrue(
            "the page offers a bar diameter input again",
            !screen.contains("ValidatedNumberField(form, \"barDiameter\"")
        )
        assertTrue(
            "the page offers a bar spacing input again",
            !screen.contains("ValidatedNumberField(form, \"barSpacing\"")
        )
        assertTrue(
            "the result card no longer prints the selected rebar",
            screen.contains("R.string.footing_rebar_selected")
        )
    }
}
