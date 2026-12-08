package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.PrestressType
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The concrete shear capacity of an ECP slab is Eq (4-29), q_cu = 0.16 sqrt(fcu/gamma_c), which is the
 * equation the Slabs and Footings clause fixes a slab's thickness on. 0.24 sqrt(fcu/gamma_c) is
 * Eq (4-39), the cap on the share of shear a bent-up bar may carry, and using it here printed a capacity 50 percent
 * above the code's.
 *
 * Every expected number below is worked from 0.16 by hand and written as a literal. None is read back from the
 * engine, so a return to 0.24 fails these tests instead of moving them.
 */
class ECPAdvancedSlabShearEq429Test {
    private val engine = ECPAdvancedSlab()

    private fun design(slab: SlabType, dead: Double, live: Double, fcu: Double = 30.0) =
        engine.designSlab(slab, fcu, 420.0, dead, live, null, LoadCombination.DEAD_LIVE)

    /** d = 200 - 20 - 6 = 174 mm. */
    private val oneWay = SlabType.OneWay(thickness = 200.0, span = 4.0, width = 2.0)

    @Test
    fun `one-way slab capacity is the Eq 4-29 value`() {
        // q_cu = 0.16 sqrt(30/1.5) = 0.7155418 MPa; capacity = 0.7155418 x 174 = 124.5043 kN/m.
        // The 0.24 cap would have printed 186.7564 kN/m, 50 percent above the code's number.
        val r = design(oneWay, dead = 21.5, live = 20.0)
        assertEquals(124.5043, r.shearCheck.shearCapacity, 0.001)
        // Vu = (21.5 + 20.0) x 1.5 x 4.0 / 2 = 124.50 kN/m.
        assertEquals(124.50, r.shearCheck.appliedShear, 0.001)
        assertTrue("124.50 kN/m is inside the 124.5043 kN/m capacity", r.shearCheck.isSafe)
        assertEquals(124.50 / 124.5043, r.shearCheck.utilizationRatio, 0.0001)
    }

    @Test
    fun `the verdict turns over one step past the capacity`() {
        // Vu = (21.67 + 20.0) x 1.5 x 4.0 / 2 = 125.01 kN/m, 0.5 kN/m past the capacity. Under the 0.24 cap this
        // same slab passes by a wide margin, which is the defect this pins.
        val over = design(oneWay, dead = 21.67, live = 20.0)
        assertEquals(125.01, over.shearCheck.appliedShear, 0.001)
        assertFalse("125.01 kN/m is past the 124.5043 kN/m capacity", over.shearCheck.isSafe)
        assertEquals(125.01 / 124.5043, over.shearCheck.utilizationRatio, 0.0001)
    }

    @Test
    fun `precast slab capacity is the Eq 4-29 value`() {
        // d = 250 + 50 - 26 = 274 mm; capacity = 0.7155418 x 274 = 196.0584 kN/m.
        val precast = SlabType.Precast(
            thickness = 250.0, width = 1.2, length = 6.0, toppingThickness = 50.0,
            prestressType = PrestressType.PRETENSIONED
        )
        val inside = design(precast, dead = 20.0, live = 15.0)
        assertEquals(196.0584, inside.flexureResult.shearCapacity, 0.001)
        // Vu = (20 + 15) x 1.5 x 1.2 x 6.0 / 2 = 189.0 kN/m, inside the capacity.
        assertTrue("189.0 kN/m is inside 196.0584 kN/m", inside.flexureResult.warnings.none { SHEAR_WARNING in it })
        // Vu = (25 + 15) x 1.5 x 1.2 x 6.0 / 2 = 216.0 kN/m: past 196.0584, but inside the 294.09 the 0.24 cap allowed.
        val outside = design(precast, dead = 25.0, live = 15.0)
        assertTrue("216.0 kN/m is past the 196.0584 kN/m capacity", outside.flexureResult.warnings.any { SHEAR_WARNING in it })
    }

    @Test
    fun `a zero capacity is not divided into a ratio`() {
        // t = 26 mm gives d = 0, so the capacity is exactly zero: the boundary of the guard.
        val zero = design(SlabType.OneWay(thickness = 26.0, span = 4.0, width = 2.0), dead = 1.0, live = 1.0)
        assertEquals(0.0, zero.shearCheck.shearCapacity, 0.0)
        assertFalse("a zero capacity is not a pass", zero.shearCheck.isSafe)
        assertFalse("the check is not assessed", zero.shearCheck.assessed)
        assertNotNull("the reason is named", zero.shearCheck.notAssessedReason)
        assertEquals("no ratio is formed", 0.0, zero.shearCheck.utilizationRatio, 0.0)
        // One step outside: t = 27 mm gives d = 1 mm and a formed capacity of 0.7155 kN/m.
        val formed = design(SlabType.OneWay(thickness = 27.0, span = 4.0, width = 2.0), dead = 0.1, live = 0.0)
        assertEquals(0.7155, formed.shearCheck.shearCapacity, 0.001)
        assertTrue("the check is assessed once the capacity is positive", formed.shearCheck.assessed)
    }

    private companion object {
        /** The engine's own line for a slab whose concrete shear is exceeded. */
        const val SHEAR_WARNING = "قص الخرسانة"
    }
}
