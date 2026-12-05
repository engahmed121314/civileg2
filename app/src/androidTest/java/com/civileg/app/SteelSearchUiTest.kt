package com.civileg.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * Pins the Member Design tab's profile search against the promise its own hint makes: the hint reads
 * "Search profile name (e.g. IPE 300)...", so that example has to list the profile.
 *
 * Both defects were read from the source, not observed in a run. SteelViewModel.searchSections filters on
 * displayName, which for every I-profile is the type name "I/H Section", so the hint's own example matches nothing;
 * SteelSectionTab titles each hit with the same displayName; and the results header is
 * stringResource(R.string.steel_search_results) passed with no format arguments while the string reads
 * "Search Results (%d profiles)", so the raw placeholder reaches the screen. This test is the run that shows it, so it
 * is expected to be red on a tree that still carries those two lines.
 *
 * The count of nodes carrying the profile name is the discriminator: with the search box holding "IPE 300" the field
 * alone accounts for one node, and a working result list adds a row of its own.
 */
class SteelSearchUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "steel-search") }

    /** Brings a tab of the scrollable tab row into view first; a tab off screen takes no click. */
    private fun tab(label: String) {
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(k.L(label)) }
        k.tapClickable(k.L(label))
    }

    /** Nodes showing [text] exactly: the search field counts once, each result row counts once. */
    private fun nodesWith(text: String): Int =
        rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    /** The results header as it is drawn, so a raw format placeholder can be seen rather than assumed. */
    private fun headerText(): String? =
        rule.onAllNodes(hasText("Search Results", substring = true)).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }

    @Test fun profileSearchListsTheProfileAndNeverShowsARawPlaceholder() {
        k.open("home_steel")
        k.step("1-search-hint-example") {
            tab("Member Design")
            k.setField("Search profile name (e.g. IPE 300)...", "IPE 300")
            k.toTop(); k.shot("1-search-ipe300"); k.dump("1-search-ipe300")
            val rows = nodesWith("IPE 300") - 1
            if (rows < 1) k.failures +=
                "SEARCH: the hint's own example IPE 300 listed no profile; the search box is the only node carrying it"
            val header = headerText()
            when {
                header == null -> k.failures += "SEARCH: no results header was drawn after typing IPE 300"
                header.contains("%d") -> k.failures += "SEARCH: the results header draws the raw format placeholder: " + header
                !header.contains("1") -> k.failures += "SEARCH: the header reports no matching profile for IPE 300: " + header
            }
            k.expectAbsent("1-search-ipe300", "%d")
        }
        k.step("2-search-no-match") {
            k.setField("Search profile name (e.g. IPE 300)...", "IPE 999")
            k.toTop(); k.shot("2-search-no-match"); k.dump("2-search-no-match")
            // No profile carries that name, so nothing may be listed beside the search box itself.
            val rows = nodesWith("IPE 999") - 1
            if (rows > 0) k.failures += "SEARCH: IPE 999 listed " + rows + " profile(s), but no profile has that name"
            if ((headerText() ?: "").contains("%d")) k.failures +=
                "SEARCH: the empty results header draws the raw format placeholder: " + (headerText() ?: "")
            k.expectAbsent("2-search-no-match", "%d")
        }
        k.finish()
    }
}
