package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table 21.2.2, read off printed page 169 (scan PDF page 188), with 21.2.2.1 for the yield strain.
 *
 * With transverse reinforcement other than spirals the factor is 0.65 when eps_t <= eps_ty, 0.90 when eps_t >= 0.005,
 * and 0.65 + 0.25 (eps_t - eps_ty) / (0.005 - eps_ty) between them. eps_ty = fy / Es, and 21.2.2.1 permits 0.002 for
 * Grade 420.
 */
class SbcPhiTable2122Test {

    @Test
    fun `the factor is the strain's, in the three zones the table prints`() {
        assertEquals(0.65, SbcPhi.flexure(0.0010, 420.0), 1e-12)      // compression-controlled
        assertEquals(0.65, SbcPhi.flexure(SbcPhi.epsTy(420.0), 420.0), 1e-12)  // the boundary itself
        assertEquals(0.775, SbcPhi.flexure(0.00355, 420.0), 1e-12)    // transition: 0.65 + 0.25 x 0.00145 / 0.0029
        assertEquals(0.90, SbcPhi.flexure(0.0050, 420.0), 1e-12)      // tension-controlled boundary
        assertEquals(0.90, SbcPhi.flexure(0.0100, 420.0), 1e-12)
    }

    @Test
    fun `the yield strain is fy over Es`() {
        assertEquals(0.0021, SbcPhi.epsTy(420.0), 1e-12)
        assertEquals(0.0020, SbcPhi.epsTy(400.0), 1e-12)
    }

    @Test
    fun `beta1 is the table's, 0_85 down to 0_65`() {
        assertEquals(0.85, SbcPhi.beta1(25.0), 1e-12)
        assertEquals(0.85, SbcPhi.beta1(28.0), 1e-12)
        assertEquals(0.80, SbcPhi.beta1(35.0), 1e-12)
        assertEquals(0.65, SbcPhi.beta1(56.0), 1e-12)
        assertEquals(0.65, SbcPhi.beta1(70.0), 1e-12)
    }

    @Test
    fun `the strain of a section follows its steel`() {
        // b 1000, d 200, f'c 25, fy 420: a light section is tension-controlled, a heavy one is not.
        assertEquals(0.90, SbcPhi.flexureFor(1000.0, 1000.0, 200.0, 420.0, 25.0).first, 1e-9)
        assertEquals(0.65, SbcPhi.flexureFor(6000.0, 1000.0, 200.0, 420.0, 25.0).first, 1e-9)
        // 3971 mm2 puts it in the transition zone at eps_t 0.003498.
        val pair = SbcPhi.flexureFor(3971.0, 1000.0, 200.0, 420.0, 25.0)
        assertEquals(0.003498, pair.second, 1e-6)
        assertEquals(0.7705, pair.first, 1e-3)
    }
}
