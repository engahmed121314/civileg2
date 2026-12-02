package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * ECP 203-2025 waffle page: head flexure and deflection have no sourced procedure on this page, so they are reported as
 * not computed (zero steel, never safe), and the head punching check is the one ECP computes.
 *
 * Hand values for the head punching check (fcu 25, column 400, head 1000, total depth 475, factored column load 374.4 kN):
 *  d = 475 - 20 - 1.5 x 16 = 431 mm;  bo = 4 x 400 + 4 x 431 = 3324 mm;  root = sqrt(25/1.5) = 4.0825, lambda_s = 1 (d < 1000)
 *  qa = 0.8 (4 x 431/3324 + 0.2) 4.0825 = 2.347;  qb = 0.316 (0.5 + 1) 4.0825 = 1.935;  qc = 0.316 x 4.0825 = 1.2901 N/mm2 (governs)
 *  vc = 1.2901 x 3324 x 431 / 1000 = 1848.2 kN;  vu = 374.4 kN (no deduction);  ratio = 374.4/1848.2 = 0.2026
 *  head 1000 >= column + d = 831 mm: the critical section lies inside the head.
 */
class ECPWaffleSlabDesignTest {

    private lateinit var engine: ECPWaffleSlabDesign

    @Before
    fun setup() {
        engine = ECPWaffleSlabDesign()
    }

    private fun standardInput(case: SupportCase) = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0,
        ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0,
        columnWidth = 400.0, columnDepth = 400.0,
        fcu = 25.0, fy = 360.0,
        liveLoad = 3.0, deadLoad = 4.0,
        clearCover = 25.0, designCode = DesignCode.ECP, supportCase = case
    )

    @Test
    fun `solid head flexure is not computed, zero steel and never safe`() {
        val head = engine.designSolidHead(25.0, 360.0, 1000.0, 120.0, 400.0, 374.4, 1.3, 475.0)
        assertEquals(0, head.flexureReinforcement.bars)
        assertEquals(0.0, head.flexureReinforcement.requiredArea, 0.0)
        assertEquals(0.0, head.flexureReinforcement.providedArea, 0.0)
        assertFalse(head.isSafe)
    }

    @Test
    fun `punching matches the ECP hand calculation, vu 374_4 kN and vc 1848_2 kN`() {
        val p = engine.checkPunchingShear(25.0, 360.0, 1000.0, 400.0, 374.4, 374.4, 475.0)
        assertEquals(374.4, p.vu, 0.01)
        assertEquals(1848.2, p.vc, 0.1)
        assertEquals(374.4 / 1848.2, p.utilizationRatio, 0.0005)
        assertTrue(p.isSafe)
        assertFalse(p.utilizationIsFailureMarker)
    }

    @Test
    fun `a head that does not enclose the critical section fails and its ratio is flagged as a stand-in`() {
        val p = engine.checkPunchingShear(25.0, 360.0, 800.0, 400.0, 374.4, 374.4, 475.0)
        assertFalse(p.isSafe)
        assertTrue(p.utilizationIsFailureMarker)
    }

    @Test
    fun `a passing punching check does not make the head safe while its flexure is not computed`() {
        val head = engine.designSolidHead(25.0, 360.0, 1000.0, 120.0, 400.0, 374.4, 1.3, 475.0)
        assertTrue(head.punchingShear.isSafe)
        assertFalse(head.isSafe)
    }

    @Test
    fun `deflection is not computed, no allowable and never a pass`() {
        val d = engine.checkDeflection(6000.0, 475.0, 120.0, 400.0, 25.0, 360.0, 500.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.0, d.allowable, 0.0)
        assertEquals(0.0, d.ratio, 0.0)
        assertFalse(d.isSafe)
    }

    @Test
    fun `the page result on beams carries no head, punching or deflection numbers`() {
        val r = engine.design(standardInput(SupportCase.ON_BEAMS))
        assertNull(r.solidHeadDesign)
        assertNull(r.punchingShearCheck)
        assertNull(r.deflectionCheck)
    }
}
