package com.civileg.app

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Water Level page: the real route, real inputs, real pixels.
 *
 * The sample is BM 10.000 m, BS 1.250 m, so HI = BM + BS = 11.250 m, and two staff readings 0.500 and 1.000, so
 * RL = HI - FS gives 10.750 and 10.250, Max RL 10.750, Min RL 10.250, Diff 0.500.
 *
 * This is visual evidence only. The arithmetic has its own JVM tests; what a screenshot can say and a unit test
 * cannot is whether the numbers reach the screen at all, and whether they survive the Arabic layout and a rotation.
 * Until the strings carried their placeholders the page printed the label instead of the number, so "the HI card is
 * on screen" was true of a page showing no value: hence the assertions below read the rendered text, not the labels.
 */
class WaterLevelSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val k by lazy { SampleKit(rule, "water-level") }

    private fun ar(@StringRes id: Int): String {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale("ar"))
        return context.createConfigurationContext(config).getString(id)
    }

    private fun click(@StringRes id: Int) {
        val text = ar(id)
        rule.waitUntil(20000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text)[0].performClick()
        rule.waitForIdle()
    }

    private fun rotate(landscape: Boolean) {
        rule.activity.runOnUiThread {
            rule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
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
        rule.waitUntil(20000) {
            val bounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
            (bounds.width > bounds.height) == landscape
        }
        android.os.SystemClock.sleep(600)
        rule.waitForIdle()
    }

    /**
     * A staff-reading field, matched by the "P1"/"P2" marker it prints inside itself. Its label is a formatted
     * resource ("Foresight %d"), so neither the English nor the Arabic resource string is the text on screen.
     */
    private fun readingField(index: Int, value: String) {
        val m = hasSetTextAction() and hasAnyDescendant(hasText("P$index"))
        k.waitVisible(m)
        rule.onAllNodes(m)[0].performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun texts(): List<String> =
        rule.onAllNodes(SemanticsMatcher("any") { true }).fetchSemanticsNodes().flatMap { n ->
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) +
                (n.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) } ?: emptyList())
        }

    /** The page must print the value, not the label: the digits can be Latin or Arabic-Indic, the dot either separator. */
    private fun assertValueShown(name: String, vararg forms: String) {
        val seen = texts()
        assertTrue("$name: none of ${forms.toList()} is on screen. Screen said: ${seen.filter { it.isNotBlank() }}",
            forms.any { f -> seen.any { it.contains(f) } })
    }

    @Test fun waterLevelActualRoute() {
        rule.waitForIdle()
        if (rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty()) click(R.string.donation_decline)
        val out = File(context.filesDir, "toolbox-samples").apply { mkdirs() }
        click(R.string.toolbox_title)
        click(R.string.home_water_level)

        k.setField("Benchmark (m)", "10.000")
        k.setField("Backsight (m)", "1.250")
        k.setField("No. of Points", "2")
        readingField(1, "0.500")
        readingField(2, "1.000")
        k.toTop()
        rule.waitForIdle()

        // HI = BM + BS = 11.250 m, and the three summary rows. The separator and the digits depend on the locale.
        assertValueShown("HI", "11.250", "11,250", "١١٫٢٥٠", "١١.٢٥٠")
        assertValueShown("Max RL", "10.750", "10,750", "١٠٫٧٥٠", "١٠.٧٥٠")
        assertValueShown("Min RL", "10.250", "10,250", "١٠٫٢٥٠", "١٠.٢٥٠")
        assertValueShown("Diff", "0.500", "0,500", "٠٫٥٠٠", "٠.٥٠٠")

        for (landscape in listOf(false, true)) {
            rotate(landscape)
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            assertTrue("Screenshot unavailable", bitmap != null)
            File(out, "water-level-${if (landscape) "landscape" else "portrait"}.png").outputStream()
                .use { bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        rotate(false)

        File(out, "water-level-scope.txt").writeText(
            "Actual MainActivity > Tools hub > Water Level, BM 10.000 m, BS 1.250 m, two readings 0.500 and 1.000, " +
                "in the app's own Arabic layout, portrait and landscape. HI 11.250, Max RL 10.750, Min RL 10.250, Diff 0.500 " +
                "were read from the rendered text, not from the labels. Emulator visual evidence only: the arithmetic and " +
                "the PDF export are covered by their own tests.\n")
        assertTrue("Missing water level screenshots",
            out.listFiles().orEmpty().count { it.name.startsWith("water-level-") && it.extension == "png" && it.length() > 1000 } == 2)
    }
}
