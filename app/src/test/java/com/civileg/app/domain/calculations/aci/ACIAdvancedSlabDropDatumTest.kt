// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318-14 8.2.4, on the datums the clause uses.
 *
 * The clause measures the extent from the centre line of support: on a 6.00 m span, L/6 = 1.00 m each side, so the
 * full drop dimension that meets it is 2.00 m, not 1.00 m. It measures the thickness as the projection below the slab:
 * on a 200 mm slab, h/4 = 50 mm of projection, not 50 mm of total thickness.
 *
 * Before this change the page compared the full drop size against L/6 and a total thickness against h/4, so a 1.00 m
 * drop passed on a 6.00 m span and a 30 mm projection passed on a 200 mm slab. Both are half or less of what the
 * clause requires, and the drop is what earns the reductions of 8.3.1.1 and 8.5.2.2.
 */
class ACIAdvancedSlabDropDatumTest {

    private fun design(dropSizeMm: Double, dropProjectionMm: Double) = ACIAdvancedSlab().designSlab(
        SlabType.FlatSlab(
            thickness = 200.0, dropPanelThickness = dropProjectionMm, dropPanelSize = dropSizeMm,
            panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0
        ),
        30.0, 420.0, 8.4, 3.0, null, LoadCombination.DEAD_LIVE
    )

    private fun extentWarning(warnings: List<String>) = warnings.filter { it.startsWith("ACI 8.2.4: the drop extends") }

    private fun projectionWarning(warnings: List<String>) = warnings.filter { it.startsWith("ACI 8.2.4: the drop projects") }

    @Test
    fun `a 1 m drop on a 6 m span does not qualify, because L per 6 is each side of the centre line`() {
        val r = design(dropSizeMm = 1000.0, dropProjectionMm = 50.0)
        val w = extentWarning(r.warnings)
        assertTrue("a 1.00 m drop is half of the 2.00 m the clause requires: ${r.warnings}", w.isNotEmpty())
        assertTrue("the warning has to show the datum and the number: $w", w.first().contains("2.00 m") && w.first().contains("1.00 m each side"))
        assertTrue("and the consequence: $w", w.first().contains("checked as a slab with no drop"))
    }

    @Test
    fun `a 2 m drop on the same span qualifies`() {
        val r = design(dropSizeMm = 2000.0, dropProjectionMm = 50.0)
        assertTrue("2.00 m is L/6 each side of the centre line: ${extentWarning(r.warnings)}", extentWarning(r.warnings).isEmpty())
    }

    @Test
    fun `a 30 mm projection on a 200 mm slab does not qualify, and 50 mm does`() {
        val thin = design(dropSizeMm = 2000.0, dropProjectionMm = 30.0)
        assertTrue("h/4 of a 200 mm slab is 50 mm of projection: ${thin.warnings}", projectionWarning(thin.warnings).isNotEmpty())
        assertTrue(projectionWarning(thin.warnings).first().contains("h/4 = 50 mm"))
        val ok = design(dropSizeMm = 2000.0, dropProjectionMm = 50.0)
        assertTrue("50 mm is exactly h/4: ${projectionWarning(ok.warnings)}", projectionWarning(ok.warnings).isEmpty())
    }

    @Test
    fun `the old full-size comparison is gone`() {
        // The defect this pins: 1.00 m used to pass because the full size was compared against L/6 = 1.00 m. If this
        // ever passes again, the test above stops proving anything about the datum.
        val r = design(dropSizeMm = 1000.0, dropProjectionMm = 50.0)
        assertFalse("a 1.00 m drop must not be accepted on a 6.00 m span", extentWarning(r.warnings).isEmpty())
    }
}
