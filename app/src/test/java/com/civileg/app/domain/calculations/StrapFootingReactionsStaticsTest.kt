package com.civileg.app.domain.calculations

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The strap reactions come from equilibrium, never from a factor or a floor.
 * Columns 400x400, so x1 = 0.20 m and the outer footing is 1.50 m long (centroid c1 = 0.75 m).
 * Moments about the inner column: R1 * (x2 - c1) = P1 * c-c, then R2 = P1 + P2 - R1.
 *
 * Case A, c-c 0.60 m, P1 = 100, P2 = 1200 kN: x2 = 0.80, x2 - c1 = 0.05.
 *   R1 = 100 * 0.60 / 0.05 = 1200 kN, R2 = 1300 - 1200 = 100 kN.
 *   (Before: the small-spacing branch printed R1 = 3 * P1 = 300 kN and R2 = 1000 kN, which does not balance moments.)
 */
class StrapFootingReactionsStaticsTest {
    private fun inputs(p1: Double, p2: Double, ccMm: Double) =
        StrapFootingDesignEngine.Inputs(p1, p2, ccMm, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 420.0)

    @Test fun smallSpacingSolvesStatics() {
        val r = StrapFootingDesignEngine.design(inputs(100.0, 1200.0, 600.0))
        assertEquals(1200.0, r.reactions.first, 0.01)
        assertEquals(100.0, r.reactions.second, 0.01)
        // The printed step shows the same numbers the design used.
        assertTrue(r.calculationSteps.any { it.startsWith("R1 = ") && it.endsWith("= 1200.0 kN") })
        assertTrue(r.calculationSteps.any { it.startsWith("R2 = ") && it.endsWith("= 100.0 kN") })
    }

    @Test fun resultSaysTheStrapWeightIsNotIncluded() {
        val r = StrapFootingDesignEngine.design(inputs(800.0, 1200.0, 5000.0))
        assertTrue(r.calculationSteps.any { it == "R1 and R2 do not include the self-weight of the strap beam." })
    }

    @Test fun momentsBalanceAboutInnerColumn() {
        val r = StrapFootingDesignEngine.design(inputs(800.0, 1200.0, 5000.0))
        // R1 acts 4.45 m from the inner column, P1 acts 5.00 m from it.
        assertEquals(800.0 * 5.0, r.reactions.first * 4.45, 0.01)
        assertEquals(2000.0, r.reactions.first + r.reactions.second, 1e-9)
    }

    @Test fun upliftRefusesAndNamesTheInput() {
        // c-c 0.60 m with P1 = 800: R1 = 9600 kN, more than P1 + P2, so R2 < 0.
        try {
            StrapFootingDesignEngine.design(inputs(800.0, 1200.0, 600.0))
            fail("must refuse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("uplift"))
            assertTrue(e.message!!.contains("distanceBetweenColumns"))
        }
    }

    @Test fun noEquilibriumRefusesAndNamesTheInput() {
        // c-c 0.50 m: x2 - c1 = 0.70 - 0.75 < 0, no solution.
        try {
            StrapFootingDesignEngine.design(inputs(100.0, 1200.0, 500.0))
            fail("must refuse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("column1Depth"))
        }
    }

    @Test fun nonFiniteLoadRefusesInsteadOfSubstituting() {
        try {
            StrapFootingDesignEngine.design(inputs(Double.NaN, 1200.0, 5000.0))
            fail("must refuse")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("column1Load"))
        }
    }
}
