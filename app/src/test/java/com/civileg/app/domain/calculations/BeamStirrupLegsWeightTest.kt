package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup steel weight of designBeam is the schedule line the sheet prints: both read one takeoff, so
 * the results card, the schedule total and the BOQ cannot come from two different arithmetics.
 * ECP, b = 600, h = 600: a 4-leg stirrup must weigh more than the outer closed stirrup alone, because the
 * takeoff schedules the (legs - 2) internal legs as mark 4.
 */
class BeamStirrupLegsWeightTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun wideEcpBeamStirrupWeightCountsInternalLegs() {
        val r = engine.designBeam(
            width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
            deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals(4, r.stirrups.numLegs)
        // The takeoff rebuilt below has to be the one the engine built, or it is a second opinion about a different
        // beam. Three things make it the same call: the engine's own two spacings and zone, the engine's own curtailment
        // (the bars that stop short are a shorter line of their own, mark 6, and leaving it out prices a full-length
        // bottom layer the drawing no longer carries), and no bent-up bars, whose drawn extra length the engine computes
        // from the incline and this test cannot reproduce from the result. That last one is asserted, not assumed, so a
        // case that grows bent-up bars says so here instead of quietly weighing a different beam.
        assertTrue(
            "this case must carry no bent-up bars for the rebuild to be the engine's own call",
            r.bentUp == null || r.bentUp!!.bentBars.isEmpty()
        )
        val takeoff = BeamSteelTakeoff.of(
            spanMm = r.span * 1000.0, widthMm = r.width, depthMm = r.depth,
            bottomDiaMm = r.reinforcementBottom.diameter.toDouble(), bottomCount = r.reinforcementBottom.numBars,
            topDiaMm = r.reinforcementTop.diameter.toDouble(), topCount = r.reinforcementTop.numBars,
            stirrupDiaMm = r.stirrups.diameter.toDouble(), stirrupLegs = r.stirrups.numLegs,
            supportSpacingMm = r.stirrups.spacingAtSupport, midSpacingMm = r.stirrups.spacingAtMidspan,
            supportZoneMm = r.stirrups.condensationZoneLength,
            code = r.code.name, fyMpa = 360.0, fcuMpa = 25.0,
            curtailment = r.curtailment
        )
        assertEquals(takeoff.kg("3") + takeoff.kg("4"), r.stirrups.weightKg, 1e-6)
        assertTrue(takeoff.kg("4") > 0.0)
        assertEquals(takeoff.totalKg, r.steelWeight, 1e-6)
    }
}
