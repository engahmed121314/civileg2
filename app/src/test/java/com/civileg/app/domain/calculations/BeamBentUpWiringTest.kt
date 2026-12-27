// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.BeamBentUpBars
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

/**
 * Wiring of BeamBentUpBars into CalculatorEngine.designBeam. The numbers of the placement are pinned in BeamBentUpBarsTest;
 * here the engine chooses the bars, so only the rules that hold for any bar count are asserted (not a hand-derived value).
 */
class BeamBentUpWiringTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    /**
     * 300 x 700, fcu 25, fy 360, 6 m span, 25 + 15 kN/m. The section is deliberately not the 250 x 600 this test used to
     * carry: that one is over the singly reinforced limit and is now refused, so it can no longer show what bends do.
     *
     * The arithmetic behind the size, so the margin is visible rather than assumed:
     *   self weight 25 x 0.30 x 0.70 = 5.25 kN/m
     *   wu = 1.4 x (25 + 5.25) + 1.6 x 15 = 42.35 + 24 = 66.35 kN/m
     *   M  = wu L^2 / 8 = 66.35 x 36 / 8 = 298.575 kN.m
     *   d  = 700 - 40 cover - 8 stirrup - 10 half of the 20 mm bar = 642 mm
     *   K  = 298.575e6 / (25 x 300 x 642^2) = 0.0966
     *   the singly reinforced limit at fy 360, from Table 4-1's Rmax interpolated between 240 (0.214) and 420 (0.186),
     *   is 0.1953 / 1.5 = 0.1302 - so K sits at 74 per cent of the limit and the row is designed, not refused.
     */
    private fun beam(support: CalculatorEngine.SupportType, code: DesignCode, customMoment: Double? = null) = engine.designBeam(
        width = 300.0, height = 700.0, span = 6.0, fcu = 25.0, fy = 360.0, deadLoad = 25.0, liveLoad = 15.0,
        preferredDiameter = 20, code = code, supportType = support, customMoment = customMoment
    )

    @Test fun simplySupportedBeamCarriesABentUpResultThatObeysTheRules() {
        for (code in DesignCode.values()) {
            val r = beam(CalculatorEngine.SupportType.HINGED_HINGED, code)
            val bu = r.bentUp
            assertNotNull(code.name, bu)
            val n = r.reinforcementBottom.numBars
            if (bu!!.status == BeamBentUpBars.Status.DESIGNED) {
                val freeMax = n - maxOf(ceil(n / 3.0).toInt(), 2)
                assertTrue(code.name, bu.bentBars.size in 1..freeMax)
                assertEquals(code.name, n, bu.bentBars.size + bu.straightBars)
                assertTrue(code.name, bu.bentBars.all { it.startMm <= it.latestStartForFlexureMm + 1e-6 && it.endMm >= 0.0 })
                assertTrue(code.name, bu.bentBars.first().midDepthMm <= r.depth)
                assertTrue(code.name, bu.shearKn > 0.0 && bu.shearKn <= bu.shearCapKn + 1e-9)
            } else {
                assertTrue(code.name, bu.bentBars.isEmpty())
            }
        }
    }

    /**
     * The bends follow the selected support case, so a fixed-fixed or a propped cantilever span now carries them too: this
     * is a change of behaviour, not a repair of a wrong expectation. What the old gate gave them was one blanket refusal
     * ("placed for a simply supported beam under uniform load only"); a cantilever keeps a refusal, and a hand-entered
     * moment or shear still has no diagram to place the bends against.
     */
    @Test fun aCantileverOrAHandEnteredActionGetsNoBentBars() {
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, beam(CalculatorEngine.SupportType.CANTILEVER, DesignCode.ECP).bentUp?.status)
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, beam(CalculatorEngine.SupportType.HINGED_HINGED, DesignCode.ECP, customMoment = 120.0).bentUp?.status)
    }

    @Test fun aRollerHingedSpanIsTheSimplySupportedOne() {
        for (code in DesignCode.values()) {
            val hinged = beam(CalculatorEngine.SupportType.HINGED_HINGED, code).bentUp
            val roller = beam(CalculatorEngine.SupportType.ROLLER_HINGED, code).bentUp
            assertNotNull(code.name, roller)
            assertEquals(code.name, hinged, roller)
        }
    }

    @Test fun eachCaseHandsItsOwnDiagramToTheBends() {
        // wu = 1.4 (25 + 25 x 0.30 x 0.70) + 1.6 x 15 = 42.35 + 24 = 66.35 kN/m over 6 m, R = wL/2 = 199.05 kN:
        //   simply supported:   no support moment, end shear 199.05 kN
        //   fixed-fixed:        -wL^2/12 = -199.05 kN.m, end shear 199.05 kN
        //   propped cantilever: -wL^2/8 = -298.575 kN.m, fixed-end shear 5wL/8 = 248.8125 kN
        //   cantilever:         -wL^2/2 = -1194.3 kN.m, fixed-end shear wL = 398.1 kN
        val wu = 1.4 * (25.0 + 25.0 * 0.30 * 0.70) + 1.6 * 15.0
        fun check(t: CalculatorEngine.SupportType, moment: Double, shear: Double, ends: BeamBentUpBars.BentEnds) {
            val bu = beam(t, DesignCode.ECP).bentUp
            assertNotNull(t.name, bu)
            assertEquals(t.name, moment, bu!!.momentAtSupportKnM, 1e-6)
            assertEquals(t.name, shear, bu.shearAtSupportKn, 1e-6)
            assertEquals(t.name, ends, bu.ends)
        }
        check(CalculatorEngine.SupportType.HINGED_HINGED, 0.0, wu * 3.0, BeamBentUpBars.BentEnds.BOTH)
        check(CalculatorEngine.SupportType.ROLLER_HINGED, 0.0, wu * 3.0, BeamBentUpBars.BentEnds.BOTH)
        check(CalculatorEngine.SupportType.FIXED_FIXED, -wu * 36.0 / 12.0, wu * 3.0, BeamBentUpBars.BentEnds.BOTH)
        check(CalculatorEngine.SupportType.FIXED_HINGED, -wu * 36.0 / 8.0, 5.0 * wu * 6.0 / 8.0, BeamBentUpBars.BentEnds.FIXED_ONLY)
        check(CalculatorEngine.SupportType.CANTILEVER, -wu * 36.0 / 2.0, wu * 6.0, BeamBentUpBars.BentEnds.NONE)
    }
    /**
     * The co-design, end to end: a beam whose stirrups would be closer than the code maximum gets them relaxed by the shear
     * the bent bars carry, and the spacing the sheet, the card and the takeoff read is the relaxed one. Relationships only:
     * the placement numbers are pinned in BeamBentUpBarsTest.
     */
    @Test fun theBentBarsRelaxTheStirrupsAndOneSpacingReachesEverySurface() {
        // A loaded span long enough that the bends can be placed at all. Shortening the span does raise the shear
        // (wL/2) and drop the moment (wL^2/8), which is why this case was first written short, but the span is not the
        // only thing the check reads: a bend may leave the bottom only where the bars that stay still carry the moment,
        // and that flexural cut-off has to clear the crank's own geometry - the incline's run plus the anchorage
        // extension ext = max(d, 0.3 d + 10 db). Lengthening the span raises the cut-off while ext + run do not move.
        //   at 3.5 m the bars left carry 194.9 kN.m, the cut-off is 1198 mm and ext + run is 1284 mm: 86 mm short, so
        //     no bend, and the page prints that as NONE_POSSIBLE with the reason naming the moment;
        //   at 4.5 m the bars left carry 360.6 kN.m, the cut-off is 2250 mm, and the gap is +970 mm, so the bend fits.
        //   at 4.0 m it refuses for a different reason again: the stirrups already sit at the 200 mm maximum, so a bent
        //     bar could not widen them and none is placed - the stirrupsBuyNothing branch, not the cut-off one.
        // Those three lines are the whole check; a span picked without them is a guess, and three earlier fixtures were.
        //   300 x 700, fcu 30, fy 420, span 3.5 m, 50 dead + 40 live kN/m
        //   self weight 25 x 0.30 x 0.70 = 5.25 kN/m
        //   wu = 1.4 x (50 + 5.25) + 1.6 x 40 = 77.35 + 64 = 141.35 kN/m
        //   M  = wu L^2 / 8 = 141.35 x 20.25 / 8 = 357.8 kN.m
        //   d  = 700 - 40 - 8 - 10 = 642 mm (20 mm bar; the preferred 16 does not cover the steel in two rows)
        //   K  = 357.8e6 / (30 x 300 x 642^2) = 0.0965, against the singly reinforced limit 0.186 / 1.5 = 0.124 at
        //        fy 420 - 78 per cent of it, so the row is designed and not refused
        //   Vu = wu L / 2 = 141.35 x 4.5 / 2 = 318.0 kN at the support, well over the concrete's own contribution, so the
        //        web shear is real and the stirrups have something to gain from the bars.
        // The shortfall is deliberately not asserted: the sweep printed 215.0 kN at this span with the bars designed, and
        // 250.7 kN at 5.0 m likewise, so the shortfall is not what decides the refusal and a case pinning it would pin a
        // coincidence. What decides it is the cut-off against ext + run, above.
        // The spacings themselves are the engine's: this case asserts the relationship (the full-demand spacing is
        // tighter than the used one) and that the used spacing is the single value the sheet, the card and the takeoff
        // read, not a millimetre figure this comment could pin without running the engine.
        val r = engine.designBeam(
            width = 300.0, height = 700.0, span = 4.5, fcu = 30.0, fy = 420.0,
            deadLoad = 50.0, liveLoad = 40.0, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        val bu = r.bentUp!!
        assertEquals(BeamBentUpBars.Status.DESIGNED, bu.status)
        assertTrue("bent bars ${bu.bentBars.size}", bu.bentBars.size >= 1)
        // Two stay straight whatever else happens: the stirrup corners need them.
        assertTrue("straight bars ${bu.straightBars}", bu.straightBars >= 2)
        assertEquals(r.reinforcementBottom.numBars, bu.bentBars.size + bu.straightBars)
        assertTrue("relaxed", bu.stirrupsReduced)
        assertTrue("full demand spacing ${bu.stirrupSpacingFullDemandMm} vs used ${bu.stirrupSpacingUsedMm}",
            bu.stirrupSpacingFullDemandMm < bu.stirrupSpacingUsedMm)
        assertTrue("stirrups carry a share: ${bu.stirrupShearKn} kN", bu.stirrupShearKn > 0.0)
        // The one spacing: the result the sheet, the card and the takeoff all read.
        assertEquals(bu.stirrupSpacingUsedMm, r.stirrups.spacing, 1e-9)
        assertEquals(bu.stirrupSpacingUsedMm, r.stirrups.spacingAtMidspan, 1e-9)
        // The capacity the card prints is the links plus the bars, and the links' own check is against the reduced demand.
        assertTrue("capacity ${r.shearCapacity} against Vu ${r.vu}", r.shearCapacity >= r.vu - 1e-6)
        assertTrue(r.shearCodeReview!!.numericChecksPass)
    }

    @Test fun theHandEnteredRefusalIsWordedInArabic() {
        // The card prints this reason too, so the boundary layer has to word it.
        val reason = beam(CalculatorEngine.SupportType.HINGED_HINGED, DesignCode.ECP, customMoment = 120.0).bentUp!!.reason
        assertTrue(reason, reason.isNotBlank())
        assertTrue(reason, com.civileg.app.domain.calculations.beam.BeamNoteArabic.note(reason) != reason)
    }
}
