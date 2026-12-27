package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import io.mockk.mockk
import org.junit.Test

/**
 * The hogging (top) mat between the columns reaches the result and the screen model.
 * Hand anchor, ECP golden case (P 1500/1800 kN factored = 1000/1200 service x 1.5, columns 400x500, c-c 4.0 m, SBC 200, t = 500, fcu 25, fy 360):
 * L = 5.70, B = 2.30, q = 251.72 kPa, w = 251.72*2.30 = 578.9 kN/m, x0 = P1/w = 2.591 m (between col1X = 0.668 and col2X = 4.668),
 * Mu,neg = 940.3 kN.m (ECPCombinedFootingHandCheckTest), As,top = 8266 mm2 = 82.66 cm2.
 *
 * As,top here is DERIVED BY REFERENCE: it is the same quantity ECPCombinedFootingHandCheckTest asserts as longTopAs
 * (82.6637 cm2), read through a second path. It is not an independent confirmation of the hand check, and it moves
 * whenever that hand check moves - so when the hand check's depth or bar changes, this number is edited to match it,
 * not the other way round.
 */
class ECPCombinedTopMatMappingTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun facadeCarriesTheTopMatSteel() {
        // Factored interface loads (the convention of this path): 1500/1800 kN = 1000/1200 service x 1.5.
        val r = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5)
        val top = r.topReinforcement
        assertTrue(top != null)
        assertEquals(8266.37, top!!.astRequired, 5.0)
        assertTrue(top.numberOfBars > 0 && top.barDiameter > 0)
    }

    @Test fun screenModelGetsTheTopMatFromTheEngineResult() {
        val screen = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
            p2 = 1800.0, distance = 4000.0,
            // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
            serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
        , coverMm = 75.0)
        // same inputs the screen path hands to the engine are used by calculateFooting (initial depth 600, column width/depth as entered)
        val expect = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5).topReinforcement
        assertEquals(expect?.numberOfBars ?: 0, screen.reinforcementTopX)
        if (expect != null) assertEquals(expect.barDiameter.toInt(), screen.topBarDiameter)
    }

    // The bottom counts on the screen are the engine's own selection (ECP: whole-width longBottomBars and transBottomBars), not a spacing derivation.
    @Test fun screenBottomCountsAreTheEnginesBars() {
        val screen = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
            p2 = 1800.0, distance = 4000.0,
            // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
            serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
        , coverMm = 75.0)
        val engine = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5)
        assertEquals(engine.reinforcement.numberOfBars, screen.barsX)
        assertEquals(engine.transverseReinforcement.first().numberOfBars, screen.barsY)
        assertEquals(engine.reinforcement.barDiameter.toInt(), screen.barDiameter)
    }

    /**
     * The anchorage the sheet prints is the design's own verdict, reached where the column was placed.
     *
     * This is the compile-time guard the wiring needed: it builds the combined footing through the engine's own path -
     * the facade CalculatorEngine.designCombinedFooting delegates to - so a design that stops stating its top mat
     * anchorage (the parameter dropped, the field moved, the mapping not carrying it) fails to compile here, and a
     * reader that recomputes the face from its own expression lands off the number below.
     */
    @Test fun facadeStatesTheTopMatAnchorageFromTheFaceItPlacedTheColumnAt() {
        val r = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5)
        val a = r.topAnchorage
        assertTrue("the combined design states its top mat anchorage", a != null)
        // col1X = 0.668 m from the near end and column 1 is 500 mm deep, so its face sits at 668 - 250 = 418 mm; the top
        // bar ends at the 75 mm cover line, so 343 mm of bar anchors past that face.
        assertEquals(343.0, a!!.availableMm, 1.0)
        assertTrue("the required hooked length is stated", a.requiredMm > 0.0)
        assertTrue(a.line().contains("ECP 203 Table 4-7"))
    }
}
