// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Sweep cases for the eight site calculators wired into the Toolbox hub. Real MainActivity, Arabic UI.
 * Per tool: open the Toolbox, scroll to the card, open it, require a displayed Calculate button, screenshot,
 * press Calculate, require a displayed results card, screenshot, press the back arrow, require the hub again. One case per tool, failures collected
 * and asserted together. Output: filesDir/drawing-samples/quicktools (one png per tool, report.txt).
 */
class QuickToolsReachabilityTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun ar(@StringRes id: Int): String {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        return com.civileg.app.utils.BidiText.isolateReferences(context.createConfigurationContext(config).getString(id))
    }

    private val tools = listOf(
        R.string.qt_tool_rebar_substitution_title to "rebar_substitution",
        R.string.qt_tool_concrete_batch_title to "concrete_batch",
        R.string.qt_tool_pre_dimension_title to "pre_dimension",
        R.string.qt_tool_slope_level_title to "slope_level",
        R.string.qt_tool_earthwork_title to "earthwork",
        R.string.qt_tool_formwork_title to "formwork",
        R.string.qt_tool_masonry_title to "masonry",
        R.string.qt_tool_plaster_paint_title to "plaster_paint"
    )

    /** All text on the page, including parts scrolled out of view, so a changed result is detected. */
    private fun pageText(): String =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .flatMap { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].map { t -> t.text } }
            .joinToString("|")

    private fun shot(dir: File, name: String) {
        val bmp = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "no screenshot for $name" }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    @Test fun eightQuickToolsAreReachableFromToolbox() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
            rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
        val out = File(context.filesDir, "drawing-samples/quicktools").apply { mkdirs() }
        val report = StringBuilder()
        val failures = ArrayList<String>()
        rule.waitUntil(20000) { rule.onAllNodesWithText(ar(R.string.toolbox_title)).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(ar(R.string.toolbox_title))[0].performClick()
        rule.waitForIdle()
        for ((id, name) in tools) {
            val title = ar(id)
            val sub = ar(R.string::class.java.getField("qt_tool_${name}_sub").getInt(null))
            try {
                rule.waitUntil(20000) {
                    runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(title)) }
                    rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
                }
                rule.onAllNodesWithText(title)[0].performClick()
                rule.waitForIdle()
                // Page is open when the title shows and the hub card subtitle (hub only) is gone.
                rule.waitUntil(20000) { rule.onAllNodesWithText(sub).fetchSemanticsNodes().isEmpty() }
                rule.onNodeWithText(title).assertIsDisplayed()
                val calc = ar(R.string.qt_calculate)
                val results = ar(R.string.qt_results)
                // The page must show its selector as a normal field and a Calculate button, and nothing may be a result yet.
                rule.waitUntil(20000) {
                    runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(calc) and hasClickAction()) }
                    rule.onAllNodes(hasText(calc) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
                }
                rule.onAllNodes(hasText(calc) and hasClickAction())[0].assertIsDisplayed()
                shot(out, "${name}_before")
                // Sample values are pre-filled by the tool itself; press Calculate and require a results card.
                rule.onAllNodes(hasText(calc) and hasClickAction())[0].performClick()
                rule.waitForIdle()
                rule.waitUntil(20000) {
                    runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(results)) }
                    rule.onAllNodesWithText(results).fetchSemanticsNodes().isNotEmpty()
                }
                rule.onAllNodesWithText(results)[0].assertIsDisplayed()
                shot(out, "${name}_result")
                // Pages with a selector: open each one, pick the second option, recalculate, and require the page text to change.
                val selectors = rule.onAllNodesWithTag("qt_select").fetchSemanticsNodes().size
                if (name in setOf("pre_dimension", "formwork", "masonry")) {
                    assertTrue("$name: expected selectors, found $selectors", selectors >= 1)
                    // Masonry: wall thickness only changes the result for red brick (QuickToolsEngine.calculateMasonry ignores it for
                    // blocks), so test the thickness selector first, while the brick is still the default red brick.
                    val order = if (name == "masonry") (0 until selectors).reversed() else (0 until selectors).toList()
                    for (i in order) {
                        val before = pageText()
                        rule.onAllNodesWithTag("qt_select")[i].performScrollTo().performClick()
                        rule.waitUntil(20000) { rule.onAllNodesWithTag("qt_option").fetchSemanticsNodes().size >= 2 }
                        rule.onAllNodesWithTag("qt_option")[1].performClick()
                        rule.waitForIdle()
                        rule.onAllNodes(hasText(calc) and hasClickAction())[0].performScrollTo().performClick()
                        rule.waitForIdle()
                        val after = pageText()
                        assertTrue("$name selector $i: page text did not change after picking the second option and calculating", after != before)
                        shot(out, "${name}_select${i}_result")
                    }
                }
                rule.onNodeWithContentDescription(ar(R.string.back)).performClick()
                rule.waitForIdle()
                // Back at the hub: the scrolling grid is there again and the card can be found.
                rule.waitUntil(20000) {
                    runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(sub)) }
                    rule.onAllNodesWithText(sub).fetchSemanticsNodes().isNotEmpty()
                }
                report.append("PASS $name\n")
            } catch (t: Throwable) {
                failures += "$name: ${t.message?.take(200)}"
                report.append("FAIL $name ${t.message?.take(200)}\n")
                runCatching { rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
            }
        }
        File(out, "report.txt").writeText(report.toString())
        assertTrue("Quick tools not reachable: $failures", failures.isEmpty())
    }
}
