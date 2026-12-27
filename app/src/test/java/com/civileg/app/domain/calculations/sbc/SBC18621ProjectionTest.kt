// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.6.2.1(c): the beam width projecting beyond the supporting column on each side, (bw - c2)/2,
 * not more than min(c2, 0.75 c1).
 *
 * The case this test exists for is the missing one: taking a missing column as the beam width made the
 * projection (bw - bw)/2 = 0 against a positive limit, so every beam passed by construction. Not run is now
 * reported as not run, and it contributes no pass.
 */
class SBC18621ProjectionTest {

    private val engine = SBCAdvancedBeam()

    /** bw 300, c1 600, c2 500: projection 0, limit min(500, 450) = 450, satisfied. */
    @Test
    fun aNarrowBeamInsideTheColumnIsSatisfied() {
        val notes = engine.checkSpecialMomentFrameDimensions(300.0, 400.0, 6000.0, 600.0, 500.0).second
        assertTrue(notes.any { it.contains("18.6.2.1(c)") && it.contains("satisfied") })
    }

    /** bw 1000, c2 300: projection (1000 - 300)/2 = 350 against min(300, 450) = 300. Strictly over, so a failure. */
    @Test
    fun aBeamWiderThanTheColumnFails() {
        val r = engine.checkSpecialMomentFrameDimensions(1000.0, 400.0, 6000.0, 600.0, 300.0)
        assertTrue(r.first.any { it.contains("18.6.2.1(c)") })
    }

    /** Equality is a pass: projection 300 against a limit of 300, which the clause states as "not more than". */
    @Test
    fun aProjectionEqualToTheLimitIsSatisfied() {
        // bw 900, c2 300 gives (900 - 300)/2 = 300; min(300, 0.75 x 600) = 300.
        val notes = engine.checkSpecialMomentFrameDimensions(900.0, 400.0, 6000.0, 600.0, 300.0).second
        assertTrue(notes.any { it.contains("18.6.2.1(c)") && it.contains("satisfied") })
    }

    /** Neither dimension entered: not run, and no satisfied line for either limit. */
    @Test
    fun missingColumnDimensionsAreNotRunRatherThanAPass() {
        val r = engine.checkSpecialMomentFrameDimensions(300.0, 400.0, 6000.0, null, null)
        assertTrue("the note must say the check did not run", r.second.any { it.contains("not run") })
        // (a) takes no column dimension and runs here, so it may report satisfied. The claim is that (c) cannot.
        assertFalse(
            "(c) may not report satisfied without the column",
            r.second.any { it.contains("18.6.2.1(c)") && it.contains("satisfied") }
        )
        assertTrue("and it must not warn either, because nothing was assessed", r.first.isEmpty())
    }

    /** One dimension entered is still not enough for either limit. */
    @Test
    fun oneMissingDimensionIsAlsoNotRun() {
        val r = engine.checkSpecialMomentFrameDimensions(300.0, 400.0, 6000.0, 600.0, null)
        assertTrue(r.second.any { it.contains("not run") })
        assertFalse(
            "(c) may not report satisfied with one dimension missing",
            r.second.any { it.contains("18.6.2.1(c)") && it.contains("satisfied") }
        )
    }
}
