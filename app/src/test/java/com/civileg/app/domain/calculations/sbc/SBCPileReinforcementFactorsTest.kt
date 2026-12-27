// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.PileInput
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SBC pile structural design: Eq 22.4.2.2, Po = 0.85.f'c.(Ag-As) + fy.As,
 * no gamma_c/gamma_s (Table 21.2.1).
 *
 * Hand calculation (D=600, cover=75, tie=10, f'c=25 as entered, fy=400, axial=1000 kN, moment=0):
 *   Ag = 282743 mm2; Pu = 1.4 x 1000 = 1400 kN (Table 5.3.1(a) D alone, conservative)
 *   As from axial: (Pu/0.65 - 0.85x25xAg)/(fy - 0.85x25) < 0 -> governs 0.01.Ag = 2827.4 mm2
 *   Bars: 12 mm needs 25 > 20 rejected; 14 mm needs 19 -> 19 T14, As = 2925 mm2
 *   Capacity: phi.Po = 0.65 x (21.25 x 279818 + 400 x 2924.8)/1000 = 4660 kN >= 1400 -> safe
 * Pre-fix (0.67fcu/1.5, fy/1.15): phi.Pn = 2671 kN - 30% below the code value.
 */
class SBCPileReinforcementFactorsTest {

    @Test
    fun pileReinforcementUsesPoWithCylinderStrengthAndFy() {
        val input = PileInput(pileDiameter = 600.0, fcu = 25.0, fy = 400.0)
        val res = SBCPileFoundation().designPileReinforcement(input, 1000.0, 0.0)
        assertEquals(2827.4, res.requiredLongitudinalArea, 2827.4 * 0.01)
        assertEquals(19, res.longitudinalBars)
        assertEquals(14, res.longitudinalDiameter)
    }
}
