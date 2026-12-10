package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PILE_LATERAL_GEC9_METHOD_LIMITS
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PILE-LAT-1: the lateral row is FHWA GEC-9 section 6.5 limit equilibrium, and the page has to carry the
 * conditions the source writes it under plus the one place this page goes past the source.
 *
 * The six things the line must say, and why each one is there:
 *  - free head: the source's equations are the free-head case. This app applies them to every pile
 *    whatever the cap does, so the free head is the app's choice, not the source's recommendation.
 *  - rotating about a point below the tip: the mechanism is a short, stiff element that rotates rather
 *    than bends. The source's own examples for it are sign posts and noise walls.
 *  - soil fully mobilised: Eq 6-8, 6-9, 6-16 and 6-17 are written for the load that mobilises the soil on
 *    opposite sides of the element. A capacity in that form evaluated at the applied load is not the
 *    method's own use of itself; it is this app's extrapolation, and the line has to say so in that word.
 *  - one uniform soil and one element diameter: the equations take a single su (clay) or a single
 *    gamma', phi' (sand) and a single Bb for the whole embedded length. A layered profile or a stepped
 *    element is outside them.
 *  - no numeric slenderness limit in the source: 6.5 says the method suits short, stiff elements and gives
 *    no number to compare L/B with. So no L/B is checked anywhere in this app. For the default element
 *    Bb = 600 mm = 0.6 m over L = 15 m, L/B = 15 / 0.6 = 25.0, and there is nothing in the source that
 *    says 25.0 passes or fails; printing that ratio next to a limit would invent the limit.
 *  - not calibrated to LRFD: the source says so of this method, and the line repeats it.
 *
 * This patch changes no computed value on any engine: no lateral expression, no unit, no factor of safety
 * and no input is touched, so every Hu, Ha and M_max is the number it was before. The only new output is
 * the sentence in the warnings, which is why the tests here pin the sentence and not a figure.
 *
 * Harness-verified: the default PileInput (clay, D = 600 mm, L = 15 m, lateral 100 kN over 4 piles)
 * computes a lateral row on all three engines and carries the line in the warnings; sand (phi = 30)
 * carries it too; a rock socket computes no lateral row and does not carry it.
 */
class PileLateralMethodLimitsTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test
    fun everyEnginePrintsTheLineWhenTheLateralRowIsComputed() {
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0,
                maxAggregateMm = 20.0
            ))
            assertTrue(r.lateralCapacity > 0.0)
            assertTrue(r.warnings.contains(PILE_LATERAL_GEC9_METHOD_LIMITS))
        }
    }

    @Test
    fun theLineIsPrintedForSandAsWellAsClay() {
        for (e in engines) {
            val clay = e.designPile(PileInput(axialLoad = 600.0, soilType = SoilType.CLAY, cu = 50.0,
                maxAggregateMm = 20.0
            ))
            val sand = e.designPile(PileInput(axialLoad = 600.0, soilType = SoilType.SAND, phi = 30.0,
                maxAggregateMm = 20.0
            ))
            assertTrue(clay.warnings.contains(PILE_LATERAL_GEC9_METHOD_LIMITS))
            assertTrue(sand.warnings.contains(PILE_LATERAL_GEC9_METHOD_LIMITS))
        }
    }

    @Test
    fun rockSocketHasNoLateralRowAndNoLine() {
        for (e in engines) {
            val r = e.designPile(PileInput(axialLoad = 600.0, soilType = SoilType.ROCK, cu = 500.0,
                maxAggregateMm = 20.0
            ))
            assertEquals(0.0, r.lateralCapacity, 0.0)
            assertFalse(r.warnings.contains(PILE_LATERAL_GEC9_METHOD_LIMITS))
        }
    }

    @Test
    fun theLineStatesEveryConditionAndTheExtrapolation() {
        val line = PILE_LATERAL_GEC9_METHOD_LIMITS
        val required = listOf(
            "free head",
            "rotating about a point below the tip",
            "fully mobilised",
            "one uniform soil",
            "one element diameter",
            "no numeric slenderness limit",
            "this app's extrapolation",
            "not calibrated to LRFD"
        )
        for (phrase in required) assertTrue("missing: $phrase", line.contains(phrase))
        // and it must not present the method as anything more than the source does
        for (banned in listOf("validated", "applicable", "verified")) {
            assertFalse("must not say: $banned", line.contains(banned))
        }
    }
}
