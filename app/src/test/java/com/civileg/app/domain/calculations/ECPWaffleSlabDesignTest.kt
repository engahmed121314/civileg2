package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleHeadCalc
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
        columnWidth = 400.0,
        fcu = 25.0, fy = 360.0,
        liveLoad = 3.0, deadLoad = 4.0,
        clearCover = 25.0, designCode = DesignCode.ECP, supportCase = case
    )

    @Test
    fun `punching matches the ECP hand calculation, vu 374_4 kN and vc 1848_2 kN`() {
        val p = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 25.0, 1000.0, 400.0, 475.0, maxOf(374.4, 374.4))
        assertEquals(374.4, p.vu, 0.01)
        assertEquals(1848.2, p.vc, 0.1)
        assertEquals(374.4 / 1848.2, p.utilizationRatio, 0.0005)
        assertTrue(p.isSafe)
        assertFalse(p.utilizationIsFailureMarker)
    }

    @Test
    fun `a head that does not enclose the critical section fails and its ratio is flagged as a stand-in`() {
        val p = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 25.0, 800.0, 400.0, 475.0, maxOf(374.4, 374.4))
        assertFalse(p.isSafe)
        assertTrue(p.utilizationIsFailureMarker)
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

    /**
     * The rib's flange is what carries it past the web's ceiling, and the same rib with no topping is designed on
     * its web alone, exactly as it was before the flange was counted.
     *
     * ECP 203-2025 6-3-1-8 gives the flange width. The pair below is one rib with a 75 mm topping and the same rib
     * with none, so the only difference between the two answers is the flange and not anything else in the change.
     * Hand numbers: w = 24 x 0.6 = 14.4 kN/m on a 6 m simply supported rib, Mu = w L2/8 = 64.8 kN.m, Vu = w L/2 =
     * 43.2 kN. At d = 370 mm the web's Eq 4-4 ceiling is 0.189 x 25 x 120 x 370^2 / 1.5 = 51.8 kN.m, below Mu, so
     * the web alone refuses this rib; the flange, 600 mm of it over a 75 mm topping, carries it.
     */
    @Test
    fun `a rib past the web ceiling is designed on its 6-3-1-8 flange, and with no topping it is designed on its web alone`() {
        val withTopping = engine.designRib(
            25.0, 360.0, 120.0, 400.0, 600.0, 6000.0, 24.0, LoadCombination.DEAD_LIVE, 25.0, 75.0
        )
        assertTrue(
            "the rib with a topping was refused: " + withTopping.warnings.joinToString("; "),
            withTopping.flexureReinforcement.providedArea > 0.0
        )
        assertTrue(
            "the flange width is not stated with its clause: " + withTopping.codeNotes.joinToString("; "),
            withTopping.codeNotes.any { it.contains("6-3-1-8") && it.contains("600 mm") }
        )

        val noTopping = engine.designRib(
            25.0, 360.0, 120.0, 400.0, 600.0, 6000.0, 24.0, LoadCombination.DEAD_LIVE, 25.0, 0.0
        )
        // Absence has to mean absence: with no topping the effective width is the web itself, 120 mm, and the rib is
        // designed on it exactly as before this change. Mu 64.8 kN.m at d 364 mm on b 120 (fcd 11.167, fyd 313.04)
        // needs 748.2 mm2, so the fewest bars that carry it are two dia 22 at 760.27 mm2. CI printed that number for
        // this case before this assertion was written, and an assertion that expected a refusal was wrong: the
        // engine does not refuse on the Eq 4-4 ceiling, it warns, and 2 dia 22 carries 65.5 kN.m against Mu 64.8.
        assertEquals(
            "without a topping the flange is the web itself and the rib is designed on it, not on a flange",
            760.2654221687299, noTopping.flexureReinforcement.providedArea, 1e-6
        )
        assertTrue(
            "the flange width must be stated as the web where there is no topping: " + noTopping.codeNotes.joinToString("; "),
            noTopping.codeNotes.any { it.contains("Effective flange width 120 mm") }
        )
    }
}
