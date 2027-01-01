package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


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
        30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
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
