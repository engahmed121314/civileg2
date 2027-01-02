package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A reopened record carries its settings review state. While the settings are unreviewed the record's passes are not
 * this record's passes, so the badge says NOT VERIFIED instead of SAFE.
 *
 * The precedence is the whole change, and it is one rule: the flag may only ever take a pass away, never a failure. A
 * member that fails keeps UNSAFE whatever the flag says, and a member the route could not check keeps NOT ASSESSED.
 * The flag is the third argument here, false meaning unreviewed.
 */
class SteelVerdictUnverifiedTest {

    @Test
    fun `an unsafe member on an unreviewed record stays UNSAFE`() {
        // The case the flag is most likely to get wrong: a failure that is also unverified must not be softened into
        // the grey state, because the design still fails and the engineer still has to fix it.
        assertEquals("UNSAFE", SteelVerdictText.label(assessed = true, isSafe = false, verified = false))
    }

    @Test
    fun `an unsafe member on a reviewed record is UNSAFE`() {
        assertEquals("UNSAFE", SteelVerdictText.label(assessed = true, isSafe = false, verified = true))
    }

    @Test
    fun `a safe member on an unreviewed record is NOT VERIFIED`() {
        assertEquals("NOT VERIFIED", SteelVerdictText.label(assessed = true, isSafe = true, verified = false))
    }

    @Test
    fun `a safe member on a reviewed record is SAFE`() {
        assertEquals("SAFE", SteelVerdictText.label(assessed = true, isSafe = true, verified = true))
    }

    @Test
    fun `a member the route could not check keeps NOT ASSESSED whatever the flag says`() {
        // NOT ASSESSED says more than NOT VERIFIED: nothing was computed for this member at all, which the flag cannot
        // change. Both readings of the flag must leave the words alone.
        assertEquals("NOT ASSESSED", SteelVerdictText.label(assessed = false, isSafe = false, verified = false))
        assertEquals("NOT ASSESSED", SteelVerdictText.label(assessed = false, isSafe = false, verified = true))
    }

    @Test
    fun `the two argument call reads as a reviewed record`() {
        // Existing call sites pass two flags only. The default must be the reviewed reading, so a screen that has not
        // been given a review state never dims a badge it has no reason to dim.
        assertEquals("SAFE", SteelVerdictText.label(assessed = true, isSafe = true))
        assertEquals("UNSAFE", SteelVerdictText.label(assessed = true, isSafe = false))
        assertEquals("NOT ASSESSED", SteelVerdictText.label(assessed = false, isSafe = false))
    }
}
