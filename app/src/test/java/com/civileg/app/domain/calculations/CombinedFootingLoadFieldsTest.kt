package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FootingLoadInput
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The combined footing page asks for loads through two doors, dead and live, or a typed factored load with the service load
 * beside it. These tests pin the words that carry that: the six field labels in both languages, and the refusal a user gets
 * when he types a factored load alone.
 *
 * The labels are read as text, not through a resource table: a plain JVM test has none. This is the same route the app's
 * other string tests take, and it is why nothing here needs Robolectric.
 */
class CombinedFootingLoadFieldsTest {

    private val keys = listOf(
        "footing_dead1_label", "footing_live1_label", "footing_ps1_label",
        "footing_dead2_label", "footing_live2_label", "footing_ps2_label"
    )

    private fun resFile(path: String): File {
        // The test may run from the module directory or the repository root; find the file either way.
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
    fun theSixLoadFieldsAreLabelledInBothLanguages() {
        val english = stringsIn("src/main/res/values/strings.xml")
        val arabic = stringsIn("src/main/res/values-ar/strings.xml")
        for (key in keys) {
            assertTrue("$key is missing from values/strings.xml", english.containsKey(key))
            assertTrue("$key is missing from values-ar/strings.xml", arabic.containsKey(key))
            assertTrue("$key is blank in values/strings.xml", english.getValue(key).isNotBlank())
            assertTrue("$key is blank in values-ar/strings.xml", arabic.getValue(key).isNotBlank())
            assertNotEquals("$key is the English text in the Arabic file", english.getValue(key), arabic.getValue(key))
        }
    }

    @Test
    fun aTypedFactoredLoadWithoutItsServiceLoadIsRefusedInBothLanguages() {
        val message = try {
            FootingLoadInput.resolve(DesignCode.ECP, factoredKn = 1440.0)
            throw AssertionError("a typed factored load with no service load must be refused")
        } catch (e: IllegalArgumentException) {
            e.message ?: ""
        }
        assertTrue("the refusal must say the app will not divide: $message", message.contains("does not derive it by dividing"))
        assertTrue("the refusal must carry the Arabic twin: $message", message.contains("لا يقسم حملًا على معامل متوسط"))
        assertTrue("the refusal must name the field: $message", message.contains("serviceAxialLoad"))
    }
}
