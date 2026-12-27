// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Moment capacity of the provided bars, ECP 203-2025 Table 4-1 / Eq 4-4 (printed p.4-6):
 * the stress block uses the design concrete stress 0.67 fcu / gamma_c.
 */
class ECPBeamCapacityTest {

    @Test fun `utilization uses the stress block with gamma_c`() {
        // b = 250, d = 550, fcu = 25, fy = 360, Mu = 200 kN.m. K-method: K = 0.1058, z = 474.5 mm,
        // As required = 1346.5 mm2. The arrangement is the fewest bars that pass, then the smallest diameter at that
        // count: 3 phi 25 = 1472.62 mm2 in one row, d = 550. fs = 360/1.15 = 313.04 MPa;
        // a = 1472.62 x 313.04 / (0.67 x 25 / 1.5 x 250) = 165.1 mm; Mn = 1472.62 x 313.04 x (550 - 82.5) = 215.5 kN.m;
        // utilization = 200 / 215.5 = 0.9281. Under the old order it was 6 phi 18 at 1526.8 mm2 in two rows, 0.945.
        // A block ignoring gamma_c would give a = 114.1 mm, Mn = 225.3 kN.m and a false-safe 0.888.
        val r = ECPBeam().calculateFlexureReinforcement(
            fcu = 25.0, fy = 360.0, width = 250.0, effectiveDepth = 550.0, totalDepth = 600.0,
            designMoment = 200.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(1472.6215563702156, r.astProvided, 0.1)
        assertEquals(0.9281412224549019, r.utilizationRatio, 0.002)
    }
}
