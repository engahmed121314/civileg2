package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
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
 * The punching capacity of the column section comes from the shared Eq 4-46 helper, so the 1.70 N/mm2 ceiling applies.
 * The bare 0.316 sqrt(fcu/gc) this engine used was the (c) term alone and had no ceiling, which overstates the
 * capacity above fcu about 43 MPa. Panel 6.0 x 6.0 m, column 400 mm, thickness 200 mm: d = 170 mm, bo = 2280 mm.
 */
class ECPAdvancedSlabPunchingCeilingTest {

    private val engine = ECPAdvancedSlab()

    private fun section(fcu: Double): Double {
        val slab = SlabType.FlatPlate(thickness = 200.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)
        val r = engine.designSlab(
            slabType = slab, fcu = fcu, fy = 420.0, deadLoad = 2.0, liveLoad = 3.0,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
        )
        val punching = r.punchingShearCheck ?: error("the flat plate section must be checked")
        assertEquals("perimeter", 2280.0, punching.criticalPerimeter, 0.5)
        return punching.shearCapacity
    }

    @Test
    fun atFcu50TheCeilingGoverns() {
        val capacity = section(50.0)
        // 1.70 N/mm2 x 2280 mm x 170 mm = 658.9 kN
        assertEquals("capped capacity", 658.9, capacity, 1.0)
        // The uncapped (c) term alone would have given 707.1 kN at this section.
        val uncapped = 0.316 * sqrt(50.0 / 1.5) * 2280.0 * 170.0 / 1000.0
        assertTrue("the ceiling must bite at fcu 50: $capacity against $uncapped", capacity < uncapped)
    }

    @Test
    fun atFcu30NothingMoves() {
        val capacity = section(30.0)
        // The (c) term governs below the ceiling: 0.316 sqrt(30/1.5) x 2280 x 170 = 547.7 kN, the same number the
        // bare expression gave before the helper was used.
        assertEquals("uncapped capacity unchanged", 547.7, capacity, 1.0)
        assertEquals(
            "the helper must agree with the (c) term below the ceiling",
            0.316 * sqrt(30.0 / 1.5) * 2280.0 * 170.0 / 1000.0, capacity, 1.0
        )
    }
}
