// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quantities card's concrete row. A volume that was never computed is not a zero: the waffle path issues no
 * take-off and says so in the notes, so the row points at them instead of printing a computed-looking 0.00.
 * Digit formatting follows the device locale, so these assert the branch and the unit rather than the digits.
 */
class ConcreteQuantityTextTest {

    @Test
    fun `a computed volume prints as a volume`() {
        val text = concreteQuantityText(9.4, perMetreOfWidth = false)
        assertFalse("a positive volume must not print the not-computed text; actual \"$text\"",
            text == "NOT COMPUTED, see the notes")
        assertTrue("a positive volume must carry the cubic metre unit; actual \"$text\"", text.contains("m³"))
        assertFalse("a panel volume must not claim a per-metre basis; actual \"$text\"", text.contains("/m of width"))
    }

    @Test
    fun `a per-metre volume says so`() {
        val text = concreteQuantityText(0.9, perMetreOfWidth = true)
        assertTrue("a strip volume must state its basis; actual \"$text\"", text.endsWith("/m of width"))
    }

    @Test
    fun `a volume that was never computed names the notes instead of printing zero`() {
        val text = concreteQuantityText(0.0, perMetreOfWidth = false)
        assertEquals("a zero volume must not print as a number; actual \"$text\"",
            "NOT COMPUTED, see the notes", text)
        assertTrue("the zero row must name where the reason is; actual \"$text\"", text.contains("notes"))
        assertFalse("the zero row must not carry a unit; actual \"$text\"", text.contains("m³"))
    }

    @Test
    fun `a result that issued no take-off names the notes even if its volume is positive`() {
        // The flag is the result's own statement, and it wins over the value: a path that issued no take-off must not
        // print a number, whatever the field holds. Inferring this from "> 0.0" alone could not tell the two apart.
        val text = concreteQuantityText(9.4, perMetreOfWidth = false, computed = false)
        assertEquals("a result that states its quantities were not computed must not print one; actual \"$text\"",
            "NOT COMPUTED, see the notes", text)
    }

    @Test
    fun `the default keeps a computed result printing its volume`() {
        val text = concreteQuantityText(9.4, perMetreOfWidth = false, computed = true)
        assertFalse("a computed volume must not be withheld; actual \"$text\"",
            text == "NOT COMPUTED, see the notes")
    }

    @Test
    fun `a per-metre zero still names the notes`() {
        val text = concreteQuantityText(0.0, perMetreOfWidth = true)
        assertEquals("a per-metre zero must not print as a number; actual \"$text\"",
            "NOT COMPUTED, see the notes", text)
    }
}
