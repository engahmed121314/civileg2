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

    /**
     * The stand-alone deflection entry point is not a check that passes quietly: it says it did not run. Moved here
     * from the duplicate copy of this class that lived in the parent package, because the engine still emits it.
     */
    @Test
    fun `the stand-alone deflection check reports that it did not run`() {
        val d = engine.checkDeflection(6000.0, 350.0, 150.0, 300.0, 30.0, 420.0, 500.0, LoadCombination.DEAD_LIVE)
        assertFalse("a check that did not run is not a pass", d.isSafe)
        assertTrue("and it says so rather than leaving a zero that reads as a result", d.notAssessed)
        assertTrue("the note says what runs instead: ${d.note}", d.note.contains("did not run"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero rib spacing throws`() {
        rib(spacing = 0.0)
    }
}
