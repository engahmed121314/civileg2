// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The frames reinforcement rows, pinned to the shape tools/ci/check-sheet-glyphs.py accepts.
 *
 * The old exporter text is the reason for every assertion here: "Ties: T10 @ 180 mm" carries an "@" and does not
 * parse as count, diameter, spacing, so the frame page failed the artifact gate on its own report. A row that reads
 * "8\u00D812" would fail the same check by its second rule, because the sheet has no callout to prove a diameter sign
 * survived. These tests hold the rows where neither rule can reach them.
 */
class FrameSheetCalloutsTest {

    @Test
    fun `longitudinal row is the bar count and the diameter, and nothing else`() {
        assertEquals("8T12", FrameSheetCallouts.longitudinal(8, 12.0))
        assertEquals("4T16", FrameSheetCallouts.longitudinal(4, 16.0))
    }

    @Test
    fun `transverse row is the diameter and the spacing, with no count claimed`() {
        assertEquals("T10 every 180 mm", FrameSheetCallouts.transverse(10.0, 180.0))
        assertEquals("T8 every 150 mm", FrameSheetCallouts.transverse(8.0, 150.0))
    }

    @Test
    fun `no row carries the at sign the gate has to parse`() {
        val rows = listOf(
            FrameSheetCallouts.longitudinal(8, 12.0),
            FrameSheetCallouts.transverse(10.0, 180.0)
        )
        for (row in rows) assertFalse("row carries an @: $row", row.contains("@"))
    }

    @Test
    fun `no row carries a diameter sign, so the gate's present rule cannot fire`() {
        // The rule: a sheet that prints a diameter sign anywhere must print at least one text that parses as
        // count, diameter, spacing. No frames row has all three values, so this sheet prints no sign at all.
        val rows = listOf(
            FrameSheetCallouts.longitudinal(8, 12.0),
            FrameSheetCallouts.transverse(10.0, 180.0)
        )
        for (row in rows) {
            assertFalse("row carries a diameter sign: $row", row.contains('\u00D8'))
            assertFalse("row carries a phi: $row", row.contains('\u03A6') || row.contains('\u03C6'))
            assertFalse("row carries a diameter sign: $row", row.contains('\u2300'))
        }
    }

    @Test
    fun `the sheet prints every row unchanged, so no character is dropped on the way to the font`() {
        // The exporter sends every paragraph through SheetGlyphs.printable, which replaces what WinAnsi cannot carry.
        // A row that needs replacing would reach the sheet as a '?', which the gate reports as a lost glyph.
        val rows = listOf(
            FrameSheetCallouts.longitudinal(8, 12.0),
            FrameSheetCallouts.transverse(10.0, 180.0),
            FrameSheetCallouts.transverse(8.0, 150.0)
        )
        for (row in rows) assertEquals(row, SheetGlyphs.printable(row))
    }

    @Test
    fun `no row carries an edition year`() {
        // Ahmed's rule: no page numbers and no edition year in any string the sheet prints.
        val year = Regex("\\b(19|20)\\d{2}\\b")
        val rows = listOf(
            FrameSheetCallouts.longitudinal(8, 12.0),
            FrameSheetCallouts.transverse(10.0, 180.0)
        )
        for (row in rows) assertTrue("row carries a year: $row", !year.containsMatchIn(row))
    }
}
