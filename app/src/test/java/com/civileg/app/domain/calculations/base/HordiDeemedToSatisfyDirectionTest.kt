// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 */
class HordiDeemedToSatisfyDirectionTest {
    private val ss = SlabSupportCondition.SIMPLY_SUPPORTED
    private val ok = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    @Test
    fun `fy 500 ratio 16_7 passes ECP but fails ACI and SBC`() {
        assertTrue(HordiDeemedToSatisfy.ecp(5000.0, 300.0, 500.0, ss, ok).safe)
        assertFalse(HordiDeemedToSatisfy.aci(5000.0, 300.0, 500.0, ss, ok).safe)
        assertFalse(HordiDeemedToSatisfy.sbc(5000.0, 300.0, 500.0, ss, ok).safe)
    }

    @Test
    fun `fy 360 ratio 17 passes ACI and SBC`() {
        assertTrue(HordiDeemedToSatisfy.aci(5100.0, 300.0, 360.0, ss, ok).safe)
        assertTrue(HordiDeemedToSatisfy.sbc(5100.0, 300.0, 360.0, ss, ok).safe)
    }
}
