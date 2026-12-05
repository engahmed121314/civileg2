package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Waffle page under the ACI code (edition not verified, per DesignCode): the head punching check is computed from the
 * ACI 318 two-way shear table and is checked here by hand. The same arithmetic through WaffleHeadCalc (SBC/ACI branch):
 *  fcu 25 -> f'c = 0.8 x 25 = 20, root = 4.4721;  column 400, total depth 475, d = 475 - 20 - 1.5 x 16 = 431 mm
 *  bo = 4 x 400 + 4 x 431 = 3324 mm;  beta = 1
 *  vc stress = min(0.33 root = 1.4758, 0.17 (1 + 2) root = 2.2808, 0.083 (2 + 40 x 431/3324) root = 2.6675) -> 1.4758, the 0.33 term governs
 *  phi vc = 0.75 x 1.4758 x 3324 x 431 / 1000 = 1585.7 kN;  vu = 345.6 kN (whole column load, no deduction)
 *  ratio = 345.6 / 1585.7 = 0.2179
 */
class ACIWaffleSlabDesignTest {

    private lateinit var engine: ACIWaffleSlabDesign

    @Before
    fun setup() {
        engine = ACIWaffleSlabDesign()
    }

    private fun input(case: SupportCase) = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0,
        ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0,
        columnWidth = 400.0, columnDepth = 400.0,
        fcu = 25.0, fy = 360.0,
        liveLoad = 3.0, deadLoad = 4.0,
        clearCover = 25.0, designCode = DesignCode.ACI, supportCase = case
    )

    @Test
    fun `the page carries no head steel and no status row`() {
        val r = engine.design(input(SupportCase.ON_BEAMS))
        assertTrue("no row claims a status word", r.warnings.isEmpty())
        assertFalse(r.assessed)
        assertFalse(r.isSafe)
        assertTrue(r.utilizationIsFailureMarker)
        assertNull(r.solidHeadDesign)
    }

    @Test
    fun `solid head steel is not computed`() {
        val head = engine.designSolidHead(25.0, 360.0, 1000.0, 120.0, 400.0, 345.6, 64.8, 475.0)
        assertEquals(0, head.flexureReinforcement.bars)
        assertEquals(0.0, head.flexureReinforcement.requiredArea, 0.0)
        assertFalse(head.isSafe)
    }

    @Test
    fun `engine punching is the computed ACI two-way shear value`() {
        // Hand calculation, ACI 318 two-way shear at an interior column (edition not verified): f'c = 0.8 x 25 = 20 N/mm2, root = 4.4721;
        // d = 475 - 20 - 1.5 x 16 = 431 mm (22.6.2.1); bo = 4 x 400 + 4 x 431 = 3324 mm (22.6.4.1); beta = 1.
        // Table 22.6.5.2 with alpha_s = 40 (22.6.5.3) and lambda = 1:
        //   0.33 root = 1.4758;  0.17 (1 + 2/beta) root = 2.2808;  0.083 (2 + 40 d / bo) root = 2.6675 -> 1.4758 governs
        // phi vc = 0.75 x 1.4758 x 3324 x 431 / 1000 = 1585.7 kN (phi from Table 21.2.1)
        // Vu = 345.6 kN; the critical section lies inside the head (1000 >= 400 + 431 = 831 mm);
        // utilization = 345.6 / 1585.7 = 0.2179.
        val p = engine.checkPunchingShear(25.0, 360.0, 1000.0, 400.0, 345.6, 345.6, 475.0)
        assertEquals(345.6, p.vu, 0.01)
        assertEquals(1585.7, p.vc, 0.5)
        assertEquals(0.2179, p.utilizationRatio, 1e-3)
        assertTrue(p.isSafe)
    }

    @Test
    fun `SBC and ACI head punching arithmetic matches the hand calculation`() {
        val p = WaffleHeadCalc.punching(WaffleHeadCalc.Code.SBC_ACI, 25.0, 1000.0, 400.0, 475.0, 345.6)
        val root = Math.sqrt(20.0)
        val v = minOf(0.33 * root, 0.17 * 3.0 * root, 0.083 * (2.0 + 40.0 * 431.0 / 3324.0) * root)
        val vc = 0.75 * v * 3324.0 * 431.0 / 1000.0
        assertEquals(345.6, p.vu, 0.01)
        assertEquals(vc, p.vc, 0.01)
        assertEquals(345.6 / vc, p.utilizationRatio, 1e-9)
        assertTrue(p.isSafe)
    }

    @Test
    fun `deflection is not computed, no allowable and never a pass`() {
        val d = engine.checkDeflection(6000.0, 475.0, 120.0, 400.0, 25.0, 360.0, 500.0, LoadCombination.DEAD_LIVE)
        assertEquals(0.0, d.allowable, 0.0)
        assertFalse(d.isSafe)
    }
}
