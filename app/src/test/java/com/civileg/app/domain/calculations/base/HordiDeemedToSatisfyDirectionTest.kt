package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * fy other than 420 MPa: ECP 203-2025 Eq. 4-81 (printed p.4-65 note ب) divides the Table 4-10 values
 * by (0.40 + fy/700), and ACI 318M-14 / SBC 304-CR-2018 9.3.1.1.1 multiply the minimum depth h by it,
 * so in both codes the allowed span/depth is divided by the factor. Hand cases (simply supported,
 * ordinary loading):
 *  fy 500: factor 1.1143. ECP limit 20 / 1.1143 = 17.95; ACI/SBC limit 16 / 1.1143 = 14.36.
 *  fy 360: factor 0.9143. ECP limit 20 / 0.9143 = 21.87; ACI/SBC limit 16 / 0.9143 = 17.50.
 *
 * The ACI and SBC calls run on a joist that fails 9.8.1.4 (clear spacing 800 mm), because that is the only state
 * in which the table applies to this member: 9.8.1.8 sends it to slabs and beams and the table is right there. The
 * ECP call is the Table 4-10 ribbed-slab row, which ECP prints for a ribbed member and which therefore needs no
 * route.
 */
class HordiDeemedToSatisfyDirectionTest {
    private val ss = SlabSupportCondition.SIMPLY_SUPPORTED
    private val ok = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    private val routedRib = 150.0
    private val routedClear = 800.0

    @Test
    fun `fy 500 ratio 16_7 passes ECP but fails ACI and SBC`() {
        assertTrue(HordiDeemedToSatisfy.ecp(5000.0, 300.0, 500.0, ss, ok).safe)
        assertFalse(HordiDeemedToSatisfy.aci(5000.0, 300.0, 500.0, ss, ok, routedRib, routedClear).safe)
        assertFalse(HordiDeemedToSatisfy.sbc(5000.0, 300.0, 500.0, ss, ok, routedRib, routedClear).safe)
    }

    @Test
    fun `fy 360 ratio 17 passes ACI and SBC`() {
        assertTrue(HordiDeemedToSatisfy.aci(5100.0, 300.0, 360.0, ss, ok, routedRib, routedClear).safe)
        assertTrue(HordiDeemedToSatisfy.sbc(5100.0, 300.0, 360.0, ss, ok, routedRib, routedClear).safe)
    }
}
