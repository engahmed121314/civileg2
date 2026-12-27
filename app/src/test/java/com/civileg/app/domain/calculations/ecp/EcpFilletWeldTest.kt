// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand numbers from ECP 205 LRFD chapter 9 as printed (Eq 9.7, 9.6.4.2, Eq 9.6, Table 9.6, 9.6.3), arithmetic beside each assertion.
 * Fu comes from Table 1.1 for t <= 40 mm: St 37 3.70, St 44 4.40, St 52 5.20 t/cm2 (1 t/cm2 = 98.0665 MPa).
 */
class EcpFilletWeldTest {
    private fun fu(tPerCm2: Double) = tPerCm2 * EcpFilletWeld.T_PER_CM2_TO_MPA

    @Test
    fun `Eq 9-7 at the page input for the three grades of Table 1-1`() {
        // s = 6 mm, L = 200 mm overall. Effective L = 200 - 2 x 6 = 188 mm (9.6.4.2). 70 s = 420 mm, L is under it, so beta = 1.
        // St 37: Fu = 3.70 x 98.0665 = 362.85 MPa; 0.7 x 6 x (0.4 x 362.85) = 609.59 N/mm; x 188 = 114 601 N = 114.6 kN.
        assertEquals(114.6, EcpFilletWeld.designStrengthKn(6.0, 200.0, fu(3.70)), 0.05)
        // St 44: Fu = 4.40 x 98.0665 = 431.49 MPa; 0.7 x 6 x 0.4 x 431.49 x 188 / 1000 = 136.3 kN.
        assertEquals(136.3, EcpFilletWeld.designStrengthKn(6.0, 200.0, fu(4.40)), 0.05)
        // St 52: Fu = 5.20 x 98.0665 = 509.95 MPa; 0.7 x 6 x 0.4 x 509.95 x 188 / 1000 = 161.1 kN.
        assertEquals(161.1, EcpFilletWeld.designStrengthKn(6.0, 200.0, fu(5.20)), 0.05)
    }

    @Test
    fun `Eq 9-6 reduces only above 70 s and never raises`() {
        // s = 6: 70 s = 420 mm. At L = 420, beta = 1.2 - 0.2 x 420 / 420 = 1.000. Under 420 the formula would give more than 1, so 1.
        assertEquals(1.0, EcpFilletWeld.beta(420.0, 6.0), 1e-12)
        assertEquals(1.0, EcpFilletWeld.beta(300.0, 6.0), 1e-12)
        // L = 600: beta = 1.2 - 0.2 x 600 / 420 = 1.2 - 0.285714 = 0.914286.
        assertEquals(0.914286, EcpFilletWeld.beta(600.0, 6.0), 1e-6)
        // Strength at L = 600, St 37: effective L = 600 - 12 = 588 mm; 609.59 N/mm x 588 x 0.914286 = 327 705 N = 327.7 kN.
        assertEquals(327.7, EcpFilletWeld.designStrengthKn(6.0, 600.0, fu(3.70)), 0.1)
    }

    @Test
    fun `Table 9-6 minimum size by the printed bands`() {
        // To 6 mm inclusive: 4. Over 6 to 12: 5. Over 12 to 18: 6. Over 18: 8.
        assertEquals(4.0, EcpFilletWeld.minSizeMm(6.0), 0.0)
        assertEquals(5.0, EcpFilletWeld.minSizeMm(6.1), 0.0)
        assertEquals(5.0, EcpFilletWeld.minSizeMm(12.0), 0.0)
        assertEquals(6.0, EcpFilletWeld.minSizeMm(12.1), 0.0)
        assertEquals(6.0, EcpFilletWeld.minSizeMm(18.0), 0.0)
        assertEquals(8.0, EcpFilletWeld.minSizeMm(18.1), 0.0)
    }

    @Test
    fun `9-6-3 c maximum size and 9-6-3 d minimum length`() {
        // Under 6 mm the size is not over t: t = 5 gives 5. From 6 mm it is t - 1.5: t = 6 gives 4.5, t = 10 gives 8.5.
        assertEquals(5.0, EcpFilletWeld.maxSizeMm(5.0), 0.0)
        assertEquals(4.5, EcpFilletWeld.maxSizeMm(6.0), 0.0)
        assertEquals(8.5, EcpFilletWeld.maxSizeMm(10.0), 0.0)
        // Minimum effective length is the larger of 4 s and 50 mm: s = 6 gives max(24, 50) = 50; s = 15 gives max(60, 50) = 60.
        assertEquals(50.0, EcpFilletWeld.minEffectiveLengthMm(6.0), 0.0)
        assertEquals(60.0, EcpFilletWeld.minEffectiveLengthMm(15.0), 0.0)
    }

    @Test
    fun `Table 9-2 matching deposit tensile by the printed base metal bands`() {
        // St 37 band 3.40-3.70 t/cm2 -> 4.15 t/cm2 = 406.98 MPa; St 44 4.10-4.40 and St 52 4.90-5.20 -> 4.80 = 470.72 MPa.
        assertEquals(406.98, EcpFilletWeld.matchingDepositTensileMpa(fu(3.70)), 0.01)
        assertEquals(470.72, EcpFilletWeld.matchingDepositTensileMpa(fu(4.40)), 0.01)
        assertEquals(470.72, EcpFilletWeld.matchingDepositTensileMpa(fu(5.20)), 0.01)
        // A base metal above the table's top band is matched at the St 52 value.
        assertEquals(470.72, EcpFilletWeld.matchingDepositTensileMpa(600.0), 0.01)
    }

    @Test
    fun `Eq 9-6 is read per joint type`() {
        // Lap joint at L = 600, s = 6: 70 s = 420, beta = 1.2 - 0.2 x 600 / 420 = 0.914286.
        assertEquals(0.914286, EcpFilletWeld.beta(EcpWeldJoint.LAP, 600.0, 6.0), 1e-6)
        // 9.6.3 g: no length limitation for beam-to-column and flange-to-web welds, so beta stays 1.
        assertEquals(1.0, EcpFilletWeld.beta(EcpWeldJoint.BEAM_TO_COLUMN, 600.0, 6.0), 1e-12)
        assertEquals(1.0, EcpFilletWeld.beta(EcpWeldJoint.FLANGE_TO_WEB, 600.0, 6.0), 1e-12)
    }
}
