// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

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
            loadCombination = LoadCombination.DEAD_LIVE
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
