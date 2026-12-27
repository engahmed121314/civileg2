// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The plan band's reinforcement texts, against the rule the sheet's glyph check enforces.
 *
 * The check reads every text carrying "@" as a bar callout and requires count, diameter, spacing and nothing else, so
 * "B1 BOTTOM 5Ø12 @ 200 mm" - the shape the raft sheet printed, with the tag and the label in front of the bars -
 * fails it on every sheet that carries it. The two texts are separated for that reason: the label alone, and the
 * callout alone.
 *
 * The pattern below is the same expression tools/ci/check-sheet-glyphs.py uses on the exported PDF, so a string that
 * passes here passes the check for the same reason; SheetGlyphsTest states the same rule for the sheet's other rows.
 */
class SheetBarCalloutTest {

    private val callout = Regex("^(\\d{1,3})[\u00D8\u03A6\u03C6\u2300](\\d{1,2})\\s*@\\s*(\\d{1,3})(\\s*mm)?$")

    @Test
    fun `the band callout parses as count, diameter, spacing`() {
        val text = SheetBarCallout.of(count = 5, diaMm = 12.0, spacingMm = 200.0)
        assertEquals("5\u00D812 @ 200 mm", text)
        val m = callout.matchEntire(text)
        assertTrue("the sheet's callout check must parse it: $text", m != null)
        assertEquals("the band's own bar count", "5", m!!.groupValues[1])
        assertEquals("12", m.groupValues[2])
        assertEquals("200", m.groupValues[3])
    }

    @Test
    fun `the label carries neither a diameter sign nor an at sign`() {
        val label = SheetBarCallout.label("B1", "BOTTOM")
        assertEquals("B1 BOTTOM", label)
        assertFalse("a label in front of the bars is what the check rejects: $label", label.contains("@"))
        assertFalse("no diameter sign in a label: $label", label.contains("\u00D8"))
        assertNull("the label must not parse as a callout", callout.matchEntire(label))
    }

    @Test
    fun `a row with no spacing keeps its count and diameter and prints no at sign`() {
        val text = SheetBarCallout.of(count = 7, diaMm = 16.0, spacingMm = 0.0)
        assertEquals("7\u00D816", text)
        assertFalse("no spacing entered, so no callout claim about one: $text", text.contains("@"))
    }

    @Test
    fun `a row with no count never prints an at sign without a count`() {
        // "Ø12 @ 200 mm" carries "@" with no count and fails the check, so the spacing stays off the callout.
        val text = SheetBarCallout.of(count = 0, diaMm = 12.0, spacingMm = 200.0)
        assertEquals("\u00D812", text)
        assertFalse(text.contains("@"))
    }

    @Test
    fun `the diameter is the drawn glyph, not the schedule's grade letter`() {
        val text = SheetBarCallout.of(count = 5, diaMm = 12.0, spacingMm = 200.0)
        assertFalse("a T in the callout is the bar mark's business, not the plan's: $text", text.contains("T"))
        assertTrue("the diameter glyph is what the check reads: $text", text.contains("\u00D8"))
    }

    @Test
    fun `no edition year is printed in either text`() {
        val texts = listOf(
            SheetBarCallout.label("B1", "BOTTOM"),
            SheetBarCallout.of(5, 12.0, 200.0)
        )
        texts.forEach { t ->
            assertFalse("no four-digit year on a sheet: $t", Regex("(19|20)\\d{2}").containsMatchIn(t))
        }
    }

    @Test
    fun `the run count is the bars the drawing loop places, cover to cover`() {
        // A 6000 mm run with 25 mm cover and 200 mm spacing: floor(5950 / 200) + 1 = 30 bars, one at each end.
        assertEquals(30, SheetBarCallout.runCount(6000.0, 25.0, 200.0))
        assertEquals("one bar fits a run no wider than the cover", 1, SheetBarCallout.runCount(200.0, 25.0, 200.0))
        assertEquals("no run at all", 0, SheetBarCallout.runCount(40.0, 25.0, 200.0))
        assertEquals("no spacing, no count", 0, SheetBarCallout.runCount(6000.0, 25.0, 0.0))
    }

    @Test
    fun `the spacing text keeps every number and claims no callout`() {
        val text = SheetBarCallout.spacingText(30, 12.0, 200.0)
        assertEquals("30\u00D812, SPACING 200 mm", text)
        assertFalse("a text with no at sign is not a callout: $text", text.contains("@"))
        assertNull("the check reads only texts with an at sign as callouts", callout.matchEntire(text))
    }

    @Test
    fun `a fractional spacing is floored, never rounded up`() {
        // A printed spacing larger than the design needs is a bar further apart than the design allows, so 142.857
        // prints 142 and a revert to rounding fails here on 143.
        assertEquals("5\u00D812 @ 142 mm", SheetBarCallout.of(count = 5, diaMm = 12.0, spacingMm = 142.857))
        assertEquals("5\u00D812, SPACING 142 mm", SheetBarCallout.spacingText(5, 12.0, 142.857))
        assertFalse("never the rounded 143", SheetBarCallout.of(5, 12.0, 142.857).contains("143"))
    }
}
