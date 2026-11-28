package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Finding 1: one-way shear critical section is at d from the column face
 * (SBC 304 clause 7.4.3.2, printed p.44), not d/2 (that is the punching section).
 *
 * Hand calculation (axial=1792 kN factored, SBC=562.5 kPa, t=500 mm, column 400x400,
 * fcu=25 -> f'c=20 MPa, SBC DEAD_LIVE factor 1.4):
 *   P_service = 1280 kN; netSBC = 562.5 - 12.5 = 550 kPa; area = 1280*1.1/550 = 2.56 m2
 *   side = 1600 mm exactly; q_factored = (1280/2.56)*1.4 = 700 kPa
 *   cantilever = (1600-400)/2 = 600 mm; d = 500-75-10 = 415 mm
 *   Vc = 0.75 * 0.17*sqrt(20) * 1600*415/1000 = 378.6 kN
 *   Pre-fix (d/2): Vu = 700*1.6*(0.600-0.2075) = 439.6 kN > Vc  -> spurious failure warning
 *   Fixed   (d):   Vu = 700*1.6*(0.600-0.4150) = 207.2 kN < Vc  -> passes
 */
class SBCFootingOneWayShearSectionTest {
    private val footing = SBCFooting()

    @Test
    fun oneWayShearUsesSectionAtDFromColumnFace() {
        val r = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1792.0, 0.0, 0.0, 562.5, 500.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), null
        )
        assertTrue(
            "pre-fix d/2 section demanded 439.6 kN > Vc 378.6 kN; at d the demand is 207.2 kN: " + r.warnings,
            r.warnings.none { it.contains("One-way shear") }
        )
        assertTrue(r.warnings.toString(), r.isSafe)
    }
}
