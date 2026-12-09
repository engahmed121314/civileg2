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
 * Mu,neg = 940.3 kN.m (ECPCombinedFootingHandCheckTest), As,top = 8240 mm2 = 82.40 cm2.
 */
class ECPCombinedTopMatMappingTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun facadeCarriesTheTopMatSteel() {
        // Factored interface loads (the convention of this path): 1500/1800 kN = 1000/1200 service x 1.5.
        val r = ECPFooting().designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 500.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0,
            serviceAxialLoad1 = 1500.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP),
            serviceAxialLoad2 = 1800.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        )
        val top = r.topReinforcement
        assertTrue(top != null)
        assertEquals(8240.0, top!!.astRequired, 5.0)
        assertTrue(top.numberOfBars > 0 && top.barDiameter > 0)
    }

    @Test fun screenModelGetsTheTopMatFromTheEngineResult() {
        val screen = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
            p2 = 1800.0, distance = 4000.0
        )
        // same inputs the screen path hands to the engine are used by calculateFooting (initial depth 600, column width/depth as entered)
        val expect = ECPFooting().designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0,
            serviceAxialLoad1 = 1500.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP),
            serviceAxialLoad2 = 1800.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        ).topReinforcement
        assertEquals(expect?.numberOfBars ?: 0, screen.reinforcementTopX)
        if (expect != null) assertEquals(expect.barDiameter.toInt(), screen.topBarDiameter)
    }

    // The bottom counts on the screen are the engine's own selection (ECP: whole-width longBottomBars and transBottomBars), not a spacing derivation.
    @Test fun screenBottomCountsAreTheEnginesBars() {
        val screen = engine.calculateFooting(
            CalculatorEngine.FootingType.COMBINED, 1500.0, 25.0, 360.0, 200.0, 400.0, 500.0, DesignCode.ECP,
            p2 = 1800.0, distance = 4000.0
        )
        val engine = ECPFooting().designCombinedFooting(
            25.0, 360.0, 1500.0, 1800.0, 4000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 500.0, 400.0, 500.0,
            serviceAxialLoad1 = 1500.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP),
            serviceAxialLoad2 = 1800.0 / LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        )
        assertEquals(engine.reinforcement.numberOfBars, screen.barsX)
        assertEquals(engine.transverseReinforcement.first().numberOfBars, screen.barsY)
        assertEquals(engine.reinforcement.barDiameter.toInt(), screen.barDiameter)
    }
}
