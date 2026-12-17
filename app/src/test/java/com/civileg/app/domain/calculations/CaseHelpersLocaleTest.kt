package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The page-case helpers that find a control by its label match through k.L, not through the English text alone.
 *
 * Why: the app draws one language, and it is Arabic on a fresh install - LocaleHelper.getLocale falls back to "ar"
 * when no language is stored. A helper that matches the English string only finds an English page; on the Arabic page
 * the same control is drawn in Arabic and the helper reports that the control does not exist. Four helpers had that
 * shape: the spec's taps, the pre-design tap, the dropdown option picker, and SampleKit.pick. They worked only because
 * the pages they had met so far resolve their text from string resources, whose Arabic the locale map knows.
 */
class CaseHelpersLocaleTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private val case by lazy {
        res("androidTest/java/com/civileg/app/PageArtifactTest.kt").readText(charset = Charsets.UTF_8)
    }
    private val kit by lazy {
        res("androidTest/java/com/civileg/app/SampleKit.kt").readText(charset = Charsets.UTF_8)
    }

    @Test
    fun theSpecTapsGoThroughTheLocaleMap() {
        assertTrue(
            "the taps loop must match through k.L",
            case.contains("for (t in s.taps) k.tap(k.L(t, substring = true) and hasClickAction())")
        )
        assertFalse("the taps loop still matches English only", case.contains("for (t in s.taps) k.tap(hasText(t,"))
    }

    @Test
    fun thePreDesignTapGoesThroughTheLocaleMap() {
        assertTrue(
            "the pre-design tap must match through k.L",
            case.contains("return k.L(text, substring = true) and hasClickAction()")
        )
        assertFalse(
            "the pre-design tap still matches English only",
            case.contains("return hasText(text, substring = true) and hasClickAction()")
        )
    }

    @Test
    fun theOptionPickerGoesThroughTheLocaleMap() {
        assertTrue(
            "the dropdown option picker must match through k.L",
            case.contains("val item = k.L(option, substring = true) and hasClickAction()")
        )
        assertFalse(
            "the option picker still matches English only",
            case.contains("val item = hasText(option, substring = true) and hasClickAction()")
        )
    }

    @Test
    fun sampleKitPickGoesThroughTheLocaleMap() {
        assertTrue(
            "SampleKit.pick must match the option through L",
            kit.contains("rule.onAllNodes(L(option, substring = true) and hasClickAction())")
        )
        assertFalse(
            "SampleKit.pick still matches the option in English only",
            kit.contains("rule.onAllNodes(hasText(option, substring = true) and hasClickAction())")
        )
    }
}
