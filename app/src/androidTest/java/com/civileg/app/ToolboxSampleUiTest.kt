// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import java.io.File
import java.util.Locale

/** Real MainActivity routes and emulator pixels. Physical calibration is not verified. */
class ToolboxSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun ar(@StringRes id: Int): String {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        // The page renders a clause reference isolated by arabicUiText; the expected string goes through the same
        // isolation so the matcher compares sentences rather than bytes.
        return com.civileg.app.utils.BidiText.isolateReferences(context.createConfigurationContext(config).getString(id))
    }
    private fun click(@StringRes id: Int) {
        val text = ar(id)
        rule.waitUntil(SampleKit.COMPOSE_WAIT_MS) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text)[0].performClick()
        rule.waitForIdle()
    }
    private fun rotate(landscape: Boolean) {
        // The three waits below are deliberately not SampleKit.COMPOSE_WAIT_MS: they measure the display
        // (the screenshot's aspect, the configuration, the Compose root's bounds after rotation), not the
        // page's composition. A rotation that has not landed in 20 s is a display fault, and giving it the
        // page wait would only delay the report.
        rule.activity.runOnUiThread {
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        // Rotate the emulator display itself. Resource wrappers can retain a stale
        // orientation value, so assert the physical screenshot, never fake configuration.
        assertTrue("Display rotation request rejected", instrumentation.uiAutomation.setRotation(
            if (landscape) android.app.UiAutomation.ROTATION_FREEZE_90 else android.app.UiAutomation.ROTATION_FREEZE_0))
        rule.waitUntil(20000) {
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            if (bitmap == null) false else {
                val matches = (bitmap.width > bitmap.height) == landscape
                bitmap.recycle()
                matches
            }
        }
        val expected = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        rule.waitUntil(20000) { rule.activity.resources.configuration.orientation == expected }
        rule.waitForIdle()
        // Surface rotation precedes application relayout. Await real Compose bounds.
        rule.waitUntil(20000) {
            val bounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
            (bounds.width > bounds.height) == landscape
        }
        android.os.SystemClock.sleep(600)
        rule.waitForIdle()
    }
    @Test fun toolboxActualRoutes_portraitAndLandscape() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty()) click(R.string.donation_decline)
        val out = File(context.filesDir, "toolbox-samples").apply { mkdirs() }
        // A preceding real PDF/DXF export test can leave an Android toast visible.
        // Wait beyond LENGTH_LONG before collecting unrelated tool evidence.
        android.os.SystemClock.sleep(5000)
        click(R.string.toolbox_title)
        for ((id, name) in listOf(R.string.home_calculator to "calculator", R.string.home_unit_converter to "converter", R.string.tool_spirit_level to "level", R.string.tool_ruler to "ruler")) {
            click(id)
            for (landscape in listOf(false, true)) {
                rotate(landscape)
                val bitmap = instrumentation.uiAutomation.takeScreenshot()
                assertTrue("Screenshot unavailable", bitmap != null)
                File(out, "$name-${if (landscape) "landscape" else "portrait"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            rotate(false)
            rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }
        File(out, "scope.txt").writeText("Actual MainActivity > Tools hub > four tool routes, portrait and landscape. Emulator visual evidence only. Physical ruler accuracy and real device sensor calibration are NOT verified. Scientific evaluator and conversion arithmetic have separate JVM tests.\n")
        org.junit.Assert.assertTrue("Missing tool screenshots", out.listFiles().orEmpty().count { it.extension == "png" && it.length() > 1000 } == 8)
    }
}
