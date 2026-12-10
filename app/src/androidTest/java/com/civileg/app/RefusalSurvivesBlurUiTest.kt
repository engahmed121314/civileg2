package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/**
 * A refusal the Design press makes has to survive the user's next ordinary action, and go only when the
 * field it names is edited or the next Design press replaces it.
 *
 * The defect this test exists for, on both pages: Design with a field empty sets the required-value issue
 * and focuses that field. Dismissing the keyboard blurs it, and the completion check - which treats a blank
 * field as "the user has not reached it yet" - cleared the very issue the press had just set. The mark
 * vanished, the design still had not run, and the page looked accepted and produced nothing: the
 * silently-refused shape the input-entry standard exists to remove.
 *
 * The second half matters as much: the mark must go when the field is edited, or the page keeps refusing a
 * value it now has.
 *
 * Every capture in this suite starts by hiding the keyboard, which is what made the same defect invisible to
 * the dumps: the page showed the sentence and the dump could not see it. So the assertion below is on the
 * dump taken after the keyboard is gone, which is the state a user is left in.
 */
class RefusalSurvivesBlurUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "refusal-blur") }

    private fun refusalSurvivesBlur(home: String, field: String, designLabel: String, refill: String, tag: String) {
        k.open(home)
        k.clearField(field)
        k.tapClickable(k.L(designLabel))
        // The refusal, at the field, before anything else happens.
        k.waitVisible(k.L("Required: enter a value"), 30000)
        // Hiding the keyboard is what a user does next, and it blurs the focused field.
        k.hideKeyboard()
        k.dump("$tag-after-blur")
        k.expect("$tag-after-blur", "Required: enter a value")
        // And it goes when the field it names holds a value.
        k.setField(field, refill)
        k.dump("$tag-after-edit")
        assertFalse(
            "$tag: the required-value refusal is still on the page after the field was filled. A mark that " +
                "outlives the value it refused tells the engineer a field is wrong when it is not.",
            k.dumpHas("Required: enter a value")
        )
        k.finish()
    }

    @Test fun columnRefusalSurvivesBlur() =
        refusalSurvivesBlur("home_column_biaxial", "Live Load L (kN)", "Design Column Now", "350", "column")

    @Test fun beamRefusalSurvivesBlur() =
        refusalSurvivesBlur("home_beam", "Effective Length (L)", "Design Beam Now", "4.0", "beam")
}
