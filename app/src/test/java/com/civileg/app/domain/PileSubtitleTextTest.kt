package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile report's subtitle.
 *
 * The sheet read "Bored Pile | Ø1000×15.0m | 1 piles" on a single-pile design, and the count on that line is the first
 * number a reader meets. The section stays exactly as the drawing prints it, because the sheet-glyph checker reads a
 * diameter followed by a length in metres as a member section; a change to the section here would move that too.
 */
class PileSubtitleTextTest {

    @Test
    fun `a single pile takes the singular`() {
        val line = PileSubtitleText.of("Bored Pile", 1000.0, 15.0, 1)
        assertEquals("Bored Pile | Ø1000×15.0m | 1 pile", line)
        assertFalse("one pile must not print a plural: $line", line.contains("1 piles"))
    }

    @Test
    fun `more than one pile takes the plural`() {
        assertEquals("Bored Pile | Ø1000×15.0m | 2 piles", PileSubtitleText.of("Bored Pile", 1000.0, 15.0, 2))
        assertEquals("Bored Pile | Ø1000×15.0m | 12 piles", PileSubtitleText.of("Bored Pile", 1000.0, 15.0, 12))
    }

    @Test
    fun `no pile is a plural, not a singular`() {
        // A zero count is not a design, but the noun still has to agree with it rather than claim one pile.
        assertEquals("Bored Pile | Ø1000×15.0m | 0 piles", PileSubtitleText.of("Bored Pile", 1000.0, 15.0, 0))
    }

    @Test
    fun `the section is the diameter followed by the length in metres`() {
        val line = PileSubtitleText.of("Driven Pile", 600.0, 12.5, 3)
        assertTrue("section: $line", line.contains("Ø600×12.5m"))
        assertTrue("type: $line", line.startsWith("Driven Pile | "))
        assertEquals("Driven Pile | Ø600×12.5m | 3 piles", line)
    }
}
