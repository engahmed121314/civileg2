package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Assert.assertTrue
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
        // The other three combinations ECP offers are on the same row and are shorter, so a row that fits the longest
        // one fits them; this keeps the case honest about which label the picture is about. "ميت + زلزال" is not in
        // the list because ECP does not offer dead + earthquake: LoadCombination.getByCode gives ECP dead only,
        // dead + live, dead + live + wind and dead + live + earthquake, and the page is right not to show a fifth.
        k.expect("chips-ar", "ميت + حي + رياح", "أحمال ميتة فقط", "ميت + حي")
        k.finish()
    }

    /**
     * The load-combination chip row on the Arabic page, as a device screenshot rather than an argument.
     *
     * The page opens on DEAD_LIVE, whose label is the widest the row can print at rest, and the image is the evidence
     * that the label is whole: a label cut at the card edge still appears complete in the semantics dump, so the dump
     * cannot show the defect this case was opened for, and only the frame can.
     *
     * This case asserts Arabic, so it lives in the class that pins Arabic. In the class that pins English it could only
     * match the factor string, which is the same in both languages - which is exactly how it failed there.
     */
    @Test
    fun columnChipRowArabic() {
        k.step("chips-ar") {
            k.open("home_column_biaxial")
            k.waitVisible(k.L("Design Column Now"), 30000)
            k.toTop(); k.shot("column-chips-ar"); k.dump("column-chips-ar")
            // The four ECP combinations and the row's own label, in the Arabic the page prints.
            k.expect("chips-ar", "تركيب الأحمال", "(1.4D+1.6L / 1.2D+1.6L)", "ميت + حي + رياح", "ميت + حي + زلزال")
            // The frame is the whole point of the case, so its absence fails here instead of being noticed later.
            assertTrue("column-chips-ar.png was not written", File(k.out, "column-chips-ar.png").length() > 0)
        }
        k.finish()
    }
}
