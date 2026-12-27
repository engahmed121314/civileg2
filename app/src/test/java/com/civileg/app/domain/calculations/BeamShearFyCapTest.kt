// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIBeam
import com.civileg.app.domain.calculations.sbc.SBCBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shear-steel yield is capped at 420 MPa (SBC 304-CR-18 22.5.3.3 with 20.2.2.4 / Table 20.2.2.4a).
 * Hand calc, fcu 30 (f'c 24), b 300, d 450, Vu 240 kN: Vc = 0.17 sqrt(24) 300 450 = 112.43 kN, phiVc = 84.32,
 * Vs = (240 - 84.32)/0.75 = 207.57 kN. Required Av/s = Vs/(fyt d): fy 500 raw gave 922.5 mm2/m; capped at 420 gives 1098.2 mm2/m.
 */
class BeamShearFyCapTest {
    private fun aci(fy: Double) = ACIBeam().calculateShearReinforcement(30.0, fy, 300.0, 450.0, 240.0, 0.0, LoadCombination.DEAD_LIVE)
    private fun sbc(fy: Double) = SBCBeam().calculateShearReinforcement(30.0, fy, 300.0, 450.0, 240.0, 0.0, LoadCombination.DEAD_LIVE)

    @Test
    fun aci_fy500_designsWithFyt420() {
        assertEquals(1098.2, aci(500.0).requiredShearReinforcement, 0.5)
        assertEquals(aci(420.0).requiredShearReinforcement, aci(500.0).requiredShearReinforcement, 1e-9)
        assertTrue(aci(500.0).warnings.any { it.contains("used 420") })
    }

    @Test
    fun sbc_fy500_designsWithFyt420() {
        assertEquals(sbc(420.0).requiredShearReinforcement, sbc(500.0).requiredShearReinforcement, 1e-9)
        assertTrue(sbc(500.0).warnings.any { it.contains("used 420") })
    }

    @Test
    fun belowCap_isUnchanged() {
        assertTrue(aci(400.0).warnings.none { it.contains("used 420") })
        assertTrue(aci(400.0).requiredShearReinforcement > aci(420.0).requiredShearReinforcement)
    }
}
