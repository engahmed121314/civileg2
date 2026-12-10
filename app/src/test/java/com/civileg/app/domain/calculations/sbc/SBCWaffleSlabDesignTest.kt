package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * SBC 304-CR-18 waffle page: the rib, head and deflection numbers are not computed by this engine (the page is unassessed),
 * so the legacy area-load entry points return NOT ASSESSED with zero steel and never a pass, and they do not turn an
 * area load into a rib demand. The earlier audit vectors (per-rib moment 27 kN.m, min steel 9.6.1.2, Vc = 1.1 x 0.17 sqrt(fc') bw d)
 * belonged to the computed rib and are not asserted here.
 *
 * Hand values for the SBC head punching arithmetic that exists (WaffleHeadCalc, SBC/ACI branch):
 *  fcu 30 -> f'c = 24, root = 4.8990;  column 400, total depth 475, d = 475 - 20 - 1.5 x 16 = 431 mm, bo = 3324 mm
 *  stress = min(0.33 root = 1.6167, 0.17 x 3 root = 2.4985, 0.083 (2 + 40 x 431/3324) root = 2.9221) = 1.6167 N/mm2
 *  phi vc = 0.75 x 1.6167 x 3324 x 431 / 1000 = 1737.1 kN
 */
class SBCWaffleSlabDesignTest {

    private lateinit var engine: SBCWaffleSlabDesign

    @Before
    fun setup() {
        engine = SBCWaffleSlabDesign()
    }

    private fun rib(fcu: Double = 30.0, spacing: Double = 600.0, load: Double = 10.0) = engine.designRib(
        fcu = fcu, fy = 400.0, ribWidth = 150.0, ribHeight = 300.0,
        ribSpacing = spacing, clearSpan = 6000.0, totalLoad = load,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `rib is not assessed, an area load does not become a rib moment`() {
        val r = rib()
        assertEquals(0, r.flexureReinforcement.bars)
        assertEquals(0.0, r.flexureReinforcement.requiredArea, 0.0)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.any { it.contains("Rib flexure check needs the optional advanced") })
    }

    @Test
    fun `rib shear is not computed, no capacity and no pass`() {
        val r = rib()
        assertEquals(0.0, r.shearReinforcement.concreteShearCapacity, 0.0)
        assertFalse(r.shearReinforcement.isSafe)
    }

    @Test
    fun `rib result does not follow the load or the strength`() {
        val light = rib(load = 1.0)
        val strong = rib(fcu = 40.0)
        assertEquals(0, light.flexureReinforcement.bars)
        assertEquals(0, strong.flexureReinforcement.bars)
        assertFalse(light.isSafe || strong.isSafe)
    }

    @Test
    fun `SBC head punching arithmetic matches the hand calculation`() {
        val p = WaffleHeadCalc.punching(WaffleHeadCalc.Code.SBC_ACI, 30.0, 1000.0, 400.0, 475.0, 300.0)
        val root = Math.sqrt(24.0)
        val v = minOf(0.33 * root, 0.17 * 3.0 * root, 0.083 * (2.0 + 40.0 * 431.0 / 3324.0) * root)
        assertEquals(0.33 * root, v, 1e-9)
        assertEquals(0.75 * v * 3324.0 * 431.0 / 1000.0, p.vc, 0.01)
        assertEquals(1737.1, p.vc, 0.1)
        assertEquals(300.0, p.vu, 0.01)
        assertTrue(p.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero rib spacing throws`() {
        rib(spacing = 0.0)
    }

    @Test
    fun `a second head geometry matches the hand calculation through the engine override`() {
        // Moved here from the duplicate class that lived in the parent package. Head 1200, column 400, total depth 350:
        // d = 350 - 20 - 1.5 x 16 = 306 mm, bo = 4 x 400 + 4 x 306 = 2824 mm, f'c = 0.8 x 30 = 24, root = 4.8990,
        // the 0.33 root term governs at 1.6167 N/mm2, phi vc = 0.75 x 1.6167 x 2824 x 306 / 1000 = 1047.8 kN, and the
        // critical section lies inside the head because 1200 >= 400 + 306 = 706 mm.
        val p = engine.checkPunchingShear(30.0, 420.0, 1200.0, 400.0, 500.0, 500.0, 350.0)
        assertEquals("phi vc for a 350 mm deep head must be 1047.8 kN, got ${p.vc}", 1047.8, p.vc, 0.5)
        assertEquals("500 kN against that capacity must be 0.4772, got ${p.utilizationRatio}", 0.4772, p.utilizationRatio, 1e-3)
        assertTrue("the check must pass inside the head at 500 kN, got ${p.isSafe}", p.isSafe)
    }

    @Test
    fun `deflection has no sourced procedure on this page and never reads as a pass`() {
        // Also moved from the duplicate class. The engine returns a zero deflection with isSafe = false: no procedure is
        // sourced for the waffle page, so the row can never read as a pass, and the zero is not a computed number.
        val d = engine.checkDeflection(6000.0, 350.0, 150.0, 300.0, 30.0, 420.0, 500.0, LoadCombination.DEAD_LIVE)
        assertFalse("deflection must not read as a pass when no procedure is computed, got ${d.isSafe}", d.isSafe)
        assertEquals("the immediate deflection must stay 0.0, not a number with nothing behind it, got ${d.immediate}", 0.0, d.immediate, 0.0)
    }
}
