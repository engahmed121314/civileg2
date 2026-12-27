// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI combined footing, same hand case as the SBC twin (same ACI 318-14 basis, factor 1.4):
 *   L = 4300mm, W = 2100mm, q = 197.75 kPa, w = 581.4 kN/m, d = 515mm
 *   bottom (overhang at col1 face): M+ = +163.5 kNm -> min-governed 1200 mm2/m (Table 8.6.1.1)
 *   top (hogging at zero-shear x=2.58): M- = -509.6 kNm -> Rn = 509.6e6/4.3/(0.9*1000*515^2) = 1.0168 MPa
 *     rho = (0.85*30/400)*(1-sqrt(1-2*1.0168/25.5)) = 0.0025946 -> 1336.2 mm2/m
 *     (f'c = 30, the strength entered and used as entered; read as 0.8 x 30 = 24 it was 1344.3)
 *   COMB-6 regression guard: the sign convention was INVERTED (momentAt = -w*x^2/2 + ...),
 *   which designed the between-columns hogging peak as BOTTOM steel and the overhang
 *   sagging as TOP steel. Top demand must exceed bottom demand on this case.
 */
class ACICombinedFootingHandCheckTest {
    private val r = ACIFooting().designCombinedFooting(30.0, 400.0, 1500.0, 1000.0, 3000.0,
        200.0, 600.0, LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0, (1500.0) / 1.4, (1000.0) / 1.4)

    @Test fun geometryAndPressure() {
        assertEquals(4300.0, r.requiredLength, 0.1)
        assertEquals(2100.0, r.requiredWidth, 0.1)
        assertEquals(197.75, r.soilPressure, 0.05)
    }

    @Test fun topExceedsBottomAndProvidedCovers() {
        assertEquals(1200.0, r.reinforcement.astRequired, 0.5)
        assertEquals(1336.2, r.topReinforcement!!.astRequired, 2.0)
        assertTrue(r.topReinforcement!!.astRequired > r.reinforcement.astRequired)
        assertTrue(r.reinforcement.astProvided >= r.reinforcement.astRequired)
        assertTrue(r.topReinforcement!!.astProvided >= r.topReinforcement!!.astRequired)
        assertTrue(r.isSafe)
    }
}
