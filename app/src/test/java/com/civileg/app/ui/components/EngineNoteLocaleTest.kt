package com.civileg.app.ui.components

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.utils.LocaleHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An engine note is drawn in Arabic where there is a key for the rule it states, and in English where there is not.
 *
 * The second half is the one that matters: a note with no key must print its English under an Arabic heading, because
 * a note that vanished would read as a check that never ran. A test that only covered the translated case would pass on
 * a change that swallowed every untranslated note on the page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EngineNoteLocaleTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        LocaleHelper.initApplicationContext(context)
    }

    private val rigidMethod =
        "Rigid method: the strip is taken as stiff compared with the soil, so the contact pressure under it is linear."

    @Test
    fun aRuleWithAKeyIsDrawnInArabic() {
        LocaleHelper.setLocale(context, "ar")
        val drawn = EngineNoteLocale.loc(rigidMethod)
        assertTrue("the rigidity note must be drawn in Arabic: $drawn", drawn.contains("الجاسئة"))
        assertTrue("and it keeps the rule it states: $drawn", drawn.contains("التربة"))
    }

    @Test
    fun aRuleWithNoKeyKeepsItsEnglish() {
        LocaleHelper.setLocale(context, "ar")
        val unmapped = "Contact lost: the load resultant is outside the middle third of the strip."
        assertEquals("a note with no key must not disappear or change", unmapped, EngineNoteLocale.loc(unmapped))
    }

    @Test
    fun theEnglishPageIsUntouched() {
        LocaleHelper.setLocale(context, "en")
        assertEquals(rigidMethod, EngineNoteLocale.loc(rigidMethod))
    }
}
