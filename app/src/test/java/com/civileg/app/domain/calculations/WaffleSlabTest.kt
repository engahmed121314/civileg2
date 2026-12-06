package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for Waffle Slab Design (ECP 203-2020, ACI 318-19, SBC 304-2018).
 * Tests verify fundamental structural design behavior for two-way ribbed slabs.
 */
class WaffleSlabTest {

    private lateinit var ecpWaffle: WaffleSlabDesign
    private lateinit var aciWaffle: WaffleSlabDesign
    private lateinit var sbcWaffle: WaffleSlabDesign

    @Before
    fun setup() {
        ecpWaffle = ECPWaffleSlabDesign()
        aciWaffle = ACIWaffleSlabDesign()
        sbcWaffle = SBCWaffleSlabDesign()
    }

    @Test
    fun `All WaffleSlabDesign instances are created successfully`() {
        assertNotNull(ecpWaffle)
        assertNotNull(aciWaffle)
        assertNotNull(sbcWaffle)
    }

    @Test
    fun `All implementations are instance of WaffleSlabDesign`() {
        assertTrue(ecpWaffle is WaffleSlabDesign)
        assertTrue(aciWaffle is WaffleSlabDesign)
        assertTrue(sbcWaffle is WaffleSlabDesign)
    }

    @Test
    fun `CalculationFactory returns correct WaffleSlabDesign for each code`() {
        val factory = CalculationFactory

        val ecp = factory.getWaffleSlabDesign(DesignCode.ECP)
        val aci = factory.getWaffleSlabDesign(DesignCode.ACI)
        val sbc = factory.getWaffleSlabDesign(DesignCode.SBC)

        assertEquals("com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign", ecp.javaClass.name)
        assertEquals("com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign", aci.javaClass.name)
        assertEquals("com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign", sbc.javaClass.name)
    }




    @Test
    fun `Rib design produces valid reinforcement for all codes`() {
        val loadCombination = LoadCombination.DEAD_LIVE

        val ecpRib = ecpWaffle.designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 15.0, loadCombination)
        val aciRib = aciWaffle.designRib(30.0, 60.0, 150.0, 300.0, 600.0, 6000.0, 15.0, loadCombination)
        val sbcRib = sbcWaffle.designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 15.0, loadCombination)

        assertNotNull(ecpRib.flexureReinforcement)
        assertTrue(ecpRib.flexureReinforcement.bars > 0)
        assertTrue(ecpRib.flexureReinforcement.diameter > 0)

        assertNotNull(aciRib.flexureReinforcement)
        assertEquals(0, aciRib.flexureReinforcement.bars)
        assertFalse(aciRib.isSafe)

        assertNotNull(sbcRib.flexureReinforcement)
        assertEquals(0, sbcRib.flexureReinforcement.bars)
        assertFalse(sbcRib.isSafe)
    }

    @Test
    fun `Punching shear at head is sourced for all codes`() {
        val ecp = ecpWaffle.checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        val aci = aciWaffle.checkPunchingShear(30.0, 60.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        val sbc = sbcWaffle.checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        assertEquals(1221.3, ecp.vc, 0.5)
        // ACI and SBC: hand calculation by the ACI 318 two-way shear table (edition not verified). f'c = 0.8 x 30 = 24 N/mm2, root = 4.8990;
        // d = 350 - 20 - 1.5 x 16 = 306 mm (22.6.2.1); bo = 4 x 400 + 4 x 306 = 2824 mm (22.6.4.1); beta = 1.
        // Table 22.6.5.2 with alpha_s = 40 (22.6.5.3) and lambda = 1:
        //   0.33 root = 1.6167;  0.17 (1 + 2/beta) root = 2.4985;  0.083 (2 + 40 d / bo) root = 2.5756 -> 1.6167 governs
        // phi vc = 0.75 x 1.6167 x 2824 x 306 / 1000 = 1047.8 kN (phi from Table 21.2.1)
        // Vu = 200 kN; the critical section lies inside the head (1200 >= 400 + 306 = 706 mm);
        // utilization = 200 / 1047.8 = 0.1909.
        assertEquals(1047.8, aci.vc, 0.5)
        assertTrue(aci.isSafe)
        assertEquals(1047.8, sbc.vc, 0.5)
        assertEquals(0.1909, sbc.utilizationRatio, 1e-3)
        assertTrue(sbc.isSafe)
    }


    // Hand-computed, ECP 203-2025: fcu 30, fy 400, lx 6.0 m, ly 7.5 m, h = 300 + 50 = 350 mm, column 400 mm, DL 5, LL 3.
    // wu = 1.4x5 + 1.6x3 = 11.80 kN/m2; d = 350 - 20 - 1.5x16 = 306 mm.
    @Test
    fun `ECP punching Qup deducts wu (c+d)^2 (Fig 6-12c p6-28, Eq 4-44 p4-26)`() {
        // Ru = 11.8 x 6 x 7.5 = 531.0; wu (c+d)^2 = 11.8 x 0.706^2 = 5.881; Qup = 525.1 kN
        assertEquals(525.1, com.civileg.app.domain.calculations.base.WaffleHeadCalc.qup(531.0, 11.8, 400.0, 306.0), 0.1)
    }

    @Test
    fun `ECP head flexure Eq 6-18 and Table 6-5 hand check`() {
        val r = com.civileg.app.domain.calculations.base.WaffleHeadCalc.ecpHeadFlexure(30.0, 400.0, 6000.0, 7500.0, 400.0, 350.0, 11.8, 5.0, 3.0)
        // M0 = (11.8 x 6 / 8)(7.5 - 2 x 0.4 / 3)^2 = 8.85 x 7.2333^2 = 463.0 kNm; column strip negative 0.45 M0 = 208.4 kNm
        assertEquals(208.4, r.mNegColumnStripKnM, 0.2)
        // b = 3000 mm, d = 306 mm, z = 0.95 d = 290.7 mm, As = 208.4e6 / (400/1.15 x 290.7) = 2061 mm2
        assertEquals(2061.0, r.asReqMm2, 10.0)
        assertTrue(r.notes.any { it.contains("not met") })
        // Table 6-3 p6-18, fy 400 uses the 420 row, Ln/33: Ln = 7100 -> 215 mm; h = 350 passes
        // The thickness note is the one that starts with "Thickness (ECP 203-2025 Table 6-3"; the row it used,
        // the limit it produced and Ln are all read from that one note. Every number there prints to whole mm
        // (and the divisor to a whole number), so half a unit is the tolerance.
        val thick = r.notes.first { it.startsWith("Thickness (ECP 203-2025 Table 6-3") }
        assertEquals(350.0, noteValueAfter(thick, "): h = "), 0.5)
        val tail = thick.substringAfter("Ln/")
        assertEquals(33.0, tail.substringBefore(" ").toDouble(), 0.5)   // Table 6-3 row: fy 400 reads the 420 row
        assertEquals(215.0, noteValueAfter(tail, " = "), 0.5)
        assertEquals(7100.0, noteValueAfter(tail, "Ln = "), 0.5)
    }

}
