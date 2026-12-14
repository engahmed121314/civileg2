package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Shaft material factors with the eccentricity brace, ECP 203-2025 3-2-1-2 case (ب) (Eq 3-16-a/b):
 * gamma_c = 1.5 x brace, gamma_s = 1.15 x brace, brace = max(7/6 - (e/t)/3, 1), the demand
 * eccentricity e = max(Mu, Pu x e_min)/Pu floored at e/t = 0.05, flat factors when Pu = 0.
 * Before this patch the factors were flat at 1.5 / 1.15 for every eccentricity.
 *
 * Hand case: D = 500 mm, fcu = 30, pile fy = 400, service axial 2000 kN, service moment 300 kN.m
 * (factored at the page's 1.6):
 *   Nu = 2000 x 1000 x 1.6 = 3.2e6 N;  Mu = 300 x 1e6 x 1.6 = 4.8e8 N.mm
 *   e = 4.8e8 / 3.2e6 = 150 mm;  e/t = 150 / 500 = 0.30
 *   brace = 7/6 - 0.30/3 = 1.0666667  ->  gamma_c = 1.6, gamma_s = 1.2266667
 *   Ag = pi x 500^2 / 4 = 196,349.54 mm2;  d' = 75 + 10 + 20/2 = 95;  d = 500 - 95 = 405;  lever arm = 310 mm
 *     d' used to be cover + 10 = 85 while d already assumed the 20 mm bar, so the lever arm was 10 mm too long and the
 *     steel demand 10 mm short. Both now come from the one inset.
 *   concrete capacity C = 0.45 x 30 x 196,349.54 / gamma_c:
 *     flat 1,767,145.87 N -> braced 1,656,699.25 N   (-6.25%)
 *   steel demand = Mu - C x 155:
 *     206,092,390.52 -> 223,211,616.11 N.mm
 *   As required = demand / (fy/gamma_s x 310):
 *     206,092,390.52 / 107,826.09 = 1,911.34 -> 223,211,616.11 / 101,086.95 = 2,208.11 mm2  (+15.53%)
 *   provided (minimum 6 bars, the bar picker): 7 x 20 mm (2,199.11 mm2) -> 6 x 22 mm (2,280.80 mm2)
 * The flat-factor value 1,772.23 mm2 is what the engine returned before this patch for the same case
 * (engine run), so the test also pins the before/after movement.
 */
class ECPPileGammaCaseBTest {
    private val engine = ECPPileFoundation()
    private val input = PileInput(pileDiameter = 500.0, fcu = 30.0, fy = 400.0, fyp = 400.0)

    @Test fun lowEccentricityRaisesTheMaterialFactors() {
        val r = engine.designPileReinforcement(input, 2000.0, 300.0)
        assertEquals(1.0666667, r.gammaBrace, 1e-6)
        assertEquals(2208.11, r.requiredLongitudinalArea, 0.5)
        assertEquals(15.53, r.steelDemandIncreasePct!!, 0.01)
        assertEquals(6, r.longitudinalBars)
        assertEquals(22, r.longitudinalDiameter)
    }

    @Test fun eccentricityRatioFloorsAtMinimum() {
        // e/t = 0.03 is below the 0.05 floor: the floor binds and the result equals the e/t = 0.05 case.
        val floored = engine.designPileReinforcement(input, 2000.0, 30.0)   // e = 15 mm, e/t = 0.03
        val atFloor = engine.designPileReinforcement(input, 2000.0, 50.0)   // e = 25 mm, e/t = 0.05
        assertEquals(1.15, floored.gammaBrace, 1e-9)
        assertEquals(1.15, atFloor.gammaBrace, 1e-9)
        assertNull(floored.steelDemandIncreasePct)  // the flat demand is zero, so no percentage
        assertEquals(atFloor.requiredLongitudinalArea, floored.requiredLongitudinalArea, 1e-9)
        assertEquals(atFloor.longitudinalArea, floored.longitudinalArea, 1e-9)
    }

    @Test fun noAxialKeepsTheFlatFactors() {
        val r = engine.designPileReinforcement(input, 0.0, 300.0)
        assertEquals(1.0, r.gammaBrace, 1e-12)
        assertNull(r.steelDemandIncreasePct)
        assertEquals(1911.34, r.requiredLongitudinalArea, 0.5)
    }

    @Test fun largeEccentricityKeepsTheFlatFactors() {
        // e = 600 mm, e/t = 1.2: the brace bottoms out at 1.0 and the old flat numbers stand.
        val r = engine.designPileReinforcement(input, 500.0, 300.0)
        assertEquals(1.0, r.gammaBrace, 1e-12)
        assertNull(r.steelDemandIncreasePct)
        assertEquals(1911.34, r.requiredLongitudinalArea, 0.5)
    }
}
