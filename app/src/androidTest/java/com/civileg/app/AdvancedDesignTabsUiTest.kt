package com.civileg.app

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * The advanced design page holds eight module tabs in a scrollable row, and on a phone only the first few fit on
 * screen. These tests walk the row the way a thumb does - scroll it, tap a tab, read the section that appears -
 * so a tab that cannot be reached, or a module that renders an empty section, fails here instead of on a screen
 * someone happens to open.
 *
 * Tab titles and section titles are composed in one language per locale, so every matcher here accepts either.
 */
class AdvancedDesignTabsUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun arString(@StringRes id: Int): String {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(target.resources.configuration)
        config.setLocale(Locale("ar"))
        return target.createConfigurationContext(config).getString(id)
    }

    /** A label that is composed in English or in Arabic, depending on the app's locale. */
    private fun t(english: String, arabic: String, substring: Boolean = false) =
        hasText(english, substring = substring) or hasText(arabic, substring = substring)

    private class ModuleTab(
        val tabEn: String,
        val tabAr: String,
        val sectionEn: String,
        val sectionAr: String
    )

    private val modules = listOf(
        ModuleTab("Beam", "كمرة", "Advanced Beam Design", "تصميم كمرة متقدم"),
        ModuleTab("Column", "عمود", "Advanced Column Design", "تصميم عمود متقدم"),
        ModuleTab("Slab", "بلاطة", "Advanced Slab Design", "تصميم بلاطة متقدم"),
        ModuleTab("Composite", "مركبة", "Composite Steel", "كمرة مركبة من الصلب والخرسانة"),
        ModuleTab("Fire", "حريق", "Fire Resistance", "مقاومة الحريق وفق منحنى"),
        ModuleTab("Deep Beam", "كمرة عميقة", "Deep Beam (Strut-and-Tie)", "كمرة عميقة (Strut-and-Tie)"),
        ModuleTab("Piles", "خوازيق", "Pile Group", "مجموعة خوازيق"),
        ModuleTab("Settlement", "هبوط", "Settlement (Elastic + Consolidation)", "الهبوط (مرن + انضغاطي)")
    )

    private fun openAdvancedDesign() {
        rule.waitForIdle()
        val decline = arString(R.string.donation_decline)
        if (rule.onAllNodes(hasText(decline)).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithText(decline).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithText(arString(R.string.nav_design_hub)).performClick()
        rule.waitForIdle()

        val card = t("Advanced Design", "التصميم المتقدم")
        rule.waitUntil(15_000) { rule.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(card)[0].performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(t(modules[0].sectionEn, modules[0].sectionAr, substring = true)).assertIsDisplayed()
    }

    @Before
    fun setUp() {
        openAdvancedDesign()
    }

    /**
     * Every tab can be reached by scrolling the row and tapping, and every module puts its own section on screen.
     * The last tabs - piles and settlement - start off the right edge on a phone, which is the case this covers.
     */
    @Test
    fun everyModuleTab_isReachable_andRendersItsSection() {
        for (module in modules) {
            val tab = t(module.tabEn, module.tabAr)
            rule.onNode(tab).performScrollTo()
            rule.onNode(tab).performClick()
            rule.waitForIdle()

            val section = t(module.sectionEn, module.sectionAr, substring = true)
            rule.waitUntil(15_000) { rule.onAllNodes(section).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(section).assertIsDisplayed()
        }
    }

    /**
     * The row really scrolls under a swipe, the last tab opens on a swipe and a tap, and the beam tab comes back
     * with its flexure card - the card that came out blank when the tabs were first exercised by hand.
     */
    @Test
    fun tabRow_swipesToTheLastModule_andTheBeamFlexureCardRenders() {
        val row = hasScrollAction() and hasAnyDescendant(t(modules[0].tabEn, modules[0].tabAr))
        rule.onNode(row).performTouchInput { swipeLeft() }
        rule.waitForIdle()

        val last = modules.last()
        rule.onNode(t(last.tabEn, last.tabAr)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(t(last.sectionEn, last.sectionAr, substring = true)).assertIsDisplayed()

        rule.onNode(t(modules[0].tabEn, modules[0].tabAr)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(t(modules[0].sectionEn, modules[0].sectionAr, substring = true)).assertIsDisplayed()

        // The default beam is a 6.0 m simply supported 250x600 under 20 + 10 kN/m, which designs.
        rule.onNode(t("Calculate", "احسب", substring = true)).performScrollTo().performClick()
        rule.waitForIdle()

        val flexureCard = hasText("الانحناء", substring = true)
        rule.waitUntil(15_000) { rule.onAllNodes(flexureCard).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(flexureCard).assertIsDisplayed()
        rule.onNode(hasText("As required", substring = true) or hasText("As المطلوب", substring = true))
            .assertIsDisplayed()
    }
}
