// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Table 4-10 beams row (12 / 14 / 16 / 5) with note b of Table 4-10 (printed p.4-65):
 * for fy other than 420 the tabulated values are divided by 0.40 + fy/700 (Eq 4-81).
 *
 * span 6 m, total depth 500 mm, simply supported: actual Ln/t = 12, basic limit 12.
 *   fy=420: factor 1.0       -> limit 12.0      -> ratio 1.0000
 *   fy=360: factor 0.91429   -> limit 13.125    -> ratio 0.91429
 *   fy=240: factor 0.74286   -> limit 16.154    -> ratio 0.74286
 * Before: the engine used the BS style 20 x (0.55 + 477/(fy rho%)) = 37.5 at fy 360, ratio 0.32.
 */
class ECPBeamDeflectionFyTest {

    private val beam = ECPBeam()

    private fun check(span: Double, depth: Double, fy: Double, sc: SupportCondition = SupportCondition.SIMPLY_SUPPORTED) =
        beam.checkDeflection(span, depth, 0.01, sc, fy)

    @Test fun `fy 420 uses the tabulated 12`() {
        assertEquals(1.0, check(6.0, 500.0, 420.0).ratio, 1e-9)
        assertTrue(check(6.0, 500.0, 420.0).isSafe)
    }

    @Test fun `fy 360 is divided by Eq 4-81`() {
        assertEquals(0.91429, check(6.0, 500.0, 360.0).ratio, 1e-4)
    }

    @Test fun `fy 240 allows a larger ratio`() {
        assertEquals(0.74286, check(6.0, 500.0, 240.0).ratio, 1e-4)
    }

    @Test fun `continuous and cantilever rows`() {
        // joists row as printed: one side continuous 14, both sides continuous 16, cantilever 5 (fy 420)
        assertEquals(1.0, check(5.6, 400.0, 420.0, SupportCondition.ONE_END_CONTINUOUS).ratio, 1e-9)
        assertEquals(1.0, check(6.0, 375.0, 420.0, SupportCondition.CONTINUOUS).ratio, 1e-9)
        assertEquals(1.0, check(1.8, 360.0, 420.0, SupportCondition.CANTILEVER).ratio, 1e-9)
    }

    @Test fun `span above 6 m is outside Table 4-10`() {
        assertFalse(check(6.5, 1000.0, 420.0).isSafe)
    }

    @Test fun `total deflection limit is L over 250`() {
        // This was "incremental deflection limit is L over 480", 12.5 mm at 6 m: it pinned Eq 4-78, which is item ج,
        // the increment after finishes, under the name of the member's own limit. The member's total limit is Eq 4-74,
        // L/250, so 6000/250 = 24 mm. The accessor cannot express a cantilever's L/450 (Eq 4-75) - see the note on it.
        assertEquals(24.0, beam.getDeflectionLimit(6.0), 1e-9)
    }
}
