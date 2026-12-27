// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The strength fields on the raft and strap pages are labelled from the string resources, in both languages.
 *
 * Both pages printed the English literal "fcu (MPa)" and "fy (MPa)" inside an otherwise Arabic card, so an Arabic
 * reader met English on the two fields that decide the whole design. The labels now come from the resources the app
 * already holds for this pair of fields (steel_fcu_mpa / steel_fy_mpa, which carry Arabic twins), so the screens hold
 * no user-visible English of their own.
 *
 * The strings are read as text, not through a resource table: a plain JVM test has none. This is the route the app's
 * other string tests take.
 */
class StrengthFieldLabelsTest {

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
    fun bothStrengthLabelsExistInBothLanguages() {
        val english = stringsIn("src/main/res/values/strings.xml")
        val arabic = stringsIn("src/main/res/values-ar/strings.xml")
        listOf("steel_fcu_mpa", "steel_fy_mpa").forEach { key ->
            assertTrue("$key is missing from values/strings.xml", english.containsKey(key))
            assertTrue("$key is missing from values-ar/strings.xml", arabic.containsKey(key))
            assertTrue("$key is blank in English", english.getValue(key).isNotBlank())
            assertTrue("$key is blank in Arabic", arabic.getValue(key).isNotBlank())
            assertNotEquals("$key repeats the English text in Arabic", english.getValue(key), arabic.getValue(key))
        }
    }

    @Test
    fun theRaftAndStrapPagesHoldNoStrengthLabelOfTheirOwn() {
        listOf(
            "src/main/java/com/civileg/app/ui/compose/screens/RaftFoundationScreen.kt",
            "src/main/java/com/civileg/app/ui/compose/screens/StrapFootingScreen.kt"
        ).forEach { path ->
            val source = resFile(path).readText()
            assertFalse("$path prints the English fcu label again", source.contains("\"fcu (MPa)\""))
            assertFalse("$path prints the English fy label again", source.contains("\"fy (MPa)\""))
        }
    }
}
