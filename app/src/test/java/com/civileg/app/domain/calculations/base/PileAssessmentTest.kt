package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The pile verdict, in three states. The case that matters is the second: a design the app declined to assess is not
 * a design that failed, and printing NOT SAFE beside it tells the reader his design failed when nobody checked it.
 */
class PileAssessmentTest {

    @Test
    fun `a design whose checks all ran and passed is safe`() {
        assertEquals(PileVerdict.SAFE, pileVerdict(isSafe = true, failedCheck = false, declinedCondition = false))
    }

    @Test
    fun `a declined condition with no failure is not established, not failed`() {
        // Settlement not computed, or the cap's strut-and-tie model not implemented: nothing failed, nothing was checked.
        assertEquals(PileVerdict.NOT_ESTABLISHED, pileVerdict(isSafe = false, failedCheck = false, declinedCondition = true))
    }

    @Test
    fun `a real failure still fails, whatever else was declined`() {
        assertEquals(PileVerdict.NOT_SAFE, pileVerdict(isSafe = false, failedCheck = true, declinedCondition = true))
        assertEquals(PileVerdict.NOT_SAFE, pileVerdict(isSafe = false, failedCheck = true, declinedCondition = false))
    }

    @Test
    fun `a no with nothing declined and nothing failed still reads as a failure`() {
        // isSafe false with neither a failed check nor a declined condition is a state the engine should not produce;
        // when it does, the conservative word is the one that cannot hide a failure.
        assertEquals(PileVerdict.NOT_SAFE, pileVerdict(isSafe = false, failedCheck = false, declinedCondition = false))
    }
}
