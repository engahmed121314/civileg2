// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fy waiver on the beam span/depth tables, on both sides of 420, in both codes.
 *
 * The two engines write the same rule with a different quantity on top:
 *   ECP 203-2025 Table 4-10 note b, Eq 4-81: allowed Ln/t = row / (0.40 + fy/700)
 *   SBC 304-CR-18 9.3.1.1.1:                  allowed l/h  = row / (0.40 + fy/700)
 * At fy 420 the factor is 1.0 exactly, so a case at 420 cannot tell the divide from the reciprocal
 * multiply: the wrong form passes there and only separates away from 420. Each case below therefore
 * sits on both sides of 420, and the expected values are the engine's own expression evaluated by
 * hand at that grade, not a recorded run.
 *
 * Simply supported rows: ECP 12, SBC 16.
 *   fy 350: factor 0.900000 -> limit 13.333333 (ECP) / 17.777778 (SBC), LOOSER than at 420
 *   fy 420: factor 1.000000 -> limit 12.000000 (ECP) / 16.000000 (SBC)
 *   fy 500: factor 1.114286 -> limit 10.769231 (ECP) / 14.358974 (SBC), STRICTER than at 420
 *
 * The reciprocal multiply would move both the other way: at fy 500 it would report a limit of
 * 13.371 (ECP) / 17.829 (SBC), wider than at 420 instead of narrower, and a beam at the depth these
 * cases use would pass on the loosened limit. SBCBeam.kt records that this codebase already paid for
 * that once, in a comment on the same expression: the previous code multiplied it, which loosened
 * the limit, and it was found by hand rather than by a test.
 */
class BeamDeflectionFyWaiverTest {

    // ── ECP: allowed Ln/t = 12 / (0.40 + fy/700) ─────────────────────────
    /** span 5.75 m, total depth 500 mm, so Ln/t is 5750/500 = 11.5 at every grade below. */
    private fun ecp(fy: Double) =
        ECPBeam().checkDeflection(5.75, 500.0, 0.01, SupportCondition.SIMPLY_SUPPORTED, fy)

    @Test
    fun `ECP allowed Ln over t moves the way Eq 4-81 states on both sides of 420`() {
        val at350 = ecp(350.0)
        val at420 = ecp(420.0)
        val at500 = ecp(500.0)

        // ratio = 11.5 / (12 / (0.40 + fy/700))
        assertEquals(11.5 / (12.0 / (0.40 + 350.0 / 700.0)), at350.ratio, 1e-9)  // 0.862500, limit 13.333333
        assertEquals(11.5 / 12.0, at420.ratio, 1e-9)                             // 0.958333, limit 12.000000
        assertEquals(11.5 / (12.0 / (0.40 + 500.0 / 700.0)), at500.ratio, 1e-9)  // 1.067857, limit 10.769231

        assertTrue("below 420 the table allows a larger Ln/t", at350.ratio < at420.ratio)
        assertTrue("above 420 the table allows a smaller Ln/t", at500.ratio > at420.ratio)

        assertTrue("Ln/t 11.5 is inside the 13.333 limit at fy 350", at350.isSafe)
        assertTrue("Ln/t 11.5 is inside the 12.000 limit at fy 420", at420.isSafe)
        assertFalse("Ln/t 11.5 is outside the 10.769 limit at fy 500", at500.isSafe)
    }

    // ── SBC: allowed l/h = 16 / (0.40 + fy/700) ──────────────────────────
    /** span 6.0 m, total depth 400 mm, so l/h is 6000/400 = 15.0 at every grade below. */
    private fun sbc(fy: Double) =
        SBCBeam().checkDeflection(6.0, 400.0, 0.01, SupportCondition.SIMPLY_SUPPORTED, fy)

    @Test
    fun `SBC allowed l over h moves the way 9_3_1_1_1 states on both sides of 420`() {
        val at350 = sbc(350.0)
        val at420 = sbc(420.0)
        val at500 = sbc(500.0)

        // ratio = 15.0 / (16 / (0.40 + fy/700))
        assertEquals(15.0 / (16.0 / (0.40 + 350.0 / 700.0)), at350.ratio, 1e-9)  // 0.843750, limit 17.777778
        assertEquals(15.0 / 16.0, at420.ratio, 1e-9)                             // 0.937500, limit 16.000000
        assertEquals(15.0 / (16.0 / (0.40 + 500.0 / 700.0)), at500.ratio, 1e-9)  // 1.044643, limit 14.358974

        assertTrue("below 420 the table allows a larger l/h", at350.ratio < at420.ratio)
        assertTrue("above 420 the table allows a smaller l/h", at500.ratio > at420.ratio)

        assertTrue("l/h 15.0 is inside the 17.778 limit at fy 350", at350.isSafe)
        assertTrue("l/h 15.0 is inside the 16.000 limit at fy 420", at420.isSafe)
        assertFalse("l/h 15.0 is outside the 14.359 limit at fy 500", at500.isSafe)
    }
}
