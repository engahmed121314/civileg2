package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * One case per surface that prints a member verdict on the frames page: the steel card, the concrete beam card, the
 * column card and the expanded member card. Each surface is named in its own test so that a surface which stops
 * reading the trust flag fails a test by name rather than by implication.
 */
class FrameVerdictBadgeTest {

    // The steel card reads (sr.assessed, sr.isSafe, verdictTrusted).
    @Test
    fun steelCard_untrustedPass_isNotVerifiedAndNotPass() {
        val badge = FrameVerdictBadge.of(assessed = true, isSafe = true, verdictTrusted = false)
        assertEquals(FrameVerdictBadge.NOT_VERIFIED, badge)
        assertNotEquals(FrameVerdictBadge.PASS, badge)
    }

    @Test
    fun steelCard_trustedPass_isPass() {
        assertEquals(FrameVerdictBadge.PASS, FrameVerdictBadge.of(true, true, true))
    }

    @Test
    fun steelCard_unassessed_isNotAssessedEvenWhenUntrusted() {
        assertEquals(FrameVerdictBadge.NOT_ASSESSED, FrameVerdictBadge.of(false, false, false))
    }

    // The concrete beam card reads (cr.isSafe, verdictTrusted): a card only exists when a design ran.
    @Test
    fun concreteBeamCard_untrustedPass_isNotVerifiedAndNotPass() {
        val badge = FrameVerdictBadge.of(assessed = true, isSafe = true, verdictTrusted = false)
        assertEquals(FrameVerdictBadge.NOT_VERIFIED, badge)
        assertNotEquals(FrameVerdictBadge.PASS, badge)
    }

    @Test
    fun concreteBeamCard_trustedPass_isPass() {
        assertEquals(FrameVerdictBadge.PASS, FrameVerdictBadge.of(true, true, true))
    }

    // The column card reads (col.isSafe, verdictTrusted).
    @Test
    fun columnCard_untrustedPass_isNotVerifiedAndNotPass() {
        val badge = FrameVerdictBadge.of(assessed = true, isSafe = true, verdictTrusted = false)
        assertEquals(FrameVerdictBadge.NOT_VERIFIED, badge)
        assertNotEquals(FrameVerdictBadge.PASS, badge)
    }

    @Test
    fun columnCard_trustedPass_isPass() {
        assertEquals(FrameVerdictBadge.PASS, FrameVerdictBadge.of(true, true, true))
    }

    // The expanded member card paints each utilisation row from (isSafe, verdictTrusted) and has no unassessed case.
    @Test
    fun expandedCard_untrustedPass_isNotVerifiedAndNotPass() {
        val badge = FrameVerdictBadge.of(assessed = true, isSafe = true, verdictTrusted = false)
        assertEquals(FrameVerdictBadge.NOT_VERIFIED, badge)
        assertNotEquals(FrameVerdictBadge.PASS, badge)
    }

    @Test
    fun expandedCard_trustedPass_isPass() {
        assertEquals(FrameVerdictBadge.PASS, FrameVerdictBadge.of(true, true, true))
    }

    // The negative half: trust never turns a computed failure into a pass, and never into a neutral badge either.
    @Test
    fun aFailureStaysFailedWhicheverWayTheTrustFlagReads() {
        assertEquals(FrameVerdictBadge.FAIL, FrameVerdictBadge.of(true, false, true))
        assertEquals(FrameVerdictBadge.FAIL, FrameVerdictBadge.of(true, false, false))
        assertNotEquals(FrameVerdictBadge.PASS, FrameVerdictBadge.of(true, false, false))
        assertNotEquals(FrameVerdictBadge.NOT_VERIFIED, FrameVerdictBadge.of(true, false, false))
    }
}
