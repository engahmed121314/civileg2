// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Isolated footing: biaxial bearing, net punching force, overburden guard (review/foundations-20261126). */
class ECPFootingFoundationFixesTest {
    private val footing = ECPFooting().also { it.coverMm = 50.0 }

    private fun design(axial: Double = 1500.0, mx: Double = 0.0, my: Double = 0.0, sbc: Double = 200.0, depth: Double = 500.0) =
        footing.designIsolatedFooting(
            25.0, 360.0, 400.0, 400.0, axial, mx, my, sbc, depth,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            axial / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        )

    // A moment is refused, not scaled. The engine holds one moment and the input does not say which load case it came
    // from, so its service component is not available: scaling it by the axial's service-to-factored ratio assumes both
    // loads came from the same mix, which is an averaged factor wearing another hat. The biaxial hand check this case
    // used to assert (Mx = My = 150, p = 1500/factor, e = (150/factor)/p, q = qAvg(1 + 6e/B + 6e/L)) becomes assertable
    // again when the page takes a service moment as its own input; until then the design has no service moment to size on.
    @Test
    fun aMomentWithNoServiceMomentIsRefusedRatherThanScaled() {
        val e = assertThrows(IllegalArgumentException::class.java) { design(mx = 150.0, my = 150.0) }
        assertTrue("the refusal names the moment: ${e.message}", e.message!!.contains("Moments are not supported"))
        assertTrue("and the ungrounded division: ${e.message}", e.message!!.contains("not a grounded conversion"))
    }

    @Test
    fun theFootingDoesNotGrowForAMomentItCannotSizeFor() {
        // This case used to assert that the footing grew until the biaxial edge pressure was within the allowable. With the
        // moment refused there is no biaxial case, and what must be true instead is that the design refuses rather than
        // returning a uniform-pressure footing that silently ignores the moment.
        val e = assertThrows(IllegalArgumentException::class.java) { design(mx = 200.0, my = 200.0) }
        assertTrue("a moment is not dropped silently: ${e.message}", e.message!!.contains("Moments are not supported"))
    }

    @Test
    fun punchingUsesNetForceBelowColumnLoad() {
        val r = design()
        val c = r.punchingShearCheck
        val d = 2.0 * c.criticalSection
        val forceKn = c.appliedShear * c.criticalPerimeter * d / 1000.0
        assertTrue("net punching force $forceKn must be below the 1500 kN column load", forceKn < 1500.0)
        assertTrue("and still positive", forceKn > 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun overburdenAboveAllowableBearingIsRejected() {
        design(sbc = 10.0, depth = 500.0)
    }

    // One-way shear at d/2 from the column face (ECP 203-2025 6-7-3-2, Fig 6-3-26). Hand case:
    // column 300x300 (the thickness rule 6-7-1 item 5, printed, needs t >= max(300, smaller column side): with 400 columns t = 375 would be raised
    // to 400 and the shear would pass, so 300 columns keep t = 375), service 1000 kN (given), factored 1500 kN, SBC 209.375 -> net 209.375 - 25*0.375 = 200 -> A_req = 5 m2,
    // ratio sqrt(1.2) = 1.0954, B = ceil(2136.5/50)*50 = 2150, L = ceil(2340.5/50)*50 = 2350, A = 5.0525, q = 1500/5.0525 = 296.9 kPa.
    // d = 375 - 50 - 0.75*12 = 316 (a larger bar changes d by < 3 mm). cantX = 0.925, cantY = 1.025, qcu = 0.16*sqrt(25/1.5) = 0.6532 MPa.
    // X: Vc = 0.6532*2.35*0.316*1000 = 485 kN. Vu at d/2 = 296.9*2.35*(0.925-0.158) = 535 kN > Vc (at d: 296.9*2.35*(0.925-0.316) = 425 kN, passing).
    // Y: Vc = 0.6532*2.15*0.316*1000 = 444 kN. Vu at d/2 = 296.9*2.15*(1.025-0.158) = 553 kN > Vc (at d: 296.9*2.15*(1.025-0.316) = 453 kN, also over).
    // X fails only because the section is at d/2: it passes at d. It would pass at d/2 only for d >= 343 mm, far above the
    // 300-313 mm the bar choices give at t = 375 (d = t - cover - phi, one diameter both ways: 313 mm at 12, 300 mm at 25).
    @Test
    fun oneWayShearIsTakenAtHalfDepthFromColumnFace() {
        val r = footing.designIsolatedFooting(
            25.0, 360.0, 300.0, 300.0, 1500.0, 0.0, 0.0, 209.375, 375.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1000.0
        )
        assertEquals(375.0, r.requiredThickness, 1e-9)
        assertEquals(2150.0, r.requiredWidth, 1e-9)
        assertEquals(2350.0, r.requiredLength, 1e-9)
        assertTrue(r.warnings.any { it.contains("قص أحادي X") })
        assertTrue(r.warnings.any { it.contains("قص أحادي Y") })
        assertEquals(false, r.isSafe)
    }

    // 400 mm column with t = 375: the thickness is raised to 400 (6-7-1 item 5), and the X shear then passes. This case
    // selects 12 mm one way and 14 mm the other, so the mean effective depth is (d_x + d_y)/2 with
    // d_x = 400 - 50 - 12/2 = 344 mm and d_y = 400 - 50 - 12 - 14/2 = 331 mm, d = 337.5 mm:
    // Vc = 0.6532*2.35*0.3375*1000 = 518.1 kN, Vu at d/2 = 296.9*2.35*(0.875-0.16875) = 492.8 kN.
    @Test
    fun thicknessIsRaisedToTheSmallerColumnSide() {
        val r = footing.designIsolatedFooting(
            25.0, 360.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 209.375, 375.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(), 1000.0
        )
        assertEquals(400.0, r.requiredThickness, 1e-9)
        assertTrue(r.warnings.any { it.contains("Thickness raised from 375 to 400") })
        assertTrue(r.warnings.none { it.contains("قص أحادي X") })
    }
}
