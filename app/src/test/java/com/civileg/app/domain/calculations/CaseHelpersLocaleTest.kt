// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
        // The loop is a block now, not a one-liner: after the tap it reads the control back, because a chip that is
        // not selected after the tap leaves the page on a default the case never chose, and that is a failure worth
        // naming. What this test exists to protect is the matcher, not the shape of the loop: the tap must go through
        // k.L, and it must never go through the English text alone. The one-liner this used to assert no longer
        // exists, so the assertion was testing a layout that had been replaced rather than the property it names.
        assertTrue(
            "the tap inside the taps loop must match through k.L",
            case.contains("k.tap(k.L(t, substring = true) and hasClickAction())")
        )
        assertFalse("the taps loop still taps the English text alone", case.contains("k.tap(hasText(t,"))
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
        // A source-text test, and its shape is the weak part: it reads SampleKit.kt rather than driving pick, so it can
        // only see that the matcher is built through L - not that the press finds the option on a page drawn in
        // another language. It also pinned the exact call shape, so moving the matcher into a local (which changes no
        // behaviour) broke it: the assertion was reading a line rather than a fact.
        //
        // The behavioural case that should replace it drives pick against a page whose option label only matches
        // through L, and asserts the option was pressed. That pins the same fact by running it. Until that exists this
        // is what stops the English-only matcher coming back, so it stays, narrowed to pick's own body and to the fact
        // rather than the line.
        val pick = kit.substringAfter("fun pick(").substringBefore("\n    }")
        assertTrue(
            "SampleKit.pick must build its option matcher through L, the locale map; its body was: " + pick,
            pick.contains("L(option, substring = true)")
        )
        assertFalse(
            "SampleKit.pick still matches the option in English only",
            pick.contains("hasText(option, substring = true)")
        )
    }
}
