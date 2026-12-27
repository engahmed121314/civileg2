// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 1: one-way shear critical section is at d from the column face
 * (SBC 304 clause 7.4.3.2), not d/2 (that is the punching section).
 *
 * Hand calculation (axial=1792 kN factored, service 1792/1.55 = 1156.1 kN, SBC=562.5 kPa, t=500 mm,
 * column 400x400, fcu=25 -> f'c=20 MPa):
 *   netSBC = 562.5 - 12.5 = 550 kPa; area = 1156.1*1.1/550 = 2.3123 m2; side = 1520.6 -> 1550 mm
 *   q_factored = 1792/2.4025 = 745.9 kPa; cantilever = (1550-400)/2 = 575 mm; d = 500-75-10 = 415 mm
 *   Vc = 0.75 * 0.17*sqrt(20) * 1550*415/1000 = 366.8 kN
 *   Pre-fix (d/2): Vu = 745.9*1.55*(0.575-0.2075) = 424.9 kN > Vc  -> spurious failure warning
 *   Fixed   (d):   Vu = 745.9*1.55*(0.575-0.4150) = 185.0 kN < Vc  -> passes
 */
class SBCFootingOneWayShearSectionTest {
    private val footing = SBCFooting()

    @Test
    fun oneWayShearUsesSectionAtDFromColumnFace() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1792.0, 0.0, 0.0, 562.5, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1792.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.SBC)
        )
        assertTrue(
            "pre-fix d/2 section demanded 439.6 kN > Vc 378.6 kN; at d the demand is 207.2 kN: " + r.warnings,
            r.warnings.none { it.contains("One-way shear") }
        )
        assertTrue(r.warnings.toString(), r.isSafe)
    }
}
