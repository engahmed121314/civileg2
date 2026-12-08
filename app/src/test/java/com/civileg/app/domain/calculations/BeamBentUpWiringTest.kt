package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.BeamBentUpBars
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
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

    private fun beam(support: CalculatorEngine.SupportType, code: DesignCode, customMoment: Double? = null) = engine.designBeam(
        width = 250.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0, deadLoad = 25.0, liveLoad = 15.0,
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
        // wu = 1.4 (25 + 25 x 0.25 x 0.6) + 1.6 x 15 = 64.25 kN/m over 6 m, R = wL/2 = 192.75 kN:
        //   simply supported:   no support moment, end shear 192.75 kN
        //   fixed-fixed:        -wL^2/12 = -192.75 kN.m, end shear 192.75 kN
        //   propped cantilever: -wL^2/8 = -289.125 kN.m, fixed-end shear 5wL/8 = 240.9375 kN
        //   cantilever:         -wL^2/2 = -1156.5 kN.m, fixed-end shear wL = 385.5 kN
        val wu = 1.4 * (25.0 + 25.0 * 0.25 * 0.6) + 1.6 * 15.0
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
        val r = engine.designBeam(
            width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
            deadLoad = 30.0, liveLoad = 20.0, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        val bu = r.bentUp!!
        assertEquals(BeamBentUpBars.Status.DESIGNED, bu.status)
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

    /**
     * The demand decides, not the geometry: the same section, span and bar size give no crank under a light load and
     * cranks under a heavy one, and the count the schedule prints is that result's own. The sheet, the DXF legend and
     * the BOQ all read this one takeoff, so the pair covers the four surfaces.
     */
    @Test fun aLightBeamGetsNoBentBarsAndAHeavyOneGetsThemBecauseItNeedsThem() {
        fun run(dead: Double, live: Double) = engine.designBeam(
            width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
            deadLoad = dead, liveLoad = live, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        // wu = 1.4 (2 + 25 x 0.25 x 0.6) + 1.6 x 1 = 9.65 kN/m, Vu = 28.95 kN at the support: the concrete carries it,
        // so the feature does not apply and nothing is drawn, scheduled or priced as a bent bar.
        val light = run(2.0, 1.0)
        val lightBu = light.bentUp!!
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, lightBu.status)
        assertTrue(lightBu.bentBars.isEmpty())
        assertTrue(lightBu.reason, lightBu.reason.contains("concrete alone"))

        // wu = 1.4 (30 + 3.75) + 1.6 x 20 = 79.25 kN/m, Vu = 237.75 kN: the stirrups cannot answer it alone at the spacing
        // the design adopts, so the bars are placed for the share they leave, and that count is mark 4.
        val heavy = run(30.0, 20.0)
        val heavyBu = heavy.bentUp!!
        assertEquals(BeamBentUpBars.Status.DESIGNED, heavyBu.status)
        assertTrue(heavyBu.bentBars.isNotEmpty())
        assertTrue("shortfall ${heavyBu.shortfallKn} kN", heavyBu.shortfallKn > 0.0)
        val count = heavyBu.bentBars.size
        assertEquals(heavy.reinforcementBottom.numBars, count + heavyBu.straightBars)

        val inclines = when (heavyBu.ends) {
            BeamBentUpBars.BentEnds.BOTH -> 2
            BeamBentUpBars.BentEnds.FIXED_ONLY -> 1
            BeamBentUpBars.BentEnds.NONE -> 0
        }
        fun schedule(bent: Int) = BeamSteelTakeoff.of(
            spanMm = heavy.span * 1000.0, widthMm = heavy.width, depthMm = heavy.depth,
            bottomDiaMm = heavy.reinforcementBottom.diameter.toDouble(),
            bottomCount = heavy.reinforcementBottom.numBars - bent,
            topDiaMm = heavy.reinforcementTop.diameter.toDouble(), topCount = heavy.reinforcementTop.numBars,
            stirrupDiaMm = heavy.stirrups.diameter.toDouble(), stirrupLegs = heavy.stirrups.numLegs,
            supportSpacingMm = heavy.stirrups.spacing, midSpacingMm = heavy.stirrups.spacing, supportZoneMm = 0.0,
            code = heavy.code.name, fyMpa = 420.0, fcuMpa = 30.0,
            bentUpCount = bent, bentUpDiaMm = if (bent > 0) heavyBu.barDiaMm else 0.0,
            bentUpExtraMm = if (bent > 0) inclines * heavyBu.riseMm * (
                1.0 / kotlin.math.sin(Math.toRadians(heavyBu.angleDeg)) -
                    1.0 / kotlin.math.tan(Math.toRadians(heavyBu.angleDeg))
                ) else 0.0
        )
        // The result weighs the bars it reports: the schedule the sheet prints is this same takeoff.
        assertEquals(schedule(count).totalKg, heavy.steelWeight, 1e-6)
        assertTrue(schedule(count).kg("4") > 0.0)
        // And it is not the no-crank schedule: the bars sit in mark 4, not in mark 1.
        assertEquals(0.0, schedule(0).kg("4"), 1e-9)
        assertTrue(kotlin.math.abs(schedule(0).totalKg - heavy.steelWeight) > 1e-6)
    }

    @Test fun theHandEnteredRefusalIsWordedInArabic() {
        // The card prints this reason too, so the boundary layer has to word it.
        val reason = beam(CalculatorEngine.SupportType.HINGED_HINGED, DesignCode.ECP, customMoment = 120.0).bentUp!!.reason
        assertTrue(reason, reason.isNotBlank())
        assertTrue(reason, com.civileg.app.domain.calculations.beam.BeamNoteArabic.note(reason) != reason)
    }
}
