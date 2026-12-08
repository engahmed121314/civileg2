package com.civileg.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Rule
import org.junit.Test

/**
 * The single footing page: every footing type is chosen and designed there.
 *
 * The page used to offer only isolated and combined in its type field and push a route for the other
 * four, so the reader had to know which page a type lived under. This drives the type field through
 * every value and asks each type's own screen to be drawn on this page.
 *
 * The frames are the evidence: one of the page as it opens (design-page), then one per type, taken
 * from the top so the type field that was used to reach it is in the same frame as the content.
 *
 * Runs on a device/emulator with the design-hub footing card present.
 */
class FootingPageUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "footing-page") }

    /**
     * Picks a type in the page's type field.
     *
     * The field is an exposed dropdown: tap the field, then the option. The option's text is the
     * enum's display name in whichever language the app is running, so both are matched rather than
     * assuming one; the tap goes to the last match because the field itself also carries the
     * currently selected name.
     */
    private fun pickType(type: CalculatorEngine.FootingType) {
        val field = k.R_("footing_type_label")
        k.scrollTo(field)
        rule.onAllNodes(field)[0].performClick()
        rule.waitForIdle()
        val option = (hasText(type.displayNameEn) or hasText(type.displayNameAr)) and hasClickAction()
        rule.waitUntil(10000) { rule.onAllNodes(option).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(option).onLast().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    @Test
    fun everyFootingTypeIsOnTheOnePage() {
        k.open("home_footing")
        k.toTop()
        k.shot("design-page")
        k.dump("design-page")

        // One marker per type, taken from the top of that type's own content, so its presence says
        // the content is on this page and not that a route was opened.
        val markers = mapOf(
            CalculatorEngine.FootingType.STRAP to "lbl_p1_edge",
            CalculatorEngine.FootingType.STRIP to "strip_section",
            CalculatorEngine.FootingType.RAFT to "raft_section_raft_soil",
            CalculatorEngine.FootingType.PILE_CAP to "pile_header_ecp"
        )
        for ((type, marker) in markers) {
            k.step("type-" + type.name) {
                pickType(type)
                k.waitVisible(k.R_(marker), 20000)
                k.toTop()
                k.shot("design-page-" + type.name.lowercase())
                k.dump("design-page-" + type.name.lowercase())
            }
        }
        k.step("back-to-isolated") {
            pickType(CalculatorEngine.FootingType.ISOLATED)
            k.waitVisible(k.R_("footing_type_label"), 20000)
        }
        k.finish()
    }
}
