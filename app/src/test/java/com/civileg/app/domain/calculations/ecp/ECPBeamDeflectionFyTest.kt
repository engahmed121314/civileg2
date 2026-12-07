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

    @Test fun `incremental deflection limit follows the element sensitivity the project states`() {
        // 4-3-1-2-2 item (c) as printed on 4-63/4-64: L/480 (Eq. 4-78) for elements affected by deflection,
        // L/240 (Eq. 4-79) for those that are not. 6.0 m: 12.5 mm and 25.0 mm.
        assertEquals(12.5, ECPBeam(finishesDeflectionSensitiveElements = true).getDeflectionLimit(6.0), 1e-9)
        assertEquals(25.0, ECPBeam(finishesDeflectionSensitiveElements = false).getDeflectionLimit(6.0), 1e-9)
        // The former limit was L/480 for every beam, which is the stricter branch printed as the project's own
        // limit. Without an answer the engine now refuses instead of choosing that branch.
        val refused = runCatching { ECPBeam().getDeflectionLimit(6.0) }
        assertTrue(refused.isFailure)
        assertTrue(refused.exceptionOrNull()!!.message!!.contains("Eq. 4-78"))
        assertTrue(refused.exceptionOrNull()!!.message!!.contains("Eq. 4-79"))
    }
}
