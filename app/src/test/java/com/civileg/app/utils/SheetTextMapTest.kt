// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one map every sheet's text goes through, checked character by character.
 *
 * Two defects put this here. A diameter sign the PDF font could not encode printed as nothing, so "32⌀14 @ 250"
 * reached the paper as "3214 @ 250" and read as a different callout; and a comparison sign the DXF could not carry
 * became a raw escape, so the same line read "4.23?0.75" on one sheet and "4.23\\U+22120.75" in the file beside it.
 *
 * The rule the map now follows: a character with a form that reads the same is mapped to it, a character with no such
 * form is refused and the label that needs it is rewritten, and a byte that should never have been in a string is
 * printed as the marker and reported. A refusal is never a marker: "?" in the middle of "4.23 ? 0.75" is read as a
 * number, and that is worse than the label being withheld.
 */
class SheetTextMapTest {

    /** Every character the map turns into a form that reads the same, and the form. */
    private val mapped = mapOf(
        '\u03A6' to "\u00D8", '\u03C6' to "\u00D8", '\u2300' to "\u00D8", '\u00D8' to "\u00D8", '\u00F8' to "\u00D8",
        '\u2192' to "->",
        '\u2264' to "<=", '\u2265' to ">=", '\u2248' to "~=", '\u2245' to "~=",
        '\u00D7' to "x", '\u00F7' to "/",
        '\u00B2' to "^2", '\u00B3' to "^3", '\u00B5' to "u",
        '\u221A' to "sqrt", '\u0394' to "delta", '\u03A3' to "sum",
        '\u2013' to "-", '\u2014' to "-", '\u2212' to "-",
        '\u2018' to "'", '\u2019' to "'", '\u201C' to "\"", '\u201D' to "\"", '\u2032' to "'", '\u2033' to "\"",
        '\u2022' to "\u00B7",
        '\u0660' to "0", '\u0669' to "9", '\u06F0' to "0", '\u06F9' to "9"
    )

    @Test
    fun everyCharacterWithAnHonestFormIsMappedToIt() {
        for ((ch, expected) in mapped) {
            val converted = SheetGlyphs.toWinAnsi("x${ch}y")
            assertEquals("U+%04X".format(ch.code), "x${expected}y", converted.text)
            assertTrue("U+%04X is mapped, not refused".format(ch.code), converted.printable)
        }
    }

    @Test
    fun theMinusSignIsMappedToAHyphenOnPurpose() {
        // Mapped, not refused: a reader sees the same minus, every font carries it, and "-0.5" is the number the row
        // computed. Refusing it printed a withheld sentence in place of a comparison on every sheet that carries one.
        val converted = SheetGlyphs.toWinAnsi("4.23\u22120.75")
        assertEquals("4.23-0.75", converted.text)
        assertTrue("the minus is not a refusal", converted.printable)
        assertFalse("and no marker", converted.text.contains("?"))
    }

    @Test
    fun aCharacterWithNoHonestFormIsRefusedAndNothingStandsInForIt() {
        // An Arabic letter on an English sheet has no ASCII form that reads the same, so it is refused: the label is
        // rewritten or printed in English, and the sheet never shows a marker where a word belongs.
        val converted = SheetGlyphs.toWinAnsi("6-5-3-6 (\u0623)")
        assertFalse("the letter is refused", converted.printable)
        assertEquals(listOf('\u0623'), converted.refused)
        assertFalse("and no marker in its place", converted.text.contains("?"))
    }

    @Test
    fun aRefusedStringPrintsTheWithheldSentenceRatherThanAMarker() {
        val withheld = SheetGlyphs.printable("6-5-3-6 (\u0623)")
        assertTrue("the refusal names itself: $withheld", withheld.startsWith(SheetGlyphs.WITHHELD))
        assertTrue("and names the character so the label can be found: $withheld", withheld.contains("U+0623"))
        assertFalse("no marker", withheld.contains("?"))
        assertFalse("and no marker in the label's place", withheld.contains("()"))
    }

    @Test
    fun aControlByteKeepsItsMarkerAndIsReported() {
        // A byte that reached a string by accident is not a label to rewrite: it is reported, and the marker is how a
        // reader sees that something got in.
        val converted = SheetGlyphs.toWinAnsi("ECP 203 \u0007 300")
        assertEquals("ECP 203 ? 300", converted.text)
        assertEquals(listOf('\u0007'), converted.replaced)
        assertTrue("a reported byte is not a refusal", converted.printable)
    }

    @Test
    fun theDxfWriterUsesTheSameMap() {
        // The two writers disagreed about one character, which is how the same callout read two different ways on the
        // paper and in the file beside it. The DXF now adds only the AutoCAD codes, and refuses what the map refuses.
        val refused = callout("6-5-3-6 (\u0623)")
        assertTrue("the DXF refuses rather than inventing a hyphen: $refused", refused.startsWith(SheetGlyphs.WITHHELD))
        assertFalse("and prints no marker: $refused", refused.contains("?"))
        assertEquals("and the minus sign is printed as a hyphen, not withheld", "4.23-0.75", callout("4.23\u22120.75"))
        assertTrue("the DXF still prints the diameter code", callout("32\u230014 @ 250").contains("%%c"))
        assertTrue("and the degree code", callout("2\u00B0").contains("%%d"))
        assertEquals("and an honest form arrives as itself", "4.23 - 0.75", callout("4.23 \u2013 0.75"))
    }

    /** The text as the DXF writes it, read back out of the file the exporter produces. */
    private fun callout(text: String): String {
        // A fresh exporter per call: it accumulates the entities it is given, so a reused one answers with the first
        // string it was handed.
        val dxf = DxfExporter().renderToString(DxfDrawable { ex -> ex.addText(0.0, 0.0, text, 2.5, "TEXT") })
        val lines = dxf.lines().map { it.trim() }
        var entity = ""
        val texts = ArrayList<String>()
        for (i in 0 until lines.size - 1 step 2) {
            if (lines[i] == "0") entity = lines[i + 1]
            if (lines[i] == "1" && entity == "TEXT") texts.add(lines[i + 1])
        }
        return texts.firstOrNull { it.isNotBlank() } ?: ""
    }
}
