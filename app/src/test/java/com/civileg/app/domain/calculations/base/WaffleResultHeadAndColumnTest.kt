// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The waffle drawing needs the solid head size and the column width, and it used to take them from literals at the call
 * site - 800 and 400 - while the design ran on whatever the input said. Two numbers a drawing invents can drift from
 * the member that was designed with nothing on screen to say so. The result now carries both, stamped by the engine
 * from the input it actually ran, and these tests hold that.
 */
class WaffleResultHeadAndColumnTest {

    private fun design(solidHeadSize: Double, columnWidth: Double) = ECPWaffleSlabDesign().design(
        WaffleSlabDesign.WaffleSlabInput(
            lx = 6000.0, ly = 7500.0, ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = solidHeadSize,
            columnWidth = columnWidth,
            fcu = 30.0, fy = 400.0, liveLoad = 3.0, deadLoad = 3.0, clearCover = 25.0,
            supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS
        )
    )

    @Test
    fun theResultCarriesTheHeadAndColumnTheDesignRanWith() {
        val r = design(solidHeadSize = 1200.0, columnWidth = 500.0)
        assertEquals(
            "the solid head size must be the one the design ran with: expected 1200.0 mm, actual ${r.solidHeadSizeMm} mm",
            1200.0, r.solidHeadSizeMm, 0.001
        )
        assertEquals(
            "the column width must be the one the design ran with: expected 500.0 mm, actual ${r.columnWidthMm} mm",
            500.0, r.columnWidthMm, 0.001
        )
    }

    @Test
    fun aRefusalCarriesNoHeadOrColumnAtAll() {
        // A refused design never formed a member, so the fields stay 0.0 rather than reporting a size for a slab that
        // was not designed. A drawing must read 0.0 as "not designed", never as a head of zero millimetres.
        val refused = ECPWaffleSlabDesign().design(WaffleSlabDesign.WaffleSlabInput())
        assertNotNull("the default input must be refused rather than designed", refused.refusalReason)
        assertEquals(
            "a refusal must not carry a head size: expected 0.0 mm, actual ${refused.solidHeadSizeMm} mm",
            0.0, refused.solidHeadSizeMm, 0.0
        )
        assertEquals(
            "a refusal must not carry a column width: expected 0.0 mm, actual ${refused.columnWidthMm} mm",
            0.0, refused.columnWidthMm, 0.0
        )
    }
}
