package com.civileg.app.ui.compose.components

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.ui.compose.screens.AdvancedLocale
import com.civileg.app.utils.LocaleHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * DesignResultRow and DesignInputField print their label through AdvancedLocale.loc.
 *
 * That translator answers with the Arabic when it holds a key for the string and with the string it was given when it
 * does not. The fallback is the whole safety of routing 92 call sites through it: a symbol like φMn, a unit, a test
 * tag, or a label nobody has translated yet must come out exactly as it went in, so the only strings that change are
 * the ones that already have a translation. Both halves are pinned here, because an assertion that only covers the
 * translated case would pass on a change that mangled every untranslated label on the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])   // the SDK the other Robolectric tests in this repository declare
class SharedComponentsLabelLocaleTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        LocaleHelper.initApplicationContext(context)
    }

    @Test
    fun aLabelThatHasAKeyIsDrawnInTheAppLanguage() {
        LocaleHelper.setLocale(context, "ar")
        assertEquals("a label with an Arabic key must be drawn in Arabic", "القوة المطلوبة", AdvancedLocale.loc("Required force"))

        LocaleHelper.setLocale(context, "en")
        assertEquals("the same label must be drawn in English on the English page", "Required force", AdvancedLocale.loc("Required force"))
    }

    @Test
    fun aLabelWithNoKeyIsDrawnExactlyAsItWasGiven() {
        LocaleHelper.setLocale(context, "ar")
        assertEquals("a symbol must survive the translator", "φMn", AdvancedLocale.loc("φMn"))
        assertEquals(
            "a label nobody has translated yet must print unchanged, not blank",
            "hu must be > 0, or leave blank",
            AdvancedLocale.loc("hu must be > 0, or leave blank")
        )

        LocaleHelper.setLocale(context, "en")
        assertEquals("φMn", AdvancedLocale.loc("φMn"))
    }

    @Test
    fun theTwoSharedRowsRouteTheirLabelThroughTheTranslator() {
        val source = sharedComponentsSource()
        val row = window(source, "fun DesignResultRow(")
        val field = window(source, "fun DesignInputField(")

        assertTrue("DesignResultRow must translate its label", row.contains("AdvancedLocale.loc(label)"))
        assertTrue("DesignResultRow must draw the translated label", row.contains("AppText(labelText"))
        assertTrue("DesignInputField must translate its label", field.contains("AdvancedLocale.loc(label)"))
        assertTrue("DesignInputField must translate its hint", field.contains("AdvancedLocale.loc(hint)"))
    }

    /** The same repository lookup the other source-reading tests use: a unit test runs with cwd at app/. */
    private fun sharedComponentsSource(): String {
        val tried = listOf(
            File("src/main/java/com/civileg/app/ui/compose/components/SharedComponents.kt"),
            File("app/src/main/java/com/civileg/app/ui/compose/components/SharedComponents.kt")
        )
        val file = tried.firstOrNull { it.exists() }
            ?: error("SharedComponents.kt not found, tried: ${tried.map { it.absolutePath }}")
        return file.readText(charset = Charsets.UTF_8)
    }

    /**
     * The text of one declaration: from [marker] to the next top-level `fun`, or to the end of the file.
     *
     * It stops at the declaration boundary rather than after a fixed number of characters. A fixed window is a
     * number the next author has to know: a KDoc added inside a parameter list pushed `AppText(labelText` 228
     * characters past a 1400-character window, and this test then failed an assertion about code that was still
     * in the function. The boundary is a fact about the file; the window was a guess.
     */
    private fun window(source: String, marker: String): String {
        val at = source.indexOf(marker)
        assertTrue("$marker not found in SharedComponents.kt", at >= 0)
        val next = source.indexOf("\nfun ", at + marker.length)
        return source.substring(at, if (next >= 0) next else source.length)
    }
}
