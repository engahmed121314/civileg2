// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The post-tensioned page's four bilingual field labels are string resources now, and the case that types into them
 * matches both languages.
 *
 * Why this test exists: the page used to hold "\u2066Span (m) / \u2067البحر\u2069\u2069" as a literal and resolve it at
 * runtime, which put the label outside the app's string resources and therefore outside the translation map the page
 * cases match against. In the language the app actually ships in - Arabic, the fallback in LocaleHelper.getLocale when
 * nothing is stored - no case could find the field at all. A page that cannot be found by its own label is a page that
 * cannot be tested in that language, which is how this reached the matrix as a failure.
 */
class PostTensionedLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    /** The label the case types, to the resource key that must carry it. */
    private val caseLabels = mapOf(
        "Span (m)" to "pt_label_span",
        "Width (mm)" to "pt_label_width",
        "Depth (mm)" to "pt_label_depth",
        "Cover (mm)" to "pt_label_cover"
    )

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun everyBilingualLabelIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        caseLabels.forEach { (english, key) ->
            assertEquals("$key must carry the label the case types", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
        }
    }

    @Test
    fun thePageUsesTheResourcesAndHoldsNoBilingualLiteralForThem() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/PostTensionedScreen.kt").readText(charset = Charsets.UTF_8)
        caseLabels.values.forEach { key ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
        }
        // The exact literal that put the label outside the resource files, in its runtime-parsed form.
        assertFalse("the bilingual span literal is back", page.contains("\u2066Span (m) / \u2067"))
        assertFalse("the bilingual cover literal is back", page.contains("\u2066Cover (mm) / \u2067"))
    }

    @Test
    fun theCaseHelperMatchesBothLanguages() {
        val case = res("androidTest/java/com/civileg/app/PageArtifactTest.kt").readText(charset = Charsets.UTF_8)
        assertTrue(
            "setFieldSub has to match through k.L, or it can only ever find an English page",
            case.contains("k.L(label, substring = true) and hasSetTextAction()")
        )
    }
}
