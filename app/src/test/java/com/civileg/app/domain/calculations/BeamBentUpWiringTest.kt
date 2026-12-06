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
                assertEquals(false, bu.stirrupsReduced)
            } else {
                assertTrue(code.name, bu.bentBars.isEmpty())
            }
        }
    }

    @Test fun beamsThatAreNotSimplySupportedOrUseCustomActionsGetNoBentBars() {
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, beam(CalculatorEngine.SupportType.FIXED_FIXED, DesignCode.ECP).bentUp?.status)
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, beam(CalculatorEngine.SupportType.CANTILEVER, DesignCode.ECP).bentUp?.status)
        assertEquals(BeamBentUpBars.Status.NOT_APPLICABLE, beam(CalculatorEngine.SupportType.HINGED_HINGED, DesignCode.ECP, customMoment = 120.0).bentUp?.status)
    }
}
