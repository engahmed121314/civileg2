package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The language picker names each language in its own words, and only once.
 *
 * A reader who cannot read the app's current language has to find their own language in the list, so each option is
 * written the way that language writes itself: العربية and English. The rows already did that through the resources -
 * values-ar carries العربية for Arabic and English for English - but each row also printed a hardcoded English subtitle
 * underneath, so the Arabic page said العربية twice and the English page said Arabic twice. The subtitle is gone; the
 * resource wording is unchanged and this test pins it, because translating English to الإنجليزية would undo the
 * convention while looking like a fix.
 */
class SettingsLanguagePickerTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun eachLanguageIsNamedInItsOwnWords() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        assertEquals("Arabic must be named in Arabic", "العربية", stringValue(arabic, "language_arabic"))
        assertEquals("English must be named in English, in both locales", "English",
            stringValue(values, "language_english"))
        assertEquals("English must not be translated in values-ar", "English",
            stringValue(arabic, "language_english"))
    }

    @Test
    fun theRowsPrintOneNameEachAndNoHardcodedSubtitle() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SettingsScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertTrue("the Arabic row must keep its resource", page.contains("R.string.language_arabic"))
        assertTrue("the English row must keep its resource", page.contains("R.string.language_english"))
        assertFalse("the Arabic row prints a hardcoded English subtitle again", page.contains("subtitle = \"Arabic\""))
        assertFalse("the English row prints a hardcoded subtitle again", page.contains("subtitle = \"English\""))
    }
}
