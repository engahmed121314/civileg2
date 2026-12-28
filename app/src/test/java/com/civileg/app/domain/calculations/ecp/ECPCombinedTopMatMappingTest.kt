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
            // Both columns stated: the engine no longer designs column 2 as column 1.
            col2B = 400.0, col2T = 500.0,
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
            // Both columns stated: the engine no longer designs column 2 as column 1.
            col2B = 400.0, col2T = 500.0,
            // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
            serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
        , coverMm = 75.0)
        val engine = ECPFooting().also { it.coverMm = 75.0 }.designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0
        , (1500.0) / 1.5, (1800.0) / 1.5)
        // The counts the design states, which are the ones the selector placed: barsX counts the row spaced across
        // the width and barsY the row spaced along the length. These used to be compared with the flexure rows' own
        // numberOfBars, which is one fewer - floor(clear / spacing) without the bar at the far cover, 17 against the
        // 18 placed on this footing - so the test was holding the screen to a second count rather than to the design.
        //
        // The identity alone would pass whatever the engine states, so the number is derived here first - from the
        // design's own stated spacing, not from an assumed one. ECP's combined selector chooses the COUNT from the steel
        // the section needs (ceil(As / barArea)) and then fits the spacing to the clear width: (2300 - 2*75)/(n - 1),
        // which for this design is 2150/18 = 119.4 mm. Nineteen bars need eighteen spaces of 119.4 = 2150 mm, exactly
        // the clear width, so the outermost bar sits at the 75 mm cover and none sits inside it.
        //
        // The first version of this pinned 18, from floor(2150/125) + 1 - 125 being the spacing of the ACI/SBC layout,
        // where the design picks a spacing rather than a count. On this path it is not the spacing, and 18 was wrong.
        val clearWidthMm = 2300.0 - 2 * 75.0
        val bottomSpacingMm = engine.reinforcement.spacing
        assertEquals(
            "bars across the width: the spacings that fit the clear width at the design's own spacing, plus the end bar",
            kotlin.math.floor(clearWidthMm / bottomSpacingMm).toInt() + 1, screen.barsX
        )
        assertEquals("and the screen reads that count from the design rather than keeping its own", engine.barsAcrossWidthCount, screen.barsX)
        // barsY, derived here from the strip's own stated geometry rather than read back: the governing strip's spacing,
        // the footing length and the 75 mm cover, with the arithmetic written out so a change in the count or in the
        // helper that produces it shows up as a failure rather than as an identity. floor((L - 2*75) / s) + 1 is the row
        // as placed - the spacings that fit between the covers plus the bar at the far cover.
        val governingStrip = engine.transverseReinforcement
            .filter { it.barDiameter > 0.0 && it.spacing > 0.0 }
            .maxByOrNull { it.astProvided }!!
        val expectedTransverse = kotlin.math.floor((engine.requiredLength - 2 * 75.0) / governingStrip.spacing).toInt() + 1
        assertEquals("bars along the length, as placed", expectedTransverse, screen.barsY)
        assertEquals("and the screen reads that count from the design rather than keeping its own", engine.barsAcrossLengthCount, screen.barsY)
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
