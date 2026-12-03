package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Test

/** ECP 203 4-2-2-1-6 (b), printed 4-23: four legs for web width >= 400 mm or width greater than the total depth h. */
class ECPFourLegClassTest {
    private fun legs(b: Double, h: Double) = ECPBeam().calculateShearReinforcement(
        fcu = 25.0, fy = 360.0, width = b, effectiveDepth = (h - 50.0).coerceAtLeast(50.0), designShear = 100.0,
        axialLoad = 0.0, loadCombination = CalculatorEngine.LoadCombination.DEAD_LIVE, totalDepthMm = h
    ).numLegs

    @Test fun wideShallowGetsFourLegs() = org.junit.Assert.assertEquals(4, legs(350.0, 300.0))
    @Test fun wideDeepBelow400StaysTwoLegs() = org.junit.Assert.assertEquals(2, legs(350.0, 800.0))
    @Test fun width400OrMoreGetsFourLegsAnyDepth() {
        org.junit.Assert.assertTrue(legs(400.0, 300.0) >= 4)
        org.junit.Assert.assertTrue(legs(400.0, 900.0) >= 4)
    }
}
