// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode

/**
 * The beam page's steel-grade picker.
 *
 * The page opens with no grade selected, because the grade has to be the engineer's choice, so every harness that
 * asks the beam page to design has to choose one first. That lives here rather than in each test file: one place to
 * change when the chip tag changes, and a missing chip stops the test by name instead of letting a design run with
 * no grade chosen.
 */
object BeamGradePicker {
    /** A grade Table 4-1 prints, used by harnesses that have no reason to prefer one. */
    const val DEFAULT_GRADE = 420

    fun select(rule: ComposeTestRule, grade: Int = DEFAULT_GRADE) {
        val tag = "chip_fy_$grade"
        val matcher = hasTestTag(tag)
        // The picker sits inside the page's LazyColumn, so scroll it into the composition before clicking.
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(matcher) }
        rule.waitForIdle()
        val nodes = rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
        check(nodes.isNotEmpty()) {
            "Beam steel-grade picker: no chip tagged '$tag' on the page. The picker moved, or the page did not " +
                "open, and the design would run with no grade chosen - stopping here rather than proceeding."
        }
        rule.onAllNodes(matcher, useUnmergedTree = true)[0].performClick()
        rule.waitForIdle()
        // The click is not the choice: a chip that did not take it would leave the beam designing with no grade, and
        // the case would report on whatever the page defaulted to.
        check(rule.onAllNodes(matcher and isSelected(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) {
            "Beam steel-grade picker: chip '$tag' is not selected after the click, so the design would run with no grade chosen"
        }
    }
}
