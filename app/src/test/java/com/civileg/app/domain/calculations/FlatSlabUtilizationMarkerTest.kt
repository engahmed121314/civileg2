package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabOutcome
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.sbc.SBCFlatSlab
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The geometry gate on both flat slab engines. A panel whose column is as wide as the span has no clear span, so it
 * has no design: the engine returns the refusal and no result at all. It used to return a result filled with zeros
 * and a 2.0 placeholder carrying a marker, which is the shape the sealed outcome exists to prevent - there is
 * nothing left for the display rule to print as 200%.
 */
class FlatSlabUtilizationMarkerTest {

    /** Column as wide as the short span (6000 mm default): the gate rejects the input before any check runs. */
    private fun blockedPanel() = FlatSlabInput(columnWidth = 6000.0, columnDepth = 400.0)

    @Test
    fun theAciGateRefusesAPanelWhoseColumnIsAsWideAsTheSpan() {
        val outcome = SBCFlatSlab().design(blockedPanel())
        assertTrue("the gate must refuse the panel, not return a placeholder", outcome is FlatSlabOutcome.OutOfScope)
        val refusal = (outcome as FlatSlabOutcome.OutOfScope).refusals.single()
        assertTrue("the refusal names the geometry: ${refusal.limitEn}", refusal.limitEn.contains("span"))
        assertNull("no code limit is involved, so no clause is cited", refusal.clause)
    }

    @Test
    fun theEcpGateRefusesAPanelWhoseColumnIsAsWideAsTheSpan() {
        val outcome = ECPFlatSlab().design(blockedPanel())
        assertTrue("the gate must refuse the panel, not return a placeholder", outcome is FlatSlabOutcome.OutOfScope)
        val refusal = (outcome as FlatSlabOutcome.OutOfScope).refusals.single()
        assertTrue("the refusal names the geometry: ${refusal.limitEn}", refusal.limitEn.contains("span"))
        assertNull("no code limit is involved, so no clause is cited", refusal.clause)
    }

    @Test
    fun aDesignedPanelIsNotAMarker() {
        val res = SBCFlatSlab().design(FlatSlabInput()).designed
        assertFalse("a panel that was designed carries a measured ratio", res.utilizationIsFailureMarker)
        assertNotNull("a designed panel has a ratio to print", UtilizationDisplay.displayRatio(res))
    }
}
