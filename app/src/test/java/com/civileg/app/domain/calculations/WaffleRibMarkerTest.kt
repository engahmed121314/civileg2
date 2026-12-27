// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleRibCalc
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle rib reports its ratio through UtilizationBearing, so a result that carries the failure marker
 * must also carry the name of the check that closed. An anonymous marker is the defect: the page and the
 * review sheet print "n/a" from it, and an n/a with no check named tells a reader a number is missing
 * without saying which one, or why.
 *
 * Both cases the engine can produce are covered: the rib that is designed but has no shear model, and the
 * rib that is refused outright. The refusal's own sentence is the name, so the two cannot drift apart.
 */
class WaffleRibMarkerTest {

    private fun design(wuKnM2: Double, shear: WaffleRibCalc.Shear?) = WaffleRibCalc.design(
        code = BeamBarLayout.Code.ECP,
        diameters = BeamBarLayout.DIAMETERS,
        flex = WaffleRibCalc.ecpFlex(25.0, 360.0, 120.0),
        ribWidth = 120.0,
        ribHeight = 400.0,
        ribSpacing = 600.0,
        clearSpan = 6000.0,
        wuKnM2 = wuKnM2,
        coverMm = 25.0,
        linkMm = 0.0,
        minAs = { _, asCalc -> asCalc },
        shear = shear,
        shearNotComputedNote = "Rib shear is not computed: no sourced concrete-shear procedure is implemented for this code's ribs, so the rib cannot be accepted",
        warnings = mutableListOf(),
        codeNotes = mutableListOf()
    )

    @Test
    fun `a designed rib with no shear model carries the marker and names the gate`() {
        val r = design(wuKnM2 = 10.0, shear = null)
        assertTrue("the rib itself is designed: bars are provided", r.flexureReinforcement.providedArea > 0.0)
        assertTrue("no shear model, so the ratio is not a measurement", r.utilizationIsFailureMarker)
        assertEquals("the closed gate is named", "rib shear capacity (concrete shear) was not formed", r.utilizationMarkerCheck)
    }

    @Test
    fun `a refused rib carries the gate's own reason as the check name`() {
        // 120 kN/m2 on a 600 mm rib spacing is 120 kN/m over a 6 m span: Mu = 540 kN.m, past any arrangement
        // of the allowed bars in a 120 mm web, so no candidate exists and the rib refuses.
        val r = design(wuKnM2 = 120.0, shear = null)
        assertTrue("a refused rib carries the marker", r.utilizationIsFailureMarker)
        val name = r.utilizationMarkerCheck
        assertNotNull("the refusal names the gate", name)
        assertTrue("the name is the refusal's own sentence, not a placeholder", name!!.startsWith("Rib flexure FAILS"))
        assertEquals("the name and the reported reason are the same string", r.warnings.first(), name)
    }
}
