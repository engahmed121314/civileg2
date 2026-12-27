// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The result has to say whether the design took the entered drop, because the sheet draws from the result.
 *
 * A drop that fails 6-2-5-2-d is excluded from the flexure and from the punching depth, so a sheet that draws it
 * shows a drop the calculation does not contain. 6.0 m bay: L/3 = 2000 mm total, 250 mm slab: t/4 = 62.5 mm.
 */
class ECPFlatSlabDropTakenFlagTest {

    private val engine = ECPFlatSlab()

    @Test
    fun `a drop that meets the clause is taken and the result says so`() {
        val r = engine.design(FlatSlabInput(dropThickness = 100.0, dropSizeX = 2500.0, dropSizeY = 2500.0))
        assertTrue("2500 mm at 100 mm meets both limits: ${r.warnings}", r.dropTaken)
    }

    @Test
    fun `a drop that fails the clause is not taken, so no sheet can draw it`() {
        val r = engine.design(FlatSlabInput(dropThickness = 40.0, dropSizeX = 2500.0, dropSizeY = 2500.0))
        assertFalse("40 mm is below t/4 = 62.5 mm", r.dropTaken)
        val tooSmall = engine.design(FlatSlabInput(dropThickness = 100.0, dropSizeX = 1500.0, dropSizeY = 1500.0))
        assertFalse("1500 mm is below L/3 = 2000 mm", tooSmall.dropTaken)
    }

    @Test
    fun `no drop entered means nothing to take`() {
        assertFalse(engine.design(FlatSlabInput()).dropTaken)
    }
}
