package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A clause number in an Arabic string carries the same number, in the same group order, as the English string it
 * translates.
 *
 * The print puts a clause number in Latin order, while the folio is the one thing that prints chapter-last, so a
 * folio is not a clause number and this test does not speak about folios. A clause number stored with its groups
 * reversed reads as a different clause to anyone who knows the code, and nothing in the app would catch it: the
 * strings are literal text, not rendered from a number.
 *
 * So this compares the two languages key by key. It normalises Arabic-Indic digits and the directional marks the
 * strings carry, extracts every clause-number token, and requires the same tokens for the same key. Order within a
 * token is the thing under test; order between tokens is not, because a sentence may name its references in a
 * different order in the two languages and that is a translation choice, not a numbering error.
 *
 * A folio in a string is not a clause number, and this test asserts nothing about one.
 */
class ClauseNumberOrderTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private fun strings(file: File): Map<String, String> =
        Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(file.readText())
            .associate { it.groupValues[1] to it.groupValues[2] }

    /** Arabic-Indic digits to ASCII, the bidi marks off, entities resolved, then every clause-number token. */
    private fun clauseTokens(raw: String): List<String> {
        val arabicIndic = "٠١٢٣٤٥٦٧٨٩"
        val ascii = "0123456789"
        val plain = StringBuilder()
        for (ch in raw) {
            val i = arabicIndic.indexOf(ch)
            when {
                i >= 0 -> plain.append(ascii[i])
                ch == '\u200e' || ch == '\u200f' || ch == '\u061c' -> Unit
                else -> plain.append(ch)
            }
        }
        val text = plain.toString().replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        return Regex("\\d+(?:\\s*-\\s*\\d+)+").findAll(text).map { it.value.replace(Regex("\\s*"), "") }.toList()
    }

    @Test
    fun `every Arabic clause number carries the same number in the same order as its English string`() {
        val valuesDir = res("main/res/values")
        val arabicDir = res("main/res/values-ar")
        val pairs = valuesDir.listFiles { f -> f.extension == "xml" }.orEmpty().sortedBy { it.name }
        var compared = 0
        val mismatches = mutableListOf<String>()
        for (english in pairs) {
            val arabic = File(arabicDir, english.name)
            if (!arabic.exists()) continue
            val en = strings(english)
            val ar = strings(arabic)
            for ((key, enText) in en) {
                val arText = ar[key] ?: continue
                val enTokens = clauseTokens(enText)
                val arTokens = clauseTokens(arText)
                if (enTokens.isEmpty() && arTokens.isEmpty()) continue
                compared++
                if (enTokens.sorted() != arTokens.sorted()) {
                    mismatches += "${english.name} / $key: English $enTokens against Arabic $arTokens"
                }
            }
        }
        assertTrue("the enumeration found too few clause numbers to be checking anything: $compared", compared >= 100)
        assertEquals(
            "an Arabic string carries a clause number its English string does not, or carries it with its groups in a " +
                "different order:\n" + mismatches.joinToString("\n"),
            emptyList<String>(), mismatches
        )
    }
}
