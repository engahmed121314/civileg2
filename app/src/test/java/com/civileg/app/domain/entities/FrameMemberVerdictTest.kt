package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The card's verdict order. FrameColumnDesign defaults to assessed = false and isSafe = false, so reading isSafe
 * first paints every unassessed column red; these cases pin the order that stops it.
 */
class FrameMemberVerdictTest {

    @Test
    fun `an unassessed member has no verdict even when isSafe is false`() {
        assertEquals(FrameMemberVerdict.NOT_ASSESSED, FrameMemberVerdict.of(assessed = false, isSafe = false))
    }

    @Test
    fun `an unassessed member has no verdict even when isSafe is true`() {
        assertEquals(FrameMemberVerdict.NOT_ASSESSED, FrameMemberVerdict.of(assessed = false, isSafe = true))
    }

    @Test
    fun `an assessed and safe member is safe`() {
        assertEquals(FrameMemberVerdict.SAFE, FrameMemberVerdict.of(assessed = true, isSafe = true))
    }

    @Test
    fun `an assessed and unsafe member fails`() {
        assertEquals(FrameMemberVerdict.FAIL, FrameMemberVerdict.of(assessed = true, isSafe = false))
    }

    @Test
    fun `isSafe cannot create a verdict on a member that was never assessed`() {
        for (isSafe in listOf(true, false)) {
            assertEquals(
                "assessed=false, isSafe=$isSafe",
                FrameMemberVerdict.NOT_ASSESSED,
                FrameMemberVerdict.of(assessed = false, isSafe = isSafe)
            )
        }
    }

    @Test
    fun `the default FrameColumnDesign carries no verdict`() {
        val d = FrameColumnDesign(memberId = 1)
        assertEquals(false, d.assessed)
        assertEquals(FrameMemberVerdict.NOT_ASSESSED, FrameMemberVerdict.of(assessed = d.assessed, isSafe = d.isSafe))
    }

    @Test
    fun `a failed check is a verdict even when the member was not assessed`() {
        // The column sheet needs this: a column outside the axial formula's domain can still fail its reinforcement
        // ratio, and that failure is a verdict, not a gap. Pinned here because the column status reads this function.
        assertEquals(FrameMemberVerdict.FAIL, FrameMemberVerdict.of(assessed = false, isSafe = true, failedCheck = true))
        assertEquals(FrameMemberVerdict.FAIL, FrameMemberVerdict.of(assessed = false, isSafe = false, failedCheck = true))
    }

    @Test
    fun `the frame card keeps the member order because its call site passes no per-check state`() {
        // FrameAnalysisScreen calls of(assessed, isSafe) and takes the default failedCheck = false.
        assertEquals(
            FrameMemberVerdict.NOT_ASSESSED,
            FrameMemberVerdict.of(assessed = false, isSafe = false, failedCheck = false)
        )
    }
}
