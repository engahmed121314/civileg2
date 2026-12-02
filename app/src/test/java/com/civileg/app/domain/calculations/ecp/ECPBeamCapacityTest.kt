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
        // As required = 1346 mm2 -> 6 phi 18 (1526.8 mm2). BeamBarLayout (S = 25 mm, cover 40 + stirrup 8):
        // 4 bars of 18 mm fit per row in 250 mm, so 6 bars go in two rows of 3; the centroid sits 78.5 mm
        // from the tension face and the capacity uses d = 550 - (78.5 - 57) = 528.5 mm.
        // fs = 360/1.15 = 313.04 MPa; a = 1526.8 x 313.04 / (0.67 x 25 / 1.5 x 250) = 171.2 mm
        // Mn = 1526.8 x 313.04 x (528.5 - 85.6) = 211.69 kN.m; utilization = 200 / 211.69 = 0.945
        // A block ignoring gamma_c would give a = 114.1 mm, Mn = 225.3 kN.m and a false-safe 0.888.
        val r = ECPBeam().calculateFlexureReinforcement(
            fcu = 25.0, fy = 360.0, width = 250.0, effectiveDepth = 550.0, totalDepth = 600.0,
            designMoment = 200.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(1526.8, r.astProvided, 0.1)
        assertEquals(0.945, r.utilizationRatio, 0.002)
    }
}
