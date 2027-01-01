package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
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
 * The K ceiling of the three ECPAdvancedSlab K-method paths (hordi, waffle, precast) is the Table 4-1 Rmax row of the
 * design steel grade divided by gamma_c (Eq 4-4), not one literal standing for every grade, and the warning says so.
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
        engine.designSlab(hordiRib(), 30.0, fy, 6.0, 2.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )

    /** The English side of the K warning, which is the one an export prints. */
    private fun englishKWarning(fy: Double): String {
        val r = design(fy).flexureResult
        val en = r.warningsEn ?: emptyList()
        assertTrue("warningsEn must be index-parallel with warnings: ${r.warnings} vs $en", r.warnings.size == en.size)
        return en.firstOrNull { it.contains("over-reinforced") } ?: fail("no K warning in ${r.warnings}")
    }

    private fun fail(message: String): Nothing = throw AssertionError(message)

    @Test
    fun theCeilingFollowsTheGradeAtFy420() {
        val r = design(420.0).flexureResult
        assertEquals("K 0.16667 / K,max 0.124", 1.34409, r.utilizationRatio, 1e-4)
        assertFalse("K 0.16667 exceeds the fy 420 single-reinforcement limit 0.124", r.isSafe)

        val en = englishKWarning(420.0)
        assertTrue(en, en.contains("over-reinforced at fy = 420"))
        assertTrue(en, en.contains("K = 0.167 against K,max = 0.124"))
        assertTrue(en, en.contains("Table 4-1 row fy 420") && en.contains("Rmax = 0.186"))
        assertTrue(en, en.contains("Eq 4-4"))
        assertTrue(en, en.contains("Increase the slab thickness, raise fcu, or design compression steel"))
    }

    @Test
    fun theCeilingFollowsTheGradeAtFy240() {
        val r = design(240.0).flexureResult
        assertEquals("K 0.16667 / K,max 0.142667", 1.16822, r.utilizationRatio, 1e-4)
        assertFalse("K 0.16667 exceeds the fy 240 single-reinforcement limit 0.142667", r.isSafe)

        val en = englishKWarning(240.0)
        assertTrue(en, en.contains("over-reinforced at fy = 240"))
        assertTrue(en, en.contains("K = 0.167 against K,max = 0.143"))
        assertTrue(en, en.contains("Table 4-1 row fy 240") && en.contains("Rmax = 0.214"))
    }
}
