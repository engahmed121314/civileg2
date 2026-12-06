package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which connection types design bolts and which design welds on the connections tab.
 *
 * Regression this pins: commit b9b4991c narrowed the bolt test from "type < 3 or slip-critical" to
 * "type < 2 or slip-critical" so a welded connection would stop designing bolts. That was right for
 * welded (2) and wrong for combined (3): the combined option hid its bolt card, designed the weld
 * only, and kept a label that says weld plus bolts. The first test fails on that condition.
 */
class ConnectionTabRulesTest {

    @Test
    fun `combined connection designs bolts and a weld`() {
        assertTrue("combined (3) must design bolts", ConnectionTabRules.designsBolts(3))
        assertTrue("combined (3) must design a weld", ConnectionTabRules.designsWeld(3))
    }

    @Test
    fun `welded connection designs a weld and no bolts`() {
        assertTrue("welded (2) must design a weld", ConnectionTabRules.designsWeld(2))
        assertFalse("welded (2) must not design bolts", ConnectionTabRules.designsBolts(2))
    }

    @Test
    fun `bolted and slip-critical connections design bolts and no weld`() {
        listOf(0, 1, 4).forEach { type ->
            assertTrue("type $type must design bolts", ConnectionTabRules.designsBolts(type))
            assertFalse("type $type must not design a weld", ConnectionTabRules.designsWeld(type))
        }
    }
}
