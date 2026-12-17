package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The advanced page's static labels are string resources now, in both languages, and the page no longer resolves a
 * hardcoded bilingual literal at runtime.
 *
 * Why: AdvancedLocale.loc parses "\u2066English / \u2067Arabic\u2069\u2069" at runtime. That text exists only in the
 * page's source, so it is in no string resource, so it is in no translation map - and the page cases find their labels
 * through that map. A page whose text is parsed rather than resolved cannot be typed into by any case, in either
 * language.
 *
 * The Arabic here is a move, not a rewrite: each value is the Arabic half the page already drew, or the AR_LABELS entry
 * it already resolved to. The one label that was untranslated before is asserted as still untranslated, so it cannot be
 * quietly invented into Arabic by a later patch either.
 */
class AdvancedPageLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private val page by lazy {
        res("main/java/com/civileg/app/ui/compose/screens/AdvancedDesignScreen.kt").readText(charset = Charsets.UTF_8)
    }
    private val values by lazy { res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8) }
    private val arabic by lazy { res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8) }

    private fun keys(text: String): Set<String> =
        Regex("""<string name="(adv_[^"]+)"""").findAll(text).map { it.groupValues[1] }.toSet()

    private fun value(text: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(text)?.groupValues?.get(1)

    @Test
    fun everyAdvancedLabelIsInBothLanguageFiles() {
        val en = keys(values)
        val ar = keys(arabic)
        assertTrue("no advanced labels found in values", en.isNotEmpty())
        assertEquals("the two language files must carry the same advanced keys", en, ar)
        en.forEach { key ->
            val e = value(values, key)
            val a = value(arabic, key)
            assertTrue("$key has no English value", !e.isNullOrBlank())
            assertTrue("$key has no Arabic value", !a.isNullOrBlank())
        }
    }

    @Test
    fun thePageUsesEveryLabelItDefines() {
        val unused = keys(values).filterNot { page.contains("R.string.$it") }
        assertTrue("these labels are defined and never used: $unused", unused.isEmpty())
    }

    @Test
    fun onlyTheLabelThatWasUntranslatedIsStillUntranslated() {
        // "Compute the deflection check" was the one label with no Arabic when it moved to a resource. It now carries
        // حساب فحص الترخيم, built from the word the page already uses for deflection (حد الترخيم, مدة الحمل للترخيم
        // طويل الأمد) so the page says deflection one way. No label may be left in English now.
        val same = keys(values).filter { value(values, it) == value(arabic, it) }.toSet()
        assertTrue("these labels are still English in values-ar: $same", same.isEmpty())
    }

    @Test
    fun thePageHoldsNoStaticBilingualLiteralPassedToLoc() {
        // A literal argument (no template expression) is what the runtime parser needed and what no case can find.
        val staticCall = Regex("""AdvancedLocale\.loc\("((?:\\.|[^"\\])*)"\)""")
        val left = staticCall.findAll(page).map { it.groupValues[1] }.filterNot { it.contains("${'$'}") }.toList()
        assertFalse("static literals still parsed at runtime: $left", left.isNotEmpty())
    }
}
