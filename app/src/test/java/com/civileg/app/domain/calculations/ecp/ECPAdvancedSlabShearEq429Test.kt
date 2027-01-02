package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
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
 * ECP 203-2025 Eq 4-29: the concrete shear stress of a slab is qcu = 0.16 sqrt(fcu/gc), concrete only.
 *
 * 0.24 is not a concrete shear resistance. It is Eq 4-39, the cap on q_sub carried by bent-up bars, so
 * reading it as qcu overstates the concrete shear capacity of a slab by 50 per cent.
 */
class ECPAdvancedSlabShearEq429Test {

    private val supports = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun capacity(fcu: Double, thickness: Double): Double {
        val result = ECPAdvancedSlab().designSlab(
            slabType = SlabType.Solid(
                thickness = thickness,
                shortSpan = 4.0,
                longSpan = 5.0,
                supportConditions = supports
            ),
            fcu = fcu,
            fy = 400.0,
            deadLoad = 4.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
        )
        return result.shearCheck.shearCapacity
    }

    @Test
    fun `concrete shear capacity is the Eq 4-29 value`() {
        val fcu = 25.0
        val d = 150.0 - 20.0 - 6.0          // the engine's effective depth for this slab
        val root = sqrt(fcu / 1.5)
        assertEquals(0.16 * root * d, capacity(fcu, 150.0), 1e-6)
    }

    @Test
    fun `capacity is two thirds of the Eq 4-39 cap that was used before`() {
        val fcu = 25.0
        val d = 150.0 - 20.0 - 6.0
        val root = sqrt(fcu / 1.5)
        assertEquals((2.0 / 3.0) * 0.24 * root * d, capacity(fcu, 150.0), 1e-6)
    }

    @Test
    fun `capacity follows fcu and thickness`() {
        assertEquals(2.0 * capacity(25.0, 150.0), capacity(100.0, 150.0), 1e-6)
        assertEquals(capacity(25.0, 150.0) + 0.16 * sqrt(25.0 / 1.5) * 100.0, capacity(25.0, 250.0), 1e-6)
    }
}
