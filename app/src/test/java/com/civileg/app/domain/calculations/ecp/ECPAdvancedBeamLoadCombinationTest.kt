package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The factored load the advanced ECP beam designs against, pinned to the print's own equations.
 *
 * ECP 203-2025 clause 3-2-3-1-1 item ب: Eq [3-1] is U = 1.40 D.L. + 1.60 L.L. for elements subject to
 * live loads where wind and earthquake may be neglected, and Eq [3-2], U = 1.50 (D.L. + L.L.), is permitted ONLY
 * where the live load does not exceed 75 per cent of the dead load.
 *
 * The engine applied LoadCombination.getFactorForCode's 1.50 to (D + L) on every case. That 1.50 is the ratio
 * (1.4 D + 1.6 L) / (D + L) at D = L - a service-to-factored conversion - so it agrees with Eq [3-1] at D = L and
 * falls below it as the live load grows. The negative control below is that averaged number: it is the value that
 * used to be designed against, and it is smaller than the code's on every live-heavy case.
 */
class ECPAdvancedBeamLoadCombinationTest {

    private val beam = ECPAdvancedBeam()

    @Test
    fun aLiveHeavyBeamTakesEquation31() {
        // D 10, L 30: L = 3 D, well past the 75 per cent condition, so Eq [3-1] governs.
        //   1.4 x 10 + 1.6 x 30 = 14 + 48 = 62.0 kN/m
        // The averaged factor gave 1.5 x 40 = 60.0 kN/m, which is 3.2 per cent light (60 / 62 = 0.968).
        val u = beam.factoredLoadKnPerM(10.0, 30.0, LoadCombination.DEAD_LIVE)
        assertEquals(62.0, u, 1e-9)
        assertTrue("the averaged factor is the value this replaced, and it is lighter: $u", u > 60.0)
        // At L = 6 D the gap is the 4.5 per cent the row records: 1.4 x 10 + 1.6 x 60 = 110.0 against 1.5 x 70 = 105.0.
        assertEquals(110.0, beam.factoredLoadKnPerM(10.0, 60.0, LoadCombination.DEAD_LIVE), 1e-9)
    }

    @Test
    fun aDeadHeavyBeamKeepsEquation32() {
        // D 10, L 5: L = 0.5 D, inside the print's condition, so Eq [3-2] is permitted and kept.
        //   1.5 x (10 + 5) = 22.5 kN/m - the same number this case produced before, so no dead-heavy design moves.
        assertEquals(22.5, beam.factoredLoadKnPerM(10.0, 5.0, LoadCombination.DEAD_LIVE), 1e-9)
        // The boundary is inclusive: "لا يزيد على 75%" - does not exceed 75 per cent. D 10, L 7.5:
        //   1.5 x 17.5 = 26.25 kN/m.
        assertEquals(26.25, beam.factoredLoadKnPerM(10.0, 7.5, LoadCombination.DEAD_LIVE), 1e-9)
        // One step past it, Eq [3-1] takes over: 1.4 x 10 + 1.6 x 7.6 = 14 + 12.16 = 26.16 kN/m. The step is
        // downward because Eq [3-1] is the smaller of the two wherever Eq [3-2] is permitted - the permission is
        // never the heavier number - so the branch cannot make a design heavier than the code requires.
        assertEquals(26.16, beam.factoredLoadKnPerM(10.0, 7.6, LoadCombination.DEAD_LIVE), 1e-9)
    }

    @Test
    fun theOtherCombinationsAreUntouched() {
        // Dead only keeps its 1.4 on the same (D + L) the engine always passed it, so a dead-only design does not
        // move either. This pins the existing behaviour rather than endorsing the shape of it.
        assertEquals(21.0, beam.factoredLoadKnPerM(10.0, 5.0, LoadCombination.DEAD_ONLY), 1e-9)
    }
}
