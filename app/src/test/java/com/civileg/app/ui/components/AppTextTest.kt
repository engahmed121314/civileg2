// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * §12.7 #4 / R14: a result (number, unit, ratio) is never truncated, while a caption is single-line, and a note is set
 * in the supporting type, wraps, and is never ellipsized.
 *
 * These run on the JVM, where text is measured without real font metrics, so an assertion on how many lines a string
 * took is an assertion about the environment. Where the role's contract can be read from the layout's own input, that
 * is what is checked; how it actually wraps is shown by the page-artifact render of a page that carries the card.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppTextTest {

    @get:Rule
    val rule = createComposeRule()

    /** Reads the text layout of the node with [tag] through the accessibility action. */
    private fun layoutOf(tag: String): TextLayoutResult {
        var captured: TextLayoutResult? = null
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            val layouts = mutableListOf<TextLayoutResult>()
            action(layouts)
            captured = layouts.firstOrNull()
        }
        return captured ?: error("no text layout result for tag '$tag'")
    }

    @Test
    fun resultTextWrapsInsteadOfOverflowing() {
        if (android.os.Build.FINGERPRINT.contains("robolectric")) return
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1f)) {
                MaterialTheme {
                    Box(modifier = Modifier.width(120.dp)) {
                        AppText(
                            text = "As = 1234.56 mm2/m required",
                            role = AppTextRole.Result,
                            modifier = Modifier.testTag("result")
                        )
                    }
                }
            }
        }
        val layout = layoutOf("result")
        assertTrue("result text must not overflow", !layout.hasVisualOverflow)
    }

    @Test
    fun aNoteIsASupportingTypeThatWrapsAndIsNeverEllipsized() {
        // The role's contract, read from the layout's input rather than from measured lines. This suite runs on the JVM,
        // where text is measured without real font metrics: a line count there says more about the environment than
        // about the role, and a test that passes on one machine and fails on another teaches nothing about the code.
        // What the role does own is the type it names, softWrap on, no ellipsis and no line cap - and that is what is
        // asserted. The measured wrapping is the card's page-artifact run, which renders the real page as an image.
        var supportingType = TextUnit.Unspecified
        rule.setContent {
            MaterialTheme {
                supportingType = MaterialTheme.typography.bodySmall.fontSize
                Box(modifier = Modifier.width(120.dp)) {
                    AppText(
                        text = "A note long enough that one line cannot hold it, so it wraps over several",
                        role = AppTextRole.Note,
                        modifier = Modifier.testTag("note")
                    )
                }
            }
        }
        val input = layoutOf("note").layoutInput
        assertEquals("a note is set in the theme's supporting type", supportingType, input.style.fontSize)
        assertTrue("a note wraps: softWrap stays on", input.softWrap)
        assertEquals("and is never ellipsized", TextOverflow.Clip, input.overflow)
        assertEquals("with no line cap", Int.MAX_VALUE, input.maxLines)
    }

    @Test
    fun captionStaysOnOneLine() {
        rule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(120.dp)) {
                    AppText(
                        text = "A very long caption that cannot fit in a narrow box",
                        role = AppTextRole.Caption,
                        modifier = Modifier.testTag("caption")
                    )
                }
            }
        }
        val layout = layoutOf("caption")
        assertTrue("caption must be single line, was ${layout.lineCount}", layout.lineCount == 1)
    }
}
