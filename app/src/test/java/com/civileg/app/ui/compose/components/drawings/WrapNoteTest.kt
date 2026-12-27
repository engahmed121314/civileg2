// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WrapNoteTest {
    @Test
    fun wrapsAtWordBoundaryAndKeepsAllWords() {
        // hand check: "aaa bbb ccc ddd" at 7 chars: "aaa bbb" (7) | "ccc ddd" (7)
        val lines = wrapNote("aaa bbb ccc ddd", 7)
        assertEquals(listOf("aaa bbb", "ccc ddd"), lines)
    }

    @Test
    fun noLineExceedsLimitUnlessOneWordDoes() {
        val text = "Top bars cover to cover plus one 90 degree hook, no cut-off. Src: the design reference"
        val lines = wrapNote(text, 30)
        assertTrue(lines.all { it.length <= 30 })
        assertEquals(text, lines.joinToString(" "))
    }
}
