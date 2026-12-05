package com.civileg.app.harness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reach rule as plain assertions, no Robolectric, no device. The numbers are the ones the sample
 * run measured: the page root stops at 1969 and the bottom navigation bar sits at 1969 to 2193, with
 * the Design Hub item at 713, 1993, 839, 2193. That item is on screen and tappable, and a rule that
 * subtracts the bar from the window calls it unreachable, which is what run 47483954256 did to seven
 * tests before any of them reached the page.
 */
class ReachRuleTest {
    private val window = ReachRect(0f, 0f, 1080f, 1969f)
    private val bar = ReachRect(0f, 1969f, 1080f, 2193f)

    @Test
    fun aControlInsideTheNavigationBarIsReachable() {
        val designHub = ReachRect(713f, 1993f, 839f, 2193f)
        val v = ReachRule.verdict(designHub, window, listOf(bar))
        assertTrue(v.text(), v.reachable)
        assertEquals(ReachCase.BAR_CONTROL, v.case)
    }

    @Test
    fun aControlBehindTheNavigationBarIsNotReachable() {
        val behind = ReachRect(700f, 1900f, 900f, 2100f)
        val v = ReachRule.verdict(behind, window, listOf(bar))
        assertFalse(v.text(), v.reachable)
        assertEquals(ReachCase.BEHIND_BAR, v.case)
    }

    @Test
    fun aCentreUnderTheKeyboardIsNotReachable() {
        val underKeyboard = ReachRect(100f, 1320f, 300f, 1520f)
        val v = ReachRule.verdict(underKeyboard, window, listOf(bar), keyboardTop = 1400f)
        assertFalse(v.text(), v.reachable)
        assertEquals(ReachCase.UNDER_KEYBOARD, v.case)
    }

    @Test
    fun aControlInsideTheWindowClearOfBothIsReachable() {
        val clear = ReachRect(100f, 100f, 300f, 200f)
        val v = ReachRule.verdict(clear, window, listOf(bar), keyboardTop = 1400f)
        assertTrue(v.text(), v.reachable)
        assertEquals(ReachCase.CLEAR, v.case)
    }

    @Test
    fun aControlWhoseBottomEdgeLandsOnTheBarTopEdgeIsReachable() {
        val onTheEdge = ReachRect(100f, 1800f, 300f, 1969f)
        val v = ReachRule.verdict(onTheEdge, window, listOf(bar))
        assertTrue(v.text(), v.reachable)
    }
}
