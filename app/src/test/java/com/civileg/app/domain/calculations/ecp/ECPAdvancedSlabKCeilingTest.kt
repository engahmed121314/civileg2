package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The K ceiling of the three ECPAdvancedSlab K-method paths (hordi, waffle, precast) is the Table 4-1 Rmax row of the
 * design steel grade divided by gamma_c (Eq 4-4), not one literal standing for every grade.
 *
 * Hand chain for the case below: rib 200 x 300, d = 300 - 30 = 270 mm, ribs 600 mm c/c, span 9.0 m,
 * qu = 1.5 x (6.0 + 2.0) = 12.0 kN/m2, so load per rib = 12.0 x 0.6 = 7.2 kN/m, M = 7.2 x 9.0^2 / 8 = 72.9 kN.m and
 * K = 72.9e6 / (30 x 200 x 270^2) = 0.16667.
 * Table 4-1 rows: fy 240 Rmax 0.214 -> K,max = 0.214 / 1.5 = 0.142667; fy 420 Rmax 0.186 -> K,max = 0.124.
 * Utilization K / K,max = 0.16667 / 0.142667 = 1.16822 at fy 240 and 0.16667 / 0.124 = 1.34409 at fy 420, so one
 * ceiling for both grades cannot satisfy these two rows.
 */
class ECPAdvancedSlabKCeilingTest {
    private val engine = ECPAdvancedSlab()
    private val supports = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun hordiRib() = SlabType.Hordi(300.0, 200.0, 600.0, 400.0, 150.0, 9.0, supports)

    private fun design(fy: Double) =
        engine.designSlab(hordiRib(), 30.0, fy, 6.0, 2.0, null, LoadCombination.DEAD_LIVE)

    @Test
    fun theCeilingFollowsTheGradeAtFy420() {
        val r = design(420.0).flexureResult
        assertEquals("K 0.16667 / K,max 0.124", 1.34409, r.utilizationRatio, 1e-4)
        assertFalse("K 0.16667 exceeds the fy 420 single-reinforcement limit 0.124", r.isSafe)
        assertTrue("the warning names the ceiling in use: ${r.warnings}", r.warnings.any { it.contains("K_bal=0.124") })
    }

    @Test
    fun theCeilingFollowsTheGradeAtFy240() {
        val r = design(240.0).flexureResult
        assertEquals("K 0.16667 / K,max 0.142667", 1.16822, r.utilizationRatio, 1e-4)
        assertFalse("K 0.16667 exceeds the fy 240 single-reinforcement limit 0.142667", r.isSafe)
        assertTrue("the warning names the ceiling in use: ${r.warnings}", r.warnings.any { it.contains("K_bal=0.143") })
    }
}
