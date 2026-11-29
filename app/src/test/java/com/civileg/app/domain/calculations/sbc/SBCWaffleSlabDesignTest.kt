package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Regression tests for the SBC 304 waffle slab audit fixes (findings C-9, C-53..C-56).
 *
 * Hand-computed vector: wu = 10 kN/m2 (already factored), ribSpacing = 600 mm,
 * clearSpan = 6000 mm, rib 150x300, fcu = 30 (fc' = 24), fy = 400, d = 300-20-10 = 270 (COVER = 20 since C-53).
 *   mu   = 10 * 0.6 * 6^2 / 8 = 27.0 kN.m per rib
 *   Rn   = 27e6 / (0.9 * 150 * 270^2) = 2.7435
 *   m    = 400 / (0.85 * 24) = 19.6078
 *   rho  = (1 - sqrt(1 - 2*m*Rn/fy)) / m = 0.007392
 *   As   = 0.007392 * 150 * 270 = 299.4 mm2
 *   As,min = max(0.25*sqrt(24)/400, 1.4/400) * 150 * 270 = 0.0035 * 40500 = 141.8 mm2 (9.6.1.2)
 *   Vu   = 10 * 0.6 * 6 / 2 = 18.0 kN
 *   Vc   = 1.1 * 0.17 * sqrt(24) * 150 * 270 / 1000 = 37.10 kN (22.5.6.1 x joist 8.8.1.5)
 *   phiVc = 0.75 * 37.10 = 27.83 kN >= 18.0 -> shear safe
 */
class SBCWaffleSlabDesignTest {

    private lateinit var engine: SBCWaffleSlabDesign

    @Before
    fun setup() {
        engine = SBCWaffleSlabDesign()
    }

    @Test
    fun `rib moment is per-rib with no double factoring`() {
        val result = engine.designRib(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
            ribSpacing = 600.0, clearSpan = 6000.0, totalLoad = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("As required for mu = 27 kN.m per rib", 299.49,
            result.flexureReinforcement.requiredArea, 1.5)
    }

    @Test
    fun `rib shear uses 1_1 x 0_17 sqrt fc with phi 0_75`() {
        val result = engine.designRib(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
            ribSpacing = 600.0, clearSpan = 6000.0, totalLoad = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals("Vc = 1.1*0.17*sqrt(24)*150*270/1000", 37.10,
            result.shearReinforcement.concreteShearCapacity, 0.05)
        assertEquals("shear utilization = Vu/phiVc = 18/27.83", 0.647,
            result.shearReinforcement.utilizationRatio, 0.01)
        assertTrue("shear safe", result.shearReinforcement.isSafe)
        assertTrue("rib safe", result.isSafe)
    }

    @Test
    fun `min steel per 9_6_1_2 governs under light load`() {
        val result = engine.designRib(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
            ribSpacing = 600.0, clearSpan = 6000.0, totalLoad = 1.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertTrue("provided covers 9.6.1.2 minimum (139.1 mm2)",
            result.flexureReinforcement.providedArea >= 139.0)
    }

    @Test
    fun `fc prime is 0_8 fcu with no gamma_c`() {
        // fcu = 30 -> fc' = 24 -> Vc = 1.1*0.17*sqrt(24)*150*270/1000 = 37.10 kN
        // ACI-format check: with fcu = 40 (fc' = 32), Vc = 1.1*0.17*sqrt(32)*150*270/1000 = 42.84 kN
        val result = engine.designRib(
            fcu = 40.0, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
            ribSpacing = 600.0, clearSpan = 6000.0, totalLoad = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(42.84, result.shearReinforcement.concreteShearCapacity, 0.05)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero rib spacing throws`() {
        engine.designRib(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
            ribSpacing = 0.0, clearSpan = 6000.0, totalLoad = 10.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }
}
