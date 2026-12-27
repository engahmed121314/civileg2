// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The staleness marker's rule, pinned.
 *
 * Two conditions came with it. A wrong flag is worse than none, so a re-typed number that means the same input must
 * never block an export: "5" over "5.0" is the same slab. And the marker says what changed, not only that something
 * did, so it carries the page's own field label and both values.
 */
class InputDriftTest {

    @Test
    fun `a number retyped in another shape is the same input`() {
        assertTrue(InputDrift.same("5", "5.0"))
        assertTrue(InputDrift.same("5", " 5 "))
        assertTrue(InputDrift.same("05.00", "5"))
        assertTrue(InputDrift.same("0.5", ".5"))
        assertTrue(InputDrift.same("500", "5e2"))
        assertTrue(InputDrift.same("-3", "-3.0"))
    }

    @Test
    fun `a different number is a change`() {
        assertFalse(InputDrift.same("5", "6"))
        assertFalse(InputDrift.same("5", "5.001"))
        assertFalse(InputDrift.same("5", ""))
    }

    @Test
    fun `text is compared trimmed and a blank is an absence`() {
        assertTrue(InputDrift.same("ECP", "ECP "))
        assertTrue(InputDrift.same("", "   "))
        assertFalse(InputDrift.same("ECP", "ecp"))
        assertFalse(InputDrift.same("ECP", "SBC"))
        // A word that does not parse as a number is compared as text.
        assertFalse(InputDrift.same("5 m", "5"))
    }

    @Test
    fun `only the fields that moved are reported, in page order`() {
        val was = linkedMapOf("Span" to "6.0", "Thickness" to "200", "fcu" to "30", "Code" to "ECP")
        val now = linkedMapOf("Span" to "6", "Thickness" to "250", "fcu" to "30.0", "Code" to "SBC")
        assertEquals(
            listOf(InputChange("Thickness", "200", "250"), InputChange("Code", "ECP", "SBC")),
            InputDrift.changes(was, now)
        )
    }

    @Test
    fun `a field that stopped being entered is a change, not a gap`() {
        val was = linkedMapOf("Edge offset" to "300")
        val now = linkedMapOf<String, String>()
        assertEquals(listOf(InputChange("Edge offset", "300", "")), InputDrift.changes(was, now))
    }

    @Test
    fun `the line names what changed and both values`() {
        val line = InputDrift.line(
            listOf(InputChange("Thickness", "200", "250"), InputChange("Code", "ECP", "SBC"))
        )
        assertEquals("Thickness: 200 -> 250; Code: ECP -> SBC", line)
    }

    @Test
    fun `a blank value reads as a dash rather than an empty gap`() {
        assertEquals("Edge offset: 300 -> -", InputDrift.line(listOf(InputChange("Edge offset", "300", ""))))
    }

    @Test
    fun `a long list is cut to three with a count`() {
        val changes = listOf(
            InputChange("A", "1", "2"), InputChange("B", "1", "2"), InputChange("C", "1", "2"),
            InputChange("D", "1", "2"), InputChange("E", "1", "2")
        )
        val line = InputDrift.line(changes)
        assertTrue(line, line.contains("A: 1 -> 2"))
        assertTrue(line, line.endsWith("and 2 more"))
        assertFalse("a cut list must not silently drop the count", line.contains("D:"))
    }

    @Test
    fun `nothing changed is an empty line, so a caller can test the list`() {
        assertEquals("", InputDrift.line(emptyList()))
        assertTrue(InputDrift.changes(linkedMapOf("Span" to "6"), linkedMapOf("Span" to "6.0")).isEmpty())
    }
}
