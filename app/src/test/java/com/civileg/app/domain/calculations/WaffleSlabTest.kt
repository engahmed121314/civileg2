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
    fun `ECP Waffle Slab full design returns valid result`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.ECP
        )

        val result = ecpWaffle.design(input)

        assertNotNull(result)
        assertTrue(result.concreteVolume > 0)
        assertTrue(result.steelWeight > 0)
        assertTrue(result.cost > 0)
        assertNotNull(result.ribDesign)
        assertNotNull(result.punchingShearCheck)
        assertNull(result.deflectionCheck)
    }

    @Test
    fun `ACI Waffle Slab full design returns valid result`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 60.0,  // ACI uses ksi
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.ACI
        )

        val result = aciWaffle.design(input)

        assertNotNull(result)
        assertTrue(result.concreteVolume > 0)
        assertTrue(result.steelWeight > 0)
        assertNotNull(result.ribDesign)
    }

    @Test
    fun `SBC Waffle Slab full design returns valid result`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0, designCode = DesignCode.SBC
        )

        val result = sbcWaffle.design(input)

        assertNotNull(result)
        assertTrue(result.concreteVolume > 0)
        assertTrue(result.steelWeight > 0)
        assertNotNull(result.ribDesign)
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
        assertTrue(aciRib.flexureReinforcement.bars > 0)

        assertNotNull(sbcRib.flexureReinforcement)
        assertTrue(sbcRib.flexureReinforcement.bars > 0)
    }

    @Test
    fun `Punching shear at head is sourced for all codes`() {
        val ecp = ecpWaffle.checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        val aci = aciWaffle.checkPunchingShear(30.0, 60.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        val sbc = sbcWaffle.checkPunchingShear(30.0, 400.0, 1200.0, 400.0, 200.0, 200.0, 350.0)
        assertEquals(1221.3, ecp.vc, 0.5)
        assertEquals(1047.9, aci.vc, 0.5)
        assertEquals(1047.9, sbc.vc, 0.5)
    }

    @Test
    fun `Different codes produce different results for same geometry`() {
        val input = WaffleSlabInput(
            lx = 6000.0, ly = 7500.0,
            ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0,
            toppingThickness = 50.0, solidHeadSize = 1000.0,
            columnWidth = 400.0, columnDepth = 400.0,
            fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, deadLoad = 3.0,
            clearCover = 25.0
        )

        val ecpResult = ecpWaffle.design(input.copy(designCode = DesignCode.ECP))
        val aciResult = aciWaffle.design(input.copy(designCode = DesignCode.ACI))
        val sbcResult = sbcWaffle.design(input.copy(designCode = DesignCode.SBC))

        // Each code should produce different steel weights due to different load factors and formulas
        assertTrue(ecpResult.steelWeight > 0.0)
        assertTrue(aciResult.steelWeight > 0.0)
        assertTrue(sbcResult.steelWeight > 0.0)

        // At least one should be different (different safety factors)
        val allDifferent = (ecpResult.steelWeight != aciResult.steelWeight) ||
                          (aciResult.steelWeight != sbcResult.steelWeight) ||
                          (ecpResult.steelWeight != sbcResult.steelWeight)
        assertTrue(allDifferent)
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
        assertTrue(r.notes.any { it.contains("Ln/33 = 215") })
    }

    @Test
    fun `ECP waffle result carries no unverified clause note`() {
        val r = ecpWaffle.design(WaffleSlabInput(fcu = 30.0, fy = 400.0, lx = 6000.0, ly = 7500.0, ribHeight = 300.0, ribWidth = 150.0,
            ribSpacing = 600.0, toppingThickness = 50.0, solidHeadSize = 1200.0, columnWidth = 400.0, deadLoad = 5.0, liveLoad = 3.0))
        assertFalse(r.codeNotes.any { it.contains("clause not verified") })
        assertEquals(525.1, r.punchingShearCheck!!.vu, 0.1)
        assertFalse(r.isSafe)
    }
}
