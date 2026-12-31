package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The three snackbar strings on the seismic page, and the code designations that stay Latin inside them.
 *
 * These are screen-only by the test that decides the class: none of them is passed to a drawing or an exporter. The
 * refusal sentence is thrown from a coroutine, where stringResource cannot be called, so it goes through
 * LocaleHelper.text, which is the app's existing mechanism for a string composed outside a composable scope.
 *
 * The code designations stay exactly as the code writes them - SBC 301-CR-2018, SBC 301 - in both languages. A
 * translated code name is a name no engineer would search for.
 */
class SeismicScreenStringsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun page(): String =
        res("main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt").readText(charset = Charsets.UTF_8)

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun theErrorPrefixIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        assertEquals("the English prefix must read as it did", "Error:", stringValue(values, "seismic_error_prefix"))
        val ar = stringValue(arabic, "seismic_error_prefix")
        assertTrue("the Arabic prefix is missing", ar != null && ar.isNotBlank())
        assertTrue("the Arabic prefix must differ", ar != "Error:")
        assertTrue("the snackbar must use the resource", page().contains("stringResource(R.string.seismic_error_prefix)"))
        assertFalse("the hardcoded prefix is back", page().contains("showSnackbar(\"Error: "))
    }

    @Test
    fun theRefusalNamesTheCodeInLatinAndTheSentenceInArabic() {
        val p = page()
        // The English sentence stays, as the English half of the pair. What must not come back is the throw that
        // carries it alone, which is what an Arabic reader saw before.
        assertFalse("the refusal is thrown as an English-only literal again",
            p.contains("IllegalArgumentException(\"This page applies SBC 301-CR-2018"))
        assertTrue("the refusal must go through LocaleHelper.text", p.contains("LocaleHelper.text("))
        val arabicSentence = Regex("""LocaleHelper\.text\(\s*"([^"]+)"""").findAll(p)
            .map { it.groupValues[1] }.firstOrNull { it.contains("SBC") }
        assertTrue("the refusal must carry an Arabic half that names the code", arabicSentence != null)
        assertTrue("the Arabic half keeps the code designation", arabicSentence!!.contains("SBC 301-CR-2018"))
        assertTrue("the Arabic half keeps the code to select", arabicSentence.contains("SBC 301"))
    }

    @Test
    fun theFallbackIsNotAnEnglishLiteral() {
        val p = page()
        assertFalse("the fallback is an English literal again", p.contains("?: \"Calculation failed\""))
        assertEquals("both fallbacks must go through LocaleHelper.text", 2,
            Regex("""e\.message \?: LocaleHelper\.text\("فشل الحساب", "Calculation failed"\)""").findAll(p).count())
    }
}
