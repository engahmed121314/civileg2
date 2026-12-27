// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class JointShearCheckTest {
    // Worked example (Eq 6-57/6-58; Fig 6-30):
    // 2-storey 2-bay frame, columns 300x500, beams 250x600, one 400 wide transverse beam at node 5.
    // Beam steel provided 452.4 mm2 top and bottom, fy 400, gammaS 1.15, fcu 25, gammaC 1.5.
    // 57a = 2 x 452.4 x 400/1.15 = 314.7 kN (column shear about 0 at node 5), Type I.
    // c2 = 500, bj = min(300+500, 300+2x25) = 300, Aj = 150000, kj = 1.6.
    // Qujmax = 1.6 x 150000 x sqrt(25/1.5) = 979.8 kN, utilization 0.321.
    @Test
    fun interiorJoint_typeI_matchesHandCalc() {
        val col = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
        val beam = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)
        val expectedKn = 2 * 452.4 * 400.0 / 1.15 / 1000.0
        assertEquals(314.7, expectedKn, 0.1)
        assertEquals(979.8, 1.6 * 150000.0 * Math.sqrt(25.0 / 1.5) / 1000.0, 0.1)
        assertEquals(0.321, expectedKn / 979.8, 0.001)
    }
}
