// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit-D findings #19/#20: SBC frame defaults used 0.9D+1.6W and a non-code
 * 1.2D+1.6L+0.5W; ACI defaults carried the pre-2011 1.6W wind factor.
 * Sources: SBC 304-CR-2018 Table 5.3.1 + note [1] (printed p.30); ACI 318-19 Ch.5.3
 * follows the same ACI 318-14 family format (strength-level 1.0W).
 */
class FrameComboSbcAciTest {
    @Test fun sbcDefaultGravityIs14D17L() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.SBC)
        assertEquals(1.4, combos[0].dlFactor, 1e-9)
        assertEquals(1.7, combos[0].llFactor, 1e-9)
    }
    @Test fun sbcWindFactorIs10Not16() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.SBC)
        assertFalse(combos.any { it.wlFactor == 1.6 })
        assertTrue(combos.any { it.dlFactor == 0.9 && it.wlFactor == 1.0 })
        assertTrue(combos.any { it.dlFactor == 1.2 && it.llFactor == 1.0 && it.wlFactor == 1.0 })
    }
    @Test fun sbcNonCodeComboRemoved() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.SBC)
        assertFalse(combos.any { it.dlFactor == 1.2 && it.llFactor == 1.6 && it.wlFactor == 0.5 })
    }
    @Test fun aciWindFactorIs10Not16() {
        val combos = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ACI)
        assertFalse(combos.any { it.wlFactor == 1.6 })
        assertTrue(combos.any { it.dlFactor == 0.9 && it.wlFactor == 1.0 })
    }
}
