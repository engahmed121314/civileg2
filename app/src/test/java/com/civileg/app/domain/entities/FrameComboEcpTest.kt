// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D finding #18: ECP frame defaults had "1.4DL+1.0LL+1.4WL", which matches no
 * ECP 203-2025 combination, and lacked the uplift combo.
 * Source: ECP 203-2025 ch.3, Eq[3-4] U=0.8(1.4D+1.6L+1.6W) and Eq[3-8] U=0.9D+1.3W
 * (printed p.3-3).
 */
class FrameComboEcpTest {
    @Test fun ecpWindComboMatchesEq34() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP)
        val wind = combos.first { it.wlFactor > 0 && it.dlFactor > 1.0 }
        assertEquals(1.12, wind.dlFactor, 1e-9)
        assertEquals(1.28, wind.llFactor, 1e-9)
        assertEquals(1.28, wind.wlFactor, 1e-9)
    }
    @Test fun ecpUpliftComboExists() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP)
        assertTrue(combos.any { it.dlFactor == 0.9 && it.wlFactor == 1.3 })
    }
    @Test fun gravityComboUnchanged() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP)
        assertTrue(combos.any { it.dlFactor == 1.4 && it.llFactor == 1.6 && it.wlFactor == 0.0 })
    }
}
