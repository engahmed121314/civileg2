package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The checks counter above the QC result list is a screen row, and on the Arabic page it reads Arabic.
 *
 * The two counts are numbers and stay where they are, in Latin digits, in the same order in both languages: the row is
 * "Checks: 3 / 7" and الفحوص: 3 / 7. A translation that reorders the two placeholders would report the wrong ratio to a
 * reader who checks it against the list below.
 */
class QualityChecksLabelTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun theCounterIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        assertEquals("the English row must read as it did", "Checks: %1\$d / %2\$d",
            stringValue(values, "qc_checks_ratio"))
        val ar = stringValue(arabic, "qc_checks_ratio")
        assertTrue("the Arabic row is missing", ar != null && ar.isNotBlank())
        assertTrue("the Arabic row must differ from the English", ar != "Checks: %1\$d / %2\$d")
    }

    @Test
    fun theTwoCountsKeepTheirOrderInBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        listOf("qc_checks_ratio" to values, "qc_checks_ratio" to arabic).forEach { (key, xml) ->
            val text = stringValue(xml, key)!!
            assertTrue("$key must print the passed count first", text.indexOf("%1\$d") in 0 until text.indexOf("%2\$d"))
            assertTrue("$key must keep the slash between the counts", text.contains("/"))
        }
    }

    @Test
    fun thePageUsesTheResourceAndHoldsNoCounterLiteral() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/QualityEngineerScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertTrue("the page must use the resource",
            page.contains("stringResource(R.string.qc_checks_ratio, passedCount, outcome.checks.size)"))
        assertFalse("the counter literal is back", page.contains("\"Checks: \$passedCount / "))
    }
}
