// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.UtilizationBearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A waffle result says when its ratio is a stand-in, and the slabs page can only print that if the result is a
 * `UtilizationBearing` that names what stopped. Before this the waffle carried a marker and no name, so a refused
 * waffle, and a code whose waffle page designs no ribs at all, printed an n/a that said nothing about why.
 */
class WaffleSlabResultMarkerTest {

    @Test
    fun `a refusal names its reason as the check`() {
        val r = WaffleSlabDesign.refused("the panel is outside the span the reference covers")
        val bearing: UtilizationBearing = r
        assertTrue("a refusal is not a measurement", bearing.utilizationIsFailureMarker)
        assertEquals("the panel is outside the span the reference covers", bearing.utilizationMarkerCheck)
        assertNull("a refusal measured nothing", bearing.utilizationMeasuredRatio)
    }

    @Test
    fun `a page that designs no ribs names the reason it gives for that`() {
        // What the SBC and ACI waffle pages return: a 0.0 stand-in with the reason no rib design exists.
        val reason = "no rib reinforcement is designed on this page: the rib demand needs a two-way panel analysis"
        val r = WaffleSlabDesign.WaffleSlabResult(
            isSafe = false, utilizationRatio = 0.0, assessed = false,
            utilizationIsFailureMarker = true, ribDesignNotComputedReason = reason
        )
        assertTrue("a 0.0 stand-in is not a measurement", (r as UtilizationBearing).utilizationIsFailureMarker)
        assertEquals(reason, r.utilizationMarkerCheck)
    }

    @Test
    fun `a designed waffle names nothing and keeps its ratio`() {
        val r = WaffleSlabDesign.WaffleSlabResult(isSafe = true, utilizationRatio = 0.42, assessed = true)
        assertFalse("a designed waffle measured its ratio", (r as UtilizationBearing).utilizationIsFailureMarker)
        assertNull("a designed waffle has no check to name", r.utilizationMarkerCheck)
        assertEquals(0.42, r.utilizationRatio, 0.0)
    }
}
