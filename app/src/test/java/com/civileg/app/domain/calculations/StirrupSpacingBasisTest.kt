package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.StirrupSpacingBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A shear result says which state its stirrup spacing is in, and the clause that puts it there travels with it.
 *
 * SBC hand case, the one SBCBeamShearAxialTest already pins: fcu 30 gives f'c 24, sqrt(f'c) = 4.898979,
 * bw 300 mm, d 450 mm, so Vc = 0.17 x 4.898979 x 300 x 450 = 112.432 kN, phi Vc = 0.75 x 112.432 = 84.324 kN
 * and 0.5 phi Vc = 42.162 kN. Vu 240 is above phi Vc (design), Vu 60 sits between the two thresholds (the
 * Av,min of 9.6.3.3 applies), Vu 30 is at or below 0.5 phi Vc, where 9.6.3.1 requires no Av,min and the
 * spacing is only nominal.
 */
class StirrupSpacingBasisTest {

    private fun sbc(vu: Double) = SBCBeam().calculateShearReinforcement(
        fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
        designShear = vu, axialLoad = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE, grossAreaMm2 = 300.0 * 550.0
    )

    @Test
    fun `above phi Vc the design sets the spacing`() {
        val r = sbc(240.0)
        assertEquals(StirrupSpacingBasis.DESIGN_GOVERNED, r.spacingBasis)
        assertEquals("SBC 304-CR-18 22.5.10", r.spacingBasisClause)
    }

    @Test
    fun `between 0_5 phi Vc and phi Vc the Av_min of 9_6_3_3 sets the spacing`() {
        val r = sbc(60.0)
        assertEquals(StirrupSpacingBasis.CODE_MINIMUM, r.spacingBasis)
        assertEquals("SBC 304-CR-18 9.6.3.3", r.spacingBasisClause)
    }

    @Test
    fun `at or below 0_5 phi Vc the spacing is nominal because 9_6_3_1 requires no Av_min`() {
        val r = sbc(30.0)
        assertEquals(StirrupSpacingBasis.NOMINAL, r.spacingBasis)
        assertEquals("SBC 304-CR-18 9.6.3.1", r.spacingBasisClause)
        // The number stays: a nominal spacing is still a spacing the drawing prints.
        assertTrue(r.stirrupSpacing > 0.0)
    }

    @Test
    fun `the ACI and ECP paths carry no clause number this repository has not read`() {
        val aciHigh = ACIBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 240.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        val aciLow = ACIBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 1.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(StirrupSpacingBasis.DESIGN_GOVERNED, aciHigh.spacingBasis)
        assertEquals("", aciHigh.spacingBasisClause)
        assertEquals(StirrupSpacingBasis.NOMINAL, aciLow.spacingBasis)
        assertEquals("", aciLow.spacingBasisClause)

        val ecpHigh = ECPBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 240.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        val ecpLow = ECPBeam().calculateShearReinforcement(
            fcu = 30.0, fy = 420.0, width = 300.0, effectiveDepth = 450.0,
            designShear = 1.0, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(StirrupSpacingBasis.DESIGN_GOVERNED, ecpHigh.spacingBasis)
        // ECP has no band where no minimum is required: the else branch assigns minStirrups unconditionally.
        assertEquals(StirrupSpacingBasis.CODE_MINIMUM, ecpLow.spacingBasis)
        assertEquals("", ecpHigh.spacingBasisClause)
        assertEquals("", ecpLow.spacingBasisClause)
    }
}
