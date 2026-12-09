package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The column page in Arabic, for one piece of evidence: a device screenshot of the longest load-combination label
 * at full length.
 *
 * The chip rows are FlowRows of wrapping labels, so a long Arabic combination is meant to wrap onto a second line
 * inside its chip rather than clip or ellipsize. That is a claim about what the screen looks like, and the code
 * reading behind it - every call site is a wrapping text inside a FlowRow - cannot settle it: only the rendering
 * can. This case pins Arabic, opens the column page, selects the longest combination label the page has, and
 * captures the row. The dump beside the shot carries the whole label, so a clipped or abbreviated string fails here
 * as well as showing in the picture.
 */
class ColumnArabicChipsUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "column") }

    @Before
    fun pinArabic() {
        LanguagePin.pin(rule.activity, "ar")
        rule.waitForIdle()
    }

    @After
    fun restoreSuiteLanguage() {
        LanguagePin.restore(rule.activity)
        rule.waitForIdle()
    }

    @Test
    fun longestCombinationLabelShowsInFullInArabic() {
        k.open("home_column_biaxial")
        // The longest combination on the page, dead + live + earthquake, matched through its English resource value:
        // the label is a string resource, so the Arabic text is the same resource in the Arabic bundle.
        k.tapClickable(k.L("Dead + Live + Earthquake"))
        k.shot("column-chips-ar")
        k.dump("column-chips-ar")
        k.expect("chips-ar", "ميت + حي + زلزال")
        // The other four combinations are on the same row and are shorter, so a row that fits the longest one fits
        // them; this keeps the case honest about which label the picture is about.
        k.expect("chips-ar", "ميت + حي + رياح", "ميت + زلزال", "أحمال ميتة فقط", "ميت + حي")
        k.finish()
    }
}
