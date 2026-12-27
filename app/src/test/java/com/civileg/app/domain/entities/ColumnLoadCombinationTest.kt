// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/** The column page forms Pu = gammaD x D + gammaL x L with the factors of the selected code. */
class ColumnLoadCombinationTest {
    private fun pu(code: DesignCode, c: LoadCombination, d: Double, l: Double): Double {
        val (gd, gl) = c.getLoadFactors(code)
        return gd * d + gl * l
    }

    @Test fun `ECP dead plus live is 1_4 D plus 1_6 L`() = assertEquals(1050.0, pu(DesignCode.ECP, LoadCombination.DEAD_LIVE, 350.0, 350.0), 1e-9)
    @Test fun `ACI dead plus live is 1_2 D plus 1_6 L`() = assertEquals(1000.0, pu(DesignCode.ACI, LoadCombination.DEAD_LIVE, 300.0, 400.0), 1e-9)   // 360 + 640
    @Test fun `SBC dead plus live is 1_4 D plus 1_7 L`() = assertEquals(1100.0, pu(DesignCode.SBC, LoadCombination.DEAD_LIVE, 300.0, 400.0), 1e-9)  // 420 + 680
    @Test fun `ECP dead only is 1_4 D and takes no live load`() {
        assertEquals(0.0, LoadCombination.DEAD_ONLY.getLoadFactors(DesignCode.ECP).second, 0.0)
        assertEquals(840.0, pu(DesignCode.ECP, LoadCombination.DEAD_ONLY, 600.0, 999.0), 1e-9)
    }

    /** The page factors moments with the same gammas: Mu = gammaD x M_D + gammaL x M_L (M_D 30, M_L 20 kN.m). */
    @Test fun `ECP moment from D 30 and L 20 is 74`() = assertEquals(74.0, pu(DesignCode.ECP, LoadCombination.DEAD_LIVE, 30.0, 20.0), 1e-9)   // 42 + 32
    @Test fun `ACI moment from D 30 and L 20 is 68`() = assertEquals(68.0, pu(DesignCode.ACI, LoadCombination.DEAD_LIVE, 30.0, 20.0), 1e-9)   // 36 + 32
    @Test fun `SBC moment from D 30 and L 20 is 76`() = assertEquals(76.0, pu(DesignCode.SBC, LoadCombination.DEAD_LIVE, 30.0, 20.0), 1e-9)   // 42 + 34
}
