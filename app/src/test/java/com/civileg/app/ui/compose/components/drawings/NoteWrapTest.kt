// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A note printed on a sheet must arrive whole.
 *
 * The failure this pins is a wrap that drops the end of a note: the sheet then carries a sentence that reads complete
 * and is not, which is worse than a missing line. So the assertion is not "it wrapped", it is that joining the wrapped
 * lines gives back the note word for word.
 */
class NoteWrapTest {

    /** A measurer with no canvas behind it: seven units per character, so the wrap points are deterministic. */
    private val widthOf: (String) -> Float = { it.length * 7f }

    @Test
    fun aShortNoteIsOneLineAndUnchanged() {
        val note = "Steel weight is an indicative ratio x concrete volume, not designed bars."
        assertEquals(listOf(note), wrapNoteLines(note, 10_000f, widthOf))
    }

    @Test
    fun aLongNoteWrapsAndKeepsEveryWord() {
        val note = "Steel weight is an indicative ratio x concrete volume, not designed bars; cost unavailable " +
            "because the page took no unit price for steel or for concrete on this run"
        val lines = wrapNoteLines(note, 280f, widthOf)
        assertTrue("the note must wrap at this width, got ${lines.size} line(s)", lines.size > 1)
        // Whole, word for word: nothing dropped at the tail and nothing dropped at a line break.
        assertEquals(note, lines.joinToString(" "))
        // The tail is asserted on the joined text, not on the last line: where a wrap lands is the measure's business,
        // and a note whose last words fall on the last line still ends with them. Asserting endsWith on the last line
        // tested where the wrap happened to fall, and it failed on a renderer that lost nothing.
        assertTrue(
            "the last words must survive: ${lines.joinToString(" | ")}",
            lines.joinToString(" ").endsWith("on this run")
        )
    }

    @Test
    fun aWordWiderThanTheSheetIsKeptWhole() {
        val long = "A".repeat(80)
        val lines = wrapNoteLines("see $long here", 70f, widthOf)
        assertTrue("the long word is not broken: $lines", lines.any { it == long })
        assertEquals("see $long here", lines.joinToString(" "))
    }

    @Test
    fun blankNotesProduceNoLines() {
        assertEquals(emptyList<String>(), wrapNoteLines("   ", 200f, widthOf))
    }
}
