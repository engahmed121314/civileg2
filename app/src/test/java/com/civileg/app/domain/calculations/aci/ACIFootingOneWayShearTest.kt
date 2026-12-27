// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 1 (ACI twin): one-way shear critical section at d from the column face
 * (ACI 318-14 clause 7.4.3.2; identical text to SBC 304 7.4.3.2, printed p.44).
 *
 * Hand calculation (axial=1747.2 kN factored, SBC=500 kPa, t=500 mm, column 400x400,
 * fcu=25 -> f'c=20 MPa, ACI DEAD_LIVE factor 1.4):
 *   P_service = 1248.0 kN; netSBC = 500-25*0.5 = 487.5 kPa; area = 2.56 m2; side = 1600 mm
 *   q_factored = 682.5 kPa; d = 500-75-10 = 415 mm; cantilever = 600 mm
 *   Vc = 0.75*0.17*sqrt(20)*1600*415/1000 = 378.6 kN
 *   Pre-fix (d/2): Vu = 682.5*1.6*(0.600-0.2075) = 428.6 kN > Vc  -> spurious failure warning
 *   Fixed   (d):   Vu = 682.5*1.6*(0.600-0.4150) = 202.0 kN < Vc  -> passes
 */
class ACIFootingOneWayShearTest {
    private val footing = ACIFooting()

    @Test
    fun oneWayShearUsesSectionAtDFromColumnFace() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1747.2, 0.0, 0.0, 500.0, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1747.2 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        assertTrue(
            "pre-fix d/2 section demanded 428.6 kN > Vc 378.6 kN; at d the demand is 202.0 kN: " + r.warnings,
            r.warnings.none { it.contains("One-way shear") }
        )
    }
}
