package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * C-1: ECP 203-2025 waffle slab - solid head flexure + punching + deflection
 * were fully hardcoded (d = 200, 8x16@150, providedArea = 1608, requiredArea = 1000,
 * isSafe = true; vu = 100.0 ignoring loads; Ig = 1000x300^3/12 + w = 10 hardcoded).
 *
 * Hand-computed values for the standard input below:
 *  wu = 1.4x4 + 1.6x3 = 10.4 kN/m2; tributary = 10.4x6x6 = 374.4 kN
 *  head moment = wu x hs^3/8 = 1.3 kN.m; headDepth = 400+75 = 475 -> d = 449 mm
 *  moment As = 1.3e6/((360/1.15)x0.8x449) = 11.56 mm2 < min 0.0015x1000x449 = 673.5
 *  spacing = floor(113.097x1000/673.5/10)x10 = 160 mm; provided = 113.097x1000/160 = 706.858 mm2
 *  bars = ceil(1000/160) = 7
 * Basis: ECP 203-2025 flexure (printed 4-12..4-14), punching Eqs 4-46-a/b/c
 * (printed 4-25..4-29), deflection Table 4-10 + Eq 4-81 (printed 4-65).
 */
class ECPWaffleSlabDesignTest {

    private lateinit var engine: ECPWaffleSlabDesign

    @Before
    fun setup() {
        engine = ECPWaffleSlabDesign()
    }

    private fun standardInput() = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0,
        ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0,
        columnWidth = 400.0, columnDepth = 400.0,
        fcu = 25.0, fy = 360.0,
        liveLoad = 3.0, deadLoad = 4.0,
        clearCover = 25.0, designCode = DesignCode.ECP
    )

    @Test
    fun `solid head required area is min steel 673_5 mm2 (not hardcoded 1000)`() {
        val head = engine.design(standardInput()).solidHeadDesign
        assertNotNull(head)
        assertEquals(673.5, head!!.flexureReinforcement.requiredArea, 0.01)
    }

    @Test
    fun `solid head bar selection is 12 mm at 160 mm (not hardcoded 8x16 at 150)`() {
        val flex = engine.design(standardInput()).solidHeadDesign!!.flexureReinforcement
        assertEquals(12, flex.diameter)
        assertEquals(160, flex.spacing)
        assertEquals(7, flex.bars)
        assertEquals(706.8583, flex.providedArea, 0.01)
    }

    @Test
    fun `punching vu uses factored total tributary load 374_4 kN (not hardcoded 100)`() {
        val result = engine.design(standardInput())
        assertEquals(374.4, result.punchingShearCheck!!.vu, 0.01)
        assertTrue(result.punchingShearCheck.vc > result.punchingShearCheck.vu)
        assertTrue(result.punchingShearCheck.isSafe)
    }

    @Test
    fun `solid head isSafe is computed (provided ge required and punching safe)`() {
        val head = engine.design(standardInput()).solidHeadDesign!!
        assertEquals(head.punchingShear.isSafe &&
            head.flexureReinforcement.providedArea >= head.flexureReinforcement.requiredArea,
            head.isSafe)
    }

    @Test
    fun `deflection uses deemed-to-satisfy span-depth (allowable gt 0, no hardcoded w)`() {
        val defl = engine.design(standardInput()).deflectionCheck
        assertNotNull(defl)
        assertTrue(defl!!.allowable > 0.0)
        assertTrue(defl.ratio > 0.0)
    }
}
