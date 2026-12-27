// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.SlendernessClassifier
import org.junit.Assert.*
import org.junit.Test

/**
 * ECP 203 6-4-4 and Table 6-7: each section type is compared on its own definition, lambda_t = He/t against 15
 * (rectangular) and lambda_D = He/D against 12 (circular), braced, with no conversion between the definitions.
 *
 * These assertions used to be read off ECPColumn.checkSlenderness, a method no production path called: the live
 * slenderness on both the columns page and the frames page is SlendernessClassifier, which holds the same definitions
 * for both axes and adds the Table 6-8 ceiling and the small-axial exemption. The method was deleted with the note rules
 * that existed only to localize its two sentences, and the definitions are pinned here on the live path instead.
 *
 * Worked circular column D = 500, He = 6100 mm: lambda_D = 6100 / 500 = 12.2 > 12, so slender.
 */
class EcpSlendernessDefinitionTest {

    @Test
    fun `a circular column just above the Table 6-7 limit is slender`() {
        val r = SlendernessClassifier.classifyStandalone(hoMm = 6100.0, heMm = 6100.0, tMm = 500.0, braced = true, circular = true)
        assertTrue("the check must be assessed: ${r.reason}", r.assessed)
        assertEquals(12.2, r.lambda, 1e-9)
        assertEquals(12.0, r.shortLimit, 1e-9)
        assertTrue("lambda_D 12.2 is above the circular limit of 12", r.lambda > r.shortLimit)
    }

    @Test
    fun `a rectangular column is compared on its smaller side against 15`() {
        // 300 x 400, He 4500: 4500 / 300 = 15.0, at the limit, so short.
        val a = SlendernessClassifier.classifyStandalone(hoMm = 4500.0, heMm = 4500.0, tMm = 300.0, braced = true)
        assertEquals(15.0, a.lambda, 1e-9)
        assertTrue("lambda 15.0 is at the limit, not above it", a.lambda <= a.shortLimit)
        // He 4800: 16.0 > 15, so slender.
        val b = SlendernessClassifier.classifyStandalone(hoMm = 4800.0, heMm = 4800.0, tMm = 300.0, braced = true)
        assertEquals(16.0, b.lambda, 1e-9)
        assertTrue("lambda 16.0 is above the limit of 15", b.lambda > b.shortLimit)
    }

    @Test
    fun `Table 6-7 unbraced limits`() {
        assertEquals(10.0, EcpColumnRules.shortLimitLambdaT(false), 1e-9)
        assertEquals(8.0, EcpColumnRules.shortLimitLambdaD(false), 1e-9)
        assertEquals(30.0, EcpColumnRules.maxLambdaT(true), 1e-9)
        assertEquals(25.0, EcpColumnRules.maxLambdaD(true), 1e-9)
    }

    @Test
    fun `effective length Eq 6-33 and 6-34`() {
        // Braced, H0 3000, a1 = a2 = 1: 0.70 + 0.10 = 0.80 -> 2400; 0.85 + 0.05 = 0.90 -> 2700; smaller 2400.
        assertEquals(2400.0, EcpColumnRules.effectiveLengthBraced(3000.0, 1.0, 1.0), 1e-9)
        // Unbraced, a1 = a2 = 2: 1.0 + 0.60 = 1.60 -> 4800; 2.0 + 0.60 = 2.60 -> 7800; smaller 4800.
        assertEquals(4800.0, EcpColumnRules.effectiveLengthUnbraced(3000.0, 2.0, 2.0), 1e-9)
    }
}
