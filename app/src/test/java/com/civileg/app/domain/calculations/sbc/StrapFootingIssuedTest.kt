package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import com.civileg.core.engineering.StrapFootingIssueState
import com.civileg.core.engineering.StrapFootingIssued
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One explicit state decides whether the sheet, the schedule and the priced steel are issued, and the two blockers
 * stay apart: a mat that cannot be placed is a rejected design, a check that did not run is an incomplete one. There
 * is no nullable reason here, so a consumer cannot read a missing answer as permission.
 */
class StrapFootingIssuedTest {

    private val medium = StrapFootingDesignEngine.Inputs(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, 400.0
    )

    @Test
    fun aMatThatDoesNotFitIsBlockedAsRejectedAndSaysWhichMat() {
        val r = SBCStrapFooting().design(medium.copy(maxAggregateMm = 20.0))
        val state = StrapFootingIssued.issueState(r)
        assertTrue("expected Blocked, got $state", state is StrapFootingIssueState.Blocked)
        state as StrapFootingIssueState.Blocked
        assertEquals(listOf("Strap beam top"), state.unbuildableMats)
        assertTrue("nothing is unchecked in this case: ${state.unchecked}", state.unchecked.isEmpty())
        assertTrue(state.reasonEn, state.reasonEn.contains("withheld"))
        assertTrue(state.reasonEn, state.reasonEn.contains("cannot be placed"))
        assertTrue(state.reasonEn, state.reasonEn.contains("concrete geometry only"))
        assertTrue(state.reasonAr, state.reasonAr.contains("محجوبة"))
        assertFalse(StrapFootingIssued.matIsIssuable(r, StrapFootingIssued.MAT_TOP))
        assertTrue(StrapFootingIssued.matIsIssuable(r, StrapFootingIssued.MAT_BOTTOM))
    }

    @Test
    fun anUncheckedSpacingIsBlockedAsIncompleteAndNamesTheMissingInput() {
        val r = SBCStrapFooting().design(medium)
        val state = StrapFootingIssued.issueState(r)
        state as StrapFootingIssueState.Blocked
        assertTrue("this is not a rejected mat: ${state.unbuildableMats}", state.unbuildableMats.isEmpty())
        assertEquals(2, state.unchecked.size)
        assertTrue(state.reasonEn, state.reasonEn.contains("no nominal maximum aggregate was entered"))
        assertFalse("a missing input is not reported as a failed check", state.reasonEn.contains("cannot be placed"))
    }

    @Test
    fun aCodeWithNoRuleReadReportsThatRatherThanAGuess() {
        val r = ACIStrapFooting().design(medium.copy(maxAggregateMm = 20.0))
        val state = StrapFootingIssued.issueState(r)
        state as StrapFootingIssueState.Blocked
        assertTrue(state.reasonEn, state.reasonEn.contains("no clear-spacing rule has been read for this code"))
    }

    @Test
    fun aCleanSpacingDoesNotIssueADesignThatFailsAnotherCheck() {
        // Wide beam and an aggregate, so the spacing check is clean, but the soil cannot carry the pads: the issue
        // state must not be Issuable on the strength of the spacing check alone.
        val r = SBCStrapFooting().design(medium.copy(strapBeamWidth = 800.0, maxAggregateMm = 20.0, soilBearingCapacity = 100.0))
        val state = StrapFootingIssued.issueState(r)
        assertTrue("expected Blocked, got $state", state is StrapFootingIssueState.Blocked)
        state as StrapFootingIssueState.Blocked
        assertTrue("spacing is clean here: ${state.unbuildableMats} / ${state.unchecked}",
            state.unbuildableMats.isEmpty() && state.unchecked.isEmpty())
        // At 100 kPa the pads are re-sized for the soil and it is footing 1's own mat that then fails, which is still a
        // structural failure and still nothing to do with spacing. The gate must carry it either way.
        assertTrue("a structural failure is named: ${state.structuralFailures}", state.structuralFailures.isNotEmpty())
        assertTrue(state.structuralFailures.toString(), state.structuralFailures.contains("Footing 1 reinforcement"))
        assertTrue(state.reasonEn, state.reasonEn.contains("the design fails"))
    }

    @Test
    fun aDesignThatFitsIsIssuableWithNoBlockingState() {
        val r = SBCStrapFooting().design(medium.copy(strapBeamWidth = 800.0, maxAggregateMm = 20.0))
        assertEquals(StrapFootingIssueState.Issuable, StrapFootingIssued.issueState(r))
        assertTrue(StrapFootingIssued.matIsIssuable(r, StrapFootingIssued.MAT_TOP))
        assertTrue(StrapFootingIssued.matIsIssuable(r, StrapFootingIssued.MAT_BOTTOM))
    }
}
