package com.civileg.app.domain.calculations

import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap engine substitutes a reaction when the equilibrium does not resolve, and every one of its four checks
 * (bearing, punching, flexure, strap shear) is measured against those reactions. The engine's own verdict has to carry
 * that, because a caller that reads `isSafe` alone - the page's "Is Safe" row does - would otherwise print a pass for a
 * geometry whose soil pressures nobody computed.
 */
class StrapFootingReactionGuardTest {

    /** p1=p2=100 kN, c-c 500 mm, 200 mm columns: footing 1 centroid c1 = 0.75 m is past the inner column at x2 = 0.60 m,
     *  so denom = x2 - c1 = -0.15 m and both reactions are substituted. */
    private fun substitutedReaction() = StrapFootingDesignEngine.design(
        StrapFootingDesignEngine.Inputs(100.0, 100.0, 500.0, 200.0, 200.0, 200.0, 200.0, 200.0, 30.0, 400.0)
    )

    /** p1=p2=100 kN, c-c 2000 mm, 300 mm columns: the equilibrium resolves and every check passes. */
    private fun resolved() = StrapFootingDesignEngine.design(
        StrapFootingDesignEngine.Inputs(100.0, 100.0, 2000.0, 300.0, 300.0, 300.0, 300.0, 200.0, 30.0, 400.0)
    )

    @Test
    fun `a substituted reaction cannot read as a pass`() {
        val r = substitutedReaction()
        assertFalse("the reaction was substituted", r.reactionsComputed)
        assertFalse("a pass is not available for a reaction nobody computed", r.isSafe)
    }

    @Test
    fun `a resolved geometry is still decided by its own checks`() {
        val r = resolved()
        assertTrue("the reaction was computed", r.reactionsComputed)
        assertTrue("every check passes, so the verdict is a pass", r.isSafe)
    }

    @Test
    fun `safety never outruns the reactions`() {
        // Sweep the geometries the engine accepts, and hold the invariant rather than a list of cases.
        for (load1 in doubleArrayOf(100.0, 400.0, 800.0)) {
            for (load2 in doubleArrayOf(100.0, 400.0, 1200.0)) {
                for (spacing in doubleArrayOf(500.0, 1200.0, 2000.0, 5000.0)) {
                    for (column in doubleArrayOf(200.0, 300.0, 400.0)) {
                        for (qAllow in doubleArrayOf(200.0, 400.0)) {
                            val r = StrapFootingDesignEngine.design(
                                StrapFootingDesignEngine.Inputs(
                                    load1, load2, spacing, column, column, column, column, qAllow, 30.0, 400.0
                                )
                            )
                            assertFalse(
                                "safe without computed reactions: loads $load1/$load2, spacing $spacing, column $column, q $qAllow",
                                r.isSafe && !r.reactionsComputed
                            )
                        }
                    }
                }
            }
        }
    }
}
