// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI and SBC flat slab page takes a drop panel, and 8.2.4's two limits are the gate.
 *
 * The gate was implemented in FlatSlab318Core and had no test, so a regression would be silent on the page that
 * offers three codes. 6.0 m bay, 250 mm slab: the extent is L/3 across (2000 mm), the projection is h/4 (62.5 mm).
 */
class ACIFlatSlabDropGateTest {

    private val engine = ACIFlatSlab()

    private fun design(dropMm: Double, sizeMm: Double) = engine.design(
        FlatSlabInput(
            lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            dropThickness = dropMm, dropSizeX = sizeMm, dropSizeY = sizeMm,
            columnWidth = 400.0, columnDepth = 400.0
        )
    )

    private fun dropWarnings(r: com.civileg.app.domain.FlatSlabResult) = r.warnings.filter { it.contains("8.2.4") }

    @Test
    fun `a drop that meets the clause is taken, and the punching depth carries its thickness`() {
        val noDrop = design(dropMm = 0.0, sizeMm = 0.0)
        val withDrop = design(dropMm = 100.0, sizeMm = 2500.0)
        assertTrue("the drop adds 100 mm to the punching depth, so the capacity has to rise: " +
            "${withDrop.punchingShearVc} against ${noDrop.punchingShearVc}",
            withDrop.punchingShearVc > noDrop.punchingShearVc + 1e-9)
    }

    @Test
    fun `a drop projecting less than h per 4 is ignored, so the capacity is the no-drop capacity`() {
        val noDrop = design(dropMm = 0.0, sizeMm = 0.0)
        val thin = design(dropMm = 40.0, sizeMm = 2500.0)
        assertEquals("40 mm is below h/4 = 62.5 mm, so the drop must not reach the section",
            noDrop.punchingShearVc, thin.punchingShearVc, 1e-9)
    }

    @Test
    fun `a drop extending less than L per 3 across is ignored the same way`() {
        val noDrop = design(dropMm = 0.0, sizeMm = 0.0)
        val small = design(dropMm = 100.0, sizeMm = 1500.0)
        assertEquals("1500 mm is below L/3 = 2000 mm, so the drop must not reach the section",
            noDrop.punchingShearVc, small.punchingShearVc, 1e-9)
    }
}
