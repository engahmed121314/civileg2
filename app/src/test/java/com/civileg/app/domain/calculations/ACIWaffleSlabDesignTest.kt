package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * C-32: ACI 318 waffle slab - same hardcoded fakes as C-1 (d = 165 hardcoded,
 * 8x16@150, providedArea = 1608, requiredArea = 1000, isSafe = true;
 * vu = 100.0; meaningless bo and Ig).
 *
 * Hand-computed values for the standard input below:
 *  wu = 1.2x4 + 1.6x3 = 9.6 kN/m2; axial = 9.6x36 = 345.6 kN
 *  head moment = 9.6x36x6/32 = 64.8 kN.m; headDepth = 475 -> d = 440 mm; fc' = 20
 *  Rn = 0.3719, rho = 1.0446e-3, As = 459.63 mm2
 *  min steel = max(0.25sqrt(20)/360, 1.4/360)x1000x440 = 1711.11 mm2 (governs)
 *  bars = ceil(1711.11/201.062) = 9x16mm; spacing = (1000-50)/8 = 118 mm
 *  bo = 2(400+400)+4x440 = 3360; vc1 governs = 0.33sqrt(20)x3360x440/1000 = 2181.83
 *  vc = 0.75x2181.83 = 1636.37 kN; ratio = 345.6/1636.37 = 0.2112
 * Basis: ACI 318-14 (= SBC 304-CR-18 text): 9.6.1.2 (printed p.67),
 * Table 22.6.5.2 (printed p.183), 22.6.4.1 (printed p.177).
 */
class ACIWaffleSlabDesignTest {

    private lateinit var engine: ACIWaffleSlabDesign

    @Before
    fun setup() {
        engine = ACIWaffleSlabDesign()
    }

    private fun standardInput() = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0,
        ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0,
        columnWidth = 400.0, columnDepth = 400.0,
        fcu = 25.0, fy = 360.0,
        liveLoad = 3.0, deadLoad = 4.0,
        clearCover = 25.0, designCode = DesignCode.ACI
    )

    @Test
    fun `solid head required area is 459_63 mm2 from real flexure (not hardcoded 1000)`() {
        val flex = engine.design(standardInput()).solidHeadDesign!!.flexureReinforcement
        assertEquals(459.63, flex.requiredArea, 0.05)
    }

    @Test
    fun `solid head provides min steel 9x16mm at 118mm (not hardcoded 8x16 at 150)`() {
        val flex = engine.design(standardInput()).solidHeadDesign!!.flexureReinforcement
        assertEquals(16, flex.diameter)
        assertEquals(9, flex.bars)
        assertEquals(118, flex.spacing)
        assertEquals(1809.56, flex.providedArea, 0.01)
    }

    @Test
    fun `punching uses real demand 345_6 kN and vc 1636_37 kN (not hardcoded 100 or 200)`() {
        val result = engine.design(standardInput())
        val punch = result.punchingShearCheck!!
        assertEquals(345.6, punch.vu, 0.01)
        assertEquals(1636.37, punch.vc, 0.05)
        assertTrue(punch.isSafe)
        assertEquals(0.21120, punch.utilizationRatio, 0.0001)
    }

    @Test
    fun `solid head isSafe is computed from flexure and punching`() {
        val head = engine.design(standardInput()).solidHeadDesign!!
        assertTrue(head.isSafe)
        assertEquals(head.punchingShear.isSafe &&
            head.flexureReinforcement.providedArea >= head.flexureReinforcement.requiredArea,
            head.isSafe)
    }

    @Test
    fun `deflection uses real T-section properties (allowable = span over 240)`() {
        val defl = engine.design(standardInput()).deflectionCheck
        assertNotNull(defl)
        assertEquals(6000.0 / 240.0, defl!!.allowable, 0.01)
        assertTrue(defl.immediate >= 0.0)
    }
}
