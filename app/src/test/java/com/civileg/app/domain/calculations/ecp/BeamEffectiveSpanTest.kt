package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203/2025 §6-2-1-1-1, printed 6-2, read from the scan on 2026-12-17:
 * «يؤخذ البحر الفعال ... مساوياً للبحر الخالص بين الركائز، مضافاً إليه سمك البلاطة أو 1,05 البحر الخالص أيهما
 * أكبر على ألا يزيد عن المسافة بين محاور الركائز.»
 *
 * Clear span plus the depth, or 1.05 times the clear span, WHICHEVER IS GREATER, capped at centre-to-centre.
 * The test that matters is the first one: the least-of-the-two reading would return 5.25 m where the code
 * requires 5.5 m, and every moment downstream would be 8% low on the unconservative side.
 */
class BeamEffectiveSpanTest {

    @Test
    fun `the depth limb governs when clear plus depth is the greater`() {
        // 5.0 m clear, 500 mm deep: 5.0 + 0.5 = 5.50 against 1.05 x 5.0 = 5.25, so 5.50 governs.
        assertEquals(5.50, ECPEffectiveSpan.of(5.0, 500.0), 1e-9)
    }

    @Test
    fun `the 1_05 limb governs on a shallow span`() {
        // 5.0 m clear, 200 mm deep: 5.20 against 5.25, so 5.25 governs.
        assertEquals(5.25, ECPEffectiveSpan.of(5.0, 200.0), 1e-9)
    }

    @Test
    fun `it is not the lesser of the two`() {
        // The reading this replaces took the minimum: 5.25 here. The print says أكبر, the greater.
        val got = ECPEffectiveSpan.of(5.0, 500.0)
        assertEquals("the greater limb governs, not the lesser", 5.50, got, 1e-9)
        assertEquals("and it is never shorter than the clear span", true, got > 5.0)
    }

    @Test
    fun `the centre to centre cap applies only when a bearing width is given`() {
        // 300 mm bearings: centre-to-centre = 5.30 m, which caps the 5.50 m the limbs produce.
        assertEquals(5.30, ECPEffectiveSpan.of(5.0, 500.0, supportWidthMm = 300.0), 1e-9)
        // No bearing width: the cap cannot be formed, so the limb value stands rather than being pretended away.
        assertEquals(5.50, ECPEffectiveSpan.of(5.0, 500.0, supportWidthMm = null), 1e-9)
    }
}
