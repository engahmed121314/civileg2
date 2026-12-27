// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * The flat slab safety card in both of its states, captured from the real page.
 *
 * The marked state is reached the way a user reaches it: Lx 3.0 m against a 4000 mm column is the engine's
 * geometry gate (lx <= columnWidth), the one place on this page where a result exists and nothing was compared
 * to a limit. So the frame is evidence that the state is reachable, not only that the composable renders.
 *
 * Both frames land in files/drawing-samples/flatslab-na/, which tools/ci/run-instrumentation-samples.sh pulls
 * out of the app's own files and uploads as the actual-drawing-samples artifact on the pull request.
 *
 * Two frames and not one: the page shows one result at a time, so a single image cannot hold the number and the
 * n/a side by side without compositing two screenshots into a picture that no screen ever showed.
 */
class FlatSlabNaCardUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "flatslab-na") }

    /**
     * A bare percentage on its own line is the gauge, and nothing else on this page starts with one: every other
     * percentage sits inside a sentence or a table cell. Same reading as FlatSlabSampleUiTest uses.
     */
    private fun gaugeLine(): String? = k.lastDump.lineSequence().map { it.trim() }.firstOrNull {
        Regex("^[0-9]+(?:\\.[0-9]+)?%$").matches(it) ||
            Regex("^[0-9]+(?:\\.[0-9]+)?%\\s+Utilization").containsMatchIn(it)
    }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Flat Slab"))
        k.waitTextChanged(before)
        k.toTop()
        k.dump("$case-result")
    }

    @Test fun flatSlabCardShowsTheNumberAndTheNa() {
        k.open("home_flat_slab")
        k.step("designed") {
            k.tapClickable(hasText("ECP 203"))
            k.tapClickable(hasText("INTERIOR"))
            k.setField("Slab Thk (mm)", "250")
            design("designed")
            val gauge = gaugeLine()
            if (gauge == null) k.failures += "DESIGNED: the page prints no utilisation gauge, so the number side " +
                "of the card is not in this artifact"
            k.shot("flat-slab-designed")
            k.shotCard("flat-slab-designed-card", k.L("Utilization Ratio"))
        }
        k.step("na-geometry-gate") {
            // The engine's geometry gate, through the page's own inputs: a column as wide as the span.
            k.setField("Lx (m)", "3.0")
            k.setField("Col Width (mm)", "4000")
            design("na")
            k.expect("na", "n/a", "Utilization Ratio")
            val named = k.dumpHas("Invalid spans: column wider than span") ||
                k.dumpHas("بحور غير صالحة: عرض العمود أكبر من البحر")
            if (!named) k.failures += "NA: the card prints n/a without naming the check that was not formed"
            val gauge = gaugeLine()
            if (gauge != null) k.failures += "NA: the card still prints a percentage ($gauge), so the ring was " +
                "given a ratio for a result that was never computed"
            k.shot("flat-slab-na")
            k.shotCard("flat-slab-na-card", k.L("Utilization Ratio"))
        }
        k.finish()
    }
}
