package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T-section flexure with phi from the section's own strain, SBC 304-CR-18 Table 21.2.1 and Table 21.2.2.
 *
 * The rib section these engines use by default: f'c = 0.8*30 = 24 MPa, fy 420, beff 600, bw 150, hf 60,
 * d = 250 - 20 - 10 = 224 mm.
 *
 *   Mu 45 kN.m  -> block depth 19.0 mm, inside the flange: the rectangular answer over beff, unchanged, As 555.1 mm2
 *   Mu 132 kN.m -> block depth 68.6 mm, into the web, eps_t 0.0053, still tension-controlled: phi 0.90, As 1811.1 mm2
 *   Mu 134 kN.m -> no section carries it. At phi 0.65 the block would have to be deeper than d, and the capacity there
 *                  is 0.65 * [0.85*24*(600-150)*60*(224-30) + 0.85*24*150*224*(224/2)] = 0.65 * 183.6 = 119.3 kN.m,
 *                  below 134. The tension-controlled limit is this section's ceiling, so there is no band to
 *                  interpolate over: the honest answer is refusal, which is what comes back.
 */
class SbcFlexureTPhiTest {

    private val bf = 600.0
    private val bw = 150.0
    private val hf = 60.0
    private val d = 224.0
    private val fc = 24.0
    private val fy = 420.0

    @Test
    fun flangeCaseIsTheRectangularAnswerToTheMillimetre() {
        val t = SbcFlexure.requiredSteelT(45.0, bf, bw, hf, d, fc, fy)
        val rect = SbcFlexure.requiredSteel(45.0, bf, d, fc, fy)
        assertTrue(t.hasSolution && rect.hasSolution)
        assertEquals(rect.asRequired, t.asRequired, 0.0)
        assertEquals(rect.phi, t.phi, 0.0)
        assertEquals(rect.epsT, t.epsT, 0.0)
        assertEquals(555.1, t.asRequired, 0.5)
    }

    @Test
    fun blockInTheWebAndStillTensionControlledIsUnchangedAt090() {
        val t = SbcFlexure.requiredSteelT(132.0, bf, bw, hf, d, fc, fy)
        assertTrue(t.hasSolution)
        assertEquals(0.90, t.phi, 1e-9)
        assertTrue("eps_t ${t.epsT} must be past the boundary", t.epsT >= 0.0051)
        assertEquals(1811.1, t.asRequired, 1.0)
    }

    @Test
    fun pastTheSectionsCeilingIsReportedAsNoSolution() {
        val t = SbcFlexure.requiredSteelT(134.0, bf, bw, hf, d, fc, fy)
        assertFalse(t.hasSolution)
        assertTrue(t.asRequired.isNaN())
    }

    @Test
    fun joistRibRecordsThePhiAndRefusesPastItsCeiling() {
        val light = SBCJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 3.0,
            designMoment = 45.0, designShear = 25.0,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertEquals(555.1, light.requiredReinforcement, 0.5)
        assertTrue(light.codeNotes.any { it.contains("phi = 0.900") })

        val heavy = SBCJoistSlab().designHordiSlab(
            fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 600.0,
            totalThickness = 250.0, toppingThickness = 60.0, span = 3.0,
            designMoment = 134.0, designShear = 25.0,
            supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
            loadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
        )
        assertTrue(heavy.warnings.any { it.contains("no section carries this moment") })
    }
}
