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
}
