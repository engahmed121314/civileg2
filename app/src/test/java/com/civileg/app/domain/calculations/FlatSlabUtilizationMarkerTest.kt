// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.sbc.SBCFlatSlab
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The geometry gate on both flat slab engines. A panel whose column is as wide as the span is not designed at all,
 * so the engine's 2.0 is a placeholder and not a ratio. The result has to say so, name the gate in the words the page
 * already shows, and the display rule has to print n/a instead of 200%.
 */
class FlatSlabUtilizationMarkerTest {

    /** Column as wide as the short span (6000 mm default): the gate rejects the input before any check runs. */
    private fun blockedPanel() = FlatSlabInput(columnWidth = 6000.0, columnDepth = 400.0)

    @Test
    fun theAciGateResultCarriesAMarkerAndNamesTheGate() {
        val res = SBCFlatSlab().design(blockedPanel())
        assertTrue("the gate must be marked, or the page prints 200%", res.utilizationIsFailureMarker)
        assertEquals("the engine value stays untouched for other consumers", 2.0, res.utilizationRatio, 0.0)
        assertNull("nothing was computed, so there is no ratio to show", UtilizationDisplay.displayRatio(res))
        val named = UtilizationDisplay.markerCheckName(res)
        assertNotNull("an n/a must never be anonymous", named)
        assertTrue("the marker repeats the words the page already shows: $named", named != null && res.warnings.contains(named))
        assertNotNull("the basis must say what the ratio stands for", res.utilizationBasis)
    }

    @Test
    fun theEcpGateResultCarriesAMarkerAndNamesTheGate() {
        val res = ECPFlatSlab().design(blockedPanel())
        assertTrue("the gate must be marked, or the page prints 200%", res.utilizationIsFailureMarker)
        assertEquals("the engine value stays untouched for other consumers", 2.0, res.utilizationRatio, 0.0)
        assertNull("nothing was computed, so there is no ratio to show", UtilizationDisplay.displayRatio(res))
        val named = UtilizationDisplay.markerCheckName(res)
        assertNotNull("an n/a must never be anonymous", named)
        assertTrue("the marker repeats the words the page already shows: $named", named != null && res.warnings.contains(named))
        assertNotNull("the basis must say what the ratio stands for", res.utilizationBasis)
    }

    @Test
    fun aDesignedPanelIsNotAMarker() {
        val res = SBCFlatSlab().design(FlatSlabInput())
        assertFalse("a panel that was designed carries a measured ratio", res.utilizationIsFailureMarker)
        assertNotNull("a designed panel has a ratio to print", UtilizationDisplay.displayRatio(res))
    }
}
