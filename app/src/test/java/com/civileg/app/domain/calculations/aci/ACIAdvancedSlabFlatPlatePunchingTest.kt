// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain flat plate punching demand, ACI 22.6.4.1. The page enters the panel in metres and the punching arithmetic
 * works in millimetres; feeding metres made the net loaded area negative, so the demand came out negative and the
 * check passed. Panel 6 x 6 m, 200 mm slab, 400 mm column, 8.4 kN/m2 dead and 5.6 kN/m2 live
 * (wu = 1.2 x 8.4 + 1.6 x 5.6 = 10.08 + 8.96 = 19.04 kN/m2), fc' = 0.8 x 30 = 24 MPa.
 *
 * Hand check: d = 200 - 26 = 174 mm, bo = 4(400 + 174) = 2296 mm, loaded area (400+174)^2 = 0.3295 m2,
 * net area 36 - 0.3295 = 35.6705 m2, Vu = 19.04 x 35.6705 = 679.17 kN (the bug returned -6.9 kN).
 * vc1 = 0.51 sqrt(24) = 2.498, vc2 = 0.083(40*174/2296 + 2) sqrt(24) = 2.004, vc3 = 0.33 sqrt(24) = 1.6167,
 * so vc = 1.6167 and the capacity is 1.6167 x 2296 x 174 / 1000 = 645.9 kN.
 * vu = 679.17e3 / (2296 x 174) = 1.7000 MPa against phi vc = 0.75 x 1.6167 = 1.2125 MPa, utilization 1.402: FAIL.
 */
class ACIAdvancedSlabFlatPlatePunchingTest {
    private val engine = ACIAdvancedSlab()

    private fun design(panel: Double = 6.0, column: Double = 400.0) = engine.designSlab(
        SlabType.FlatPlate(200.0, panel, panel, column), 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun theDemandIsPositiveAndOfTheRightMagnitude() {
        val p = design().punchingShearCheck!!
        assertTrue("demand must be positive, was ${p.appliedShear}", p.appliedShear > 0.0)
        assertEquals(679.166, p.appliedShear, 0.2)
        assertEquals(2296.0, p.criticalPerimeter, 1e-6)
        assertEquals(645.9, p.shearCapacity, 0.2)
        assertEquals(1.4021, p.utilizationRatio, 2e-3)
        assertFalse("a 200 mm flat plate on a 6 m panel with a 400 mm column is over the ACI punching limit", p.isSafe)
    }

    @Test
    fun aThickerSlabAndABiggerColumnBringItUnderTheLimit() {
        val p = engine.designSlab(
            SlabType.FlatPlate(300.0, 6.0, 6.0, 700.0), 30.0, 420.0, 8.4, 5.6, null, LoadCombination.DEAD_LIVE
        ).punchingShearCheck!!
        assertTrue(p.appliedShear > 0.0)
        assertTrue(p.isSafe)
    }

    @Test
    fun aLargerPanelCarriesMoreDemand() {
        val small = design(panel = 5.0).punchingShearCheck!!
        val large = design(panel = 8.0).punchingShearCheck!!
        assertTrue(large.appliedShear > small.appliedShear)
        assertEquals(19.04 * (64.0 - 0.3295), large.appliedShear, 0.3)
    }
}
