package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.AdvancedBeamResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * ECPAdvancedBeam.designDeepBeam against ECP 203 6-3-2: a beam is deep at L/d not over 4.0 (6-3-2-1 item أ, Eq 6-28),
 * d the effective depth; the hypothetical design method is available at L/d not over 1.25 for a simply supported beam
 * (6-3-2-2 item أ, Eq 6-29a). The old function divided by the overall depth, called the member deep only below 4.0, and
 * cited a clause 6-2-6 the print does not have.
 *
 * Section 300 x 1000, fcu 30, fy 400, cover and bar allowance 50 mm so d = 950 mm. D 20 + L 20: the factored load is
 * 60 kN/m whichever way the ECP combination is formed, because at D = L 1.4D+1.6L = 1.5 (D+L).
 * L/d is span x 1000 / 950: span 0.9 m gives 0.947, 3.0 gives 3.158, 3.8 gives 4.000 exactly, 5.0 gives 5.263.
 * Moment at 3.0 m: 60 x 3.0^2 / 8 = 67.5 kN.m. Steel the lever-arm check asks for, z = 0.5 d, fs = 400 / 1.15:
 * 67.5e6 / (347.826 x 475) = 408.55 mm2. The old 0.0025 Ag floor was 0.0025 x 300 x 950 = 712.5 mm2.
 */
class EcpDeepBeamClassificationTest {
    private fun design(span: Double, dead: Double = 20.0, live: Double = 20.0): AdvancedBeamResult =
        ECPAdvancedBeam().designDeepBeam(span, 300.0, 1000.0, 30.0, 400.0, dead, live, LoadCombination.DEAD_LIVE)

    private fun text(r: AdvancedBeamResult) = (r.codeNotes + r.warnings).joinToString("\n")

    @Test fun belowTheMethodLimitNoWarningAboutEitherThreshold() {
        val r = design(0.9)
        assertTrue(text(r), r.codeNotes.any { it.contains("L/d = 0.95") && it.contains("Deep Beam") && it.contains("Eq 6-28") })
        assertTrue("no threshold warning at L/d 0.947: " + r.warnings, r.warnings.none { it.contains("1.25") || it.contains("4.0") })
    }

    @Test fun betweenTheMethodLimitAndFourIsStillDeepAndSaysTheMethodIsNotAvailable() {
        val r = design(3.0)
        assertTrue(text(r), r.codeNotes.any { it.contains("L/d = 3.16") && it.contains("Deep Beam") })
        assertTrue("a warning must name 1.25: " + r.warnings, r.warnings.any { it.contains("1.25") })
        assertTrue("the member is deep, so it must not be called not deep: " + r.warnings, r.warnings.none { it.contains("ليس كمرة عميقة") })
    }

    @Test fun exactlyFourIsDeep() {
        val r = design(3.8)
        assertTrue(text(r), r.codeNotes.any { it.contains("L/d = 4.00") && it.contains("→ Deep Beam") })
        assertTrue(r.warnings.none { it.contains("ليس كمرة عميقة") })
    }

    @Test fun aboveFourIsNotDeep() {
        val r = design(5.0)
        assertTrue(text(r), r.codeNotes.any { it.contains("L/d = 5.26") && it.contains("NOT a Deep Beam") })
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("ليس كمرة عميقة") })
    }

    @Test fun noPrintedClauseThePrintDoesNotHaveIsCited() {
        val r = design(3.0)
        val all = text(r) + r.flexureResult.codeNotes.joinToString("\n") + r.shearResult.codeNotes.joinToString("\n") +
            r.deflectionCheck.message + r.deflectionCheck.recommendation
        assertFalse("6-2-6 is not a clause of the print: $all", all.contains("6-2-6"))
        assertFalse("no page locator on a sheet: $all", all.contains("printed pp"))
    }

    @Test fun steelIsWhatTheLeverArmCheckAsksForWithNoUnsourcedFloor() {
        val r = design(3.0)
        assertEquals(408.55, r.flexureResult.astRequired, 0.05)
        assertTrue("the old floor was 712.5 mm2", r.flexureResult.astRequired < 712.5)
    }

    @Test fun noLoadHasNoMomentAndNoSteelToDesign() {
        try {
            design(3.0, 0.0, 0.0)
            fail("a zero load must be refused, not given a minimum-steel beam")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message, e.message!!.contains("no moment"))
        }
    }
}
