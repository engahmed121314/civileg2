package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.SupportCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page's deflection row is an exemption, not a deflection, and the ratio is pinned by hand.
 *
 * ECPBeam.checkDeflection does not compute a deflection. It checks the span-to-depth exemption of Table 4-10: the
 * basic ratio 12 for a simply supported member, divided by Eq 4-81's factor 0.40 + fy/700, against Ln/t. Both
 * millimetre fields are zero by design, and the page used to print them as "0.00 mm vs 0.00 mm PASS" - a check that
 * cannot fail and cannot be argued with either.
 *
 * Hand numbers, span 6.0 m, total depth 500 mm, fy 360, simply supported:
 *   factor      = 0.40 + 360/700            = 0.9142857
 *   limit Ln/t  = 12 / 0.9142857            = 13.125
 *   actual Ln/t = 6000 / 500                = 12.0
 *   ratio       = 12.0 / 13.125             = 0.9142857  -> within the limit
 * Nothing here is read off the engine.
 */
class EcpBeamDeflectionExemptionTest {

    private fun check(span: Double, totalDepth: Double) = ECPBeam().checkDeflection(
        span = span,
        totalDepth = totalDepth,
        reinforcementRatio = 0.01,
        supportCondition = SupportCondition.SIMPLY_SUPPORTED,
        fy = 360.0
    )

    @Test
    fun `a six metre span is exempt on a ratio of 12 against 13_125`() {
        val r = check(span = 6.0, totalDepth = 500.0)
        assertEquals("Ln/t against the Table 4-10 limit", 0.9142857, r.ratio, 1e-6)
        assertTrue("a ratio below 1 is within the exemption", r.isSafe)
    }

    @Test
    fun `no deflection is computed, so both millimetre fields are zero`() {
        val r = check(span = 6.0, totalDepth = 500.0)
        assertEquals(0.0, r.calculatedDeflection, 0.0)
        assertEquals(0.0, r.allowableDeflection, 0.0)
    }

    @Test
    fun `the message is the comparison the row now prints`() {
        val message = check(span = 6.0, totalDepth = 500.0).message
        assertTrue("it must read as an exemption: $message", message.contains("Table 4-10 exemption"))
        assertTrue("it must name the ratio it measured: $message", message.contains("12.0"))
        assertTrue("it must name the limit it compared against: $message", message.contains("13.1"))
        assertTrue("it must name Eq 4-81's factor: $message", message.contains("0.914"))
    }

    @Test
    fun `a shallower member is outside the exemption`() {
        // 6000 / 400 = 15.0 against the same 13.125 limit: ratio 1.142857.
        val r = check(span = 6.0, totalDepth = 400.0)
        assertEquals(1.1428571, r.ratio, 1e-6)
        assertFalse("a ratio above 1 is outside the exemption", r.isSafe)
    }
}
