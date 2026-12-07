package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203 4-3-1-2-4 prints the concrete shear stress as q_cu = 0.16 sqrt(fcu/gamma_c), Eq 4-29 on printed page 4-19.
 * The 0.24 in this code sits in Eq 4-39 on printed page 4-23, where it caps the bent-up bar contribution q_sub and is
 * not a concrete resistance. The advanced slab engine used 0.24 as the concrete resistance at two sites, so its
 * one-way shear capacity read 50% above the clause it cites.
 *
 * The test pins the coefficient through the capacity the page prints, not through the constant: with d = 174 mm on a
 * 200 mm slab, q_cu x 1 m x d is 0.16 sqrt(30/1.5) x 174.
 */
class ECPAdvancedSlabShearCoefficientTest {
    private val engine = ECPAdvancedSlab()

    @Test
    fun theConcreteShearStressIsEq429AndNotTheBentUpBarCap() {
        val r = engine.designSlab(
            SlabType.OneWay(200.0, 6.0, 1.0), 30.0, 420.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE
        )
        val expected = 0.16 * sqrt(30.0 / 1.5) * 174.0
        assertEquals("q_cu must be Eq 4-29's 0.16, not Eq 4-39's 0.24", expected, r.shearResult.shearCapacity, 1e-6)
        // The value the defect produced, stated so a regression cannot pass by accident.
        assertTrue("capacity must sit below the 0.24 reading", r.shearResult.shearCapacity < 0.24 * sqrt(30.0 / 1.5) * 174.0)
    }
}
