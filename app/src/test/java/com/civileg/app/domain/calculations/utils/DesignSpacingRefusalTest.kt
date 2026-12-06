package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A design result carries its own bar spacing. When the design produced none, the result refuses instead of being filled
 * with the page's spacing input: a default may fill an input, never a result.
 *
 * This is the rule that stops the sheet printing O16@150 (the page default) against an engine that designed O16@125.
 */
class DesignSpacingRefusalTest {

    @Test
    fun `a design that produced no spacing refuses instead of taking the page default`() {
        try {
            requireDesignSpacing(0.0, "Isolated footing")
            fail("a zero spacing must not be replaced by a page default")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Isolated footing"))
            assertTrue(e.message!!.contains("no reinforcement mat is issued"))
        }
    }

    @Test
    fun `a negative spacing refuses too`() {
        try {
            requireDesignSpacing(-12.5, "Combined footing")
            fail("a negative spacing is not a spacing")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Combined footing"))
        }
    }

    @Test
    fun `a spacing the design produced is passed through unchanged`() {
        assertEquals(125.0, requireDesignSpacing(125.0, "Isolated footing"), 0.0)
        assertEquals(113.157, requireDesignSpacing(113.157, "Combined footing"), 1e-9)
    }

    @Test
    fun `a design that produced no bar diameter refuses too`() {
        try {
            requireDesignBarDiameter(0.0, "Isolated footing")
            fail("a zero diameter must not be replaced by a page default")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no bar diameter"))
            assertTrue(e.message!!.contains("no reinforcement mat is issued"))
        }
        assertEquals(16, requireDesignBarDiameter(16.0, "Isolated footing"))
        assertEquals(20, requireDesignBarDiameter(20.4, "Combined footing"))
    }
}
