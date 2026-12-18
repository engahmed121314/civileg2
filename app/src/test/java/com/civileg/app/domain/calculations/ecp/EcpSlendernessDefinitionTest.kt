package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203-2025 6-4-4 (p.6-42) and Table 6-7 (p.6-43): each section type is compared on its own definition,
 * lambda_t = He/t vs 15 (rectangular), lambda_D = He/D vs 12 (circular), braced. No conversion between definitions.
 *
 * Worked circular column D = 500, He = 6100 mm:
 *   lambda_D = 6100 / 500 = 12.2 > 12 -> slender.
 *   The old ECPColumn rectangular formula gave i = 0.30 x 500 = 150, lambda_i = 40.7 (short); the old ECPAdvancedColumn
 *   circular formula gave i = 0.25 x 500 = 125, lambda_i = 48.8 <= 50 (short).
 */
class EcpSlendernessDefinitionTest {
    private val col = ECPColumn(40.0)

    @Test fun circularColumnJustAboveTable67LimitIsSlender() {
        val r = col.checkSlenderness(6100.0, 500.0, 500.0, isBraced = true, isCircular = true)
        assertEquals(12.2, r.slendernessRatio, 1e-9)
        assertEquals(12.0, r.threshold, 1e-9)
        assertFalse(r.isShortColumn)
    }

    @Test fun rectangularUsesSmallerSideAgainst15() {
        // 300 x 400, He 4500: 4500 / 300 = 15.0 -> at the limit, short. The old code divided by 0.30 x depth(400) = 120 -> 37.5.
        val a = col.checkSlenderness(4500.0, 300.0, 400.0, isBraced = true)
        assertEquals(15.0, a.slendernessRatio, 1e-9)
        assertTrue(a.isShortColumn)
        // He 4800: 16.0 > 15 -> slender (the old code gave 40.0 < 50 and called it short).
        val b = col.checkSlenderness(4800.0, 300.0, 400.0, isBraced = true)
        assertEquals(16.0, b.slendernessRatio, 1e-9)
        assertFalse(b.isShortColumn)
    }

    @Test fun table67UnbracedLimits() {
        assertEquals(10.0, EcpColumnRules.shortLimitLambdaT(false), 1e-9)
        assertEquals(8.0, EcpColumnRules.shortLimitLambdaD(false), 1e-9)
        assertEquals(30.0, EcpColumnRules.maxLambdaT(true), 1e-9)
        assertEquals(25.0, EcpColumnRules.maxLambdaD(true), 1e-9)
    }

    @Test fun effectiveLengthEq633And634() {
        // Braced, H0 3000, a1 = a2 = 1: 0.70 + 0.10 = 0.80 -> 2400; 0.85 + 0.05 = 0.90 -> 2700; smaller 2400 (<= H0).
        assertEquals(2400.0, EcpColumnRules.effectiveLengthBraced(3000.0, 1.0, 1.0), 1e-9)
        // Unbraced, a1 = a2 = 2: 1.0 + 0.60 = 1.60 -> 4800; 2.0 + 0.60 = 2.60 -> 7800; smaller 4800 (>= H0).
        assertEquals(4800.0, EcpColumnRules.effectiveLengthUnbraced(3000.0, 2.0, 2.0), 1e-9)
    }
}
