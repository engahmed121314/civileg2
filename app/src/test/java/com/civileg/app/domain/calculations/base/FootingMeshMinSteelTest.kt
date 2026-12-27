// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing's bottom-mesh minimum steel, which the sheet prints as "provided against required".
 *
 * The footing sheet is drawn from a result even when the page has no solved inputs, so fy and fcu arrive as 0.0. The
 * old code turned that into a number: SBC evaluated at an invented 420 MPa and printed a required area of 0.0018 x
 * thickness, and ECP divided by fy and printed an infinite one. Neither is a number the design produced.
 */
class FootingMeshMinSteelTest {

    @Test
    fun `no steel strength on the sheet means the check does not evaluate`() {
        val sbc = FootingMeshMinSteel.sbc(fyMpa = 0.0, thicknessMm = 300.0)
        assertTrue("SBC must not evaluate without fy: $sbc", sbc is FootingMeshMinSteel.Result.NotEvaluated)
        assertEquals("the steel strength fy", (sbc as FootingMeshMinSteel.Result.NotEvaluated).missing)

        val ecp = FootingMeshMinSteel.ecp(fcuMpa = 0.0, fyMpa = 0.0, effectiveDepthMm = 253.0)
        assertTrue("ECP must not evaluate without fy and fcu: $ecp", ecp is FootingMeshMinSteel.Result.NotEvaluated)
        assertEquals(
            "the steel strength fy and the concrete strength fcu",
            (ecp as FootingMeshMinSteel.Result.NotEvaluated).missing
        )
    }

    @Test
    fun `a concrete strength without a steel strength still does not evaluate`() {
        val ecp = FootingMeshMinSteel.ecp(fcuMpa = 30.0, fyMpa = 0.0, effectiveDepthMm = 253.0)
        assertTrue("ECP must not evaluate without fy: $ecp", ecp is FootingMeshMinSteel.Result.NotEvaluated)
        assertEquals("the steel strength fy", (ecp as FootingMeshMinSteel.Result.NotEvaluated).missing)
    }

    @Test
    fun `the ordinary numbers still print when the strengths are on the sheet`() {
        // SBC 304-CR-2018 Table 8.6.1.1 at 420 MPa: 0.0018 x 300 mm = 0.54 mm2/mm = 540 mm2/m. This is the number the
        // old 420 fallback produced, and it must be the number a real 420 MPa design still produces.
        val sbc420 = FootingMeshMinSteel.sbc(fyMpa = 420.0, thicknessMm = 300.0) as FootingMeshMinSteel.Result.Evaluated
        assertEquals(0.0018, sbc420.ratio, 1e-12)
        assertEquals(540.0, sbc420.requiredMm2PerM, 1e-9)

        // Below 420 MPa the table sets 0.0020: 600 mm2/m on the same footing.
        val sbc240 = FootingMeshMinSteel.sbc(fyMpa = 240.0, thicknessMm = 300.0) as FootingMeshMinSteel.Result.Evaluated
        assertEquals(0.0020, sbc240.ratio, 1e-12)
        assertEquals(600.0, sbc240.requiredMm2PerM, 1e-9)

        // ECP 203-2025 Eq 4-9 at fcu 30 and fy 400: 0.225 x sqrt(30) / 400 = 0.0030810..., above 1.1/400 = 0.00275 and
        // above 0.0015, so it governs; times 1000 x 500 mm of effective depth.
        val ecp = FootingMeshMinSteel.ecp(fcuMpa = 30.0, fyMpa = 400.0, effectiveDepthMm = 500.0) as FootingMeshMinSteel.Result.Evaluated
        assertEquals(0.225 * Math.sqrt(30.0) / 400.0, ecp.ratio, 1e-12)
        assertEquals(ecp.ratio * 1000.0 * 500.0, ecp.requiredMm2PerM, 1e-9)
        assertTrue("the ECP floor never goes below 0.0015", ecp.ratio >= 0.0015)
    }

    @Test
    fun `a high steel strength follows the table, not a floor`() {
        // 500 MPa: 0.0018 x 420 / 500 = 0.001512, above 0.0014, so 0.001512 governs on a 300 mm footing.
        val sbc500 = FootingMeshMinSteel.sbc(fyMpa = 500.0, thicknessMm = 300.0) as FootingMeshMinSteel.Result.Evaluated
        assertEquals(0.0018 * 420.0 / 500.0, sbc500.ratio, 1e-12)
        assertEquals(0.001512 * 300.0 * 1000.0, sbc500.requiredMm2PerM, 1e-9)
    }
}
