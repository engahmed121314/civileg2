// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-2-5-2-d, second condition: the drop's thickness below the slab is not less than a
 * quarter of the slab thickness. The advanced page checked the extent and never the projection, so a 25 mm drop on a
 * 200 mm slab was accepted without a word. 200 / 4 = 50 mm.
 */
class ECPAdvancedSlabDropProjectionTest {

    private fun design(projectionMm: Double) = ECPAdvancedSlab().designSlab(
        SlabType.FlatSlab(
            thickness = 200.0, dropPanelThickness = projectionMm, dropPanelSize = 2000.0,
            panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0
        ),
        30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun `a 25 mm drop on a 200 mm slab is not a drop panel and the page says so`() {
        val r = design(25.0)
        val note = r.codeNotes.firstOrNull { it.contains("6-2-5-2-d") }
        assertTrue("the projection condition has to be stated: ${r.codeNotes}", note != null)
        assertTrue("with the number it failed on: $note", note!!.contains("25 mm") && note.contains("t/4 = 50 mm"))
    }

    @Test
    fun `a 50 mm drop meets the same condition and carries no refusal`() {
        val r = design(50.0)
        assertFalse("50 mm is exactly t/4: ${r.codeNotes}", r.codeNotes.any { it.contains("6-2-5-2-d") })
    }
}
