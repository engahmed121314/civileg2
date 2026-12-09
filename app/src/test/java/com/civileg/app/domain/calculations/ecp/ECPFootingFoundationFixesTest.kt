package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Isolated footing: biaxial bearing, net punching force, overburden guard (review/foundations-20261126). */
class ECPFootingFoundationFixesTest {
    private val footing = ECPFooting()

    private fun design(
        axial: Double = 1500.0, mx: Double = 0.0, my: Double = 0.0, sbc: Double = 200.0, depth: Double = 500.0,
        serviceMx: Double? = null, serviceMy: Double? = null
    ) =
        footing.designIsolatedFooting(
            25.0, 360.0, 400.0, 400.0, axial, mx, my, sbc, depth,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            axial / 1.5,  // the service load the old derivation produced for this case, typed so the test states its input rather than the engine inventing one
            serviceMx,
            serviceMy
        )

    @Test
    fun biaxialMomentAddsBothEccentricities() {
        val r = design(mx = 150.0, my = 150.0, serviceMx = 150.0 / 1.5, serviceMy = 150.0 / 1.5)
        // Typed, not divided. The old derivation divided 1500.0 and 150.0 by the averaged ECP factor 1.5 and produced
        // exactly these two numbers, so the expected pressure below does not move - but it is built from the typed pair
        // now instead of from the factor, because a fixture that divides by the factor under test cannot tell the fix
        // from the defect. Old averaged result: P = 1000.0 kN, M = 100.0 kN.m, e = 0.1 m.
        val p = 1000.0
        val e = 100.0 / p
        val b = r.requiredWidth / 1000.0
        val l = r.requiredLength / 1000.0
        val qAvg = p / (b * l)
        val expected = qAvg * (1 + 6 * e / b + 6 * e / l)
        assertEquals(expected, r.maxSoilPressure, 0.5)
    }

    @Test
    fun footingGrowsUntilEdgePressureWithinAllowable() {
        val r = design(mx = 200.0, my = 200.0, serviceMx = 200.0 / 1.5, serviceMy = 200.0 / 1.5)
        assertTrue("edge pressure ${r.maxSoilPressure} must not exceed 200 kPa", r.maxSoilPressure <= 200.0 + 1e-6)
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

    // One-way shear at d/2 from the column face (ECP 203-2025 6-7-2-3-2 printed, Fig 6-33a printed). Hand case:
    // column 300x300 (the thickness rule 6-7-1 item 5, printed, needs t >= max(300, smaller column side): with 400 columns t = 375 would be raised
    // to 400 and the shear would pass, so 300 columns keep t = 375), service 1000 kN (given), factored 1500 kN, SBC 209.375 -> net 209.375 - 25*0.375 = 200 -> A_req = 5 m2,
    // ratio sqrt(1.2) = 1.0954, B = ceil(2136.5/50)*50 = 2150, L = ceil(2340.5/50)*50 = 2350, A = 5.0525, q = 1500/5.0525 = 296.9 kPa.
    // d = 375 - 50 - 0.75*12 = 316 (a larger bar changes d by < 3 mm). cantX = 0.925, cantY = 1.025, qcu = 0.16*sqrt(25/1.5) = 0.6532 MPa.
    // X: Vc = 0.6532*2.35*0.316*1000 = 485 kN. Vu at d/2 = 296.9*2.35*(0.925-0.158) = 535 kN > Vc (at d: 296.9*2.35*(0.925-0.316) = 425 kN, passing).
    // Y: Vc = 0.6532*2.15*0.316*1000 = 444 kN. Vu at d/2 = 296.9*2.15*(1.025-0.158) = 553 kN > Vc (at d: 296.9*2.15*(1.025-0.316) = 453 kN, also over).
    // X fails only because the section is at d/2: it passes at d. It would pass at d/2 only for d >= 343 mm, far above the 313-316 mm range of the bar choices.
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

    // 400 mm column with t = 375: the thickness is raised to 400 (6-7-1 item 5, printed), d = 341 and the X shear then passes:
    // Vc = 0.6532*2.35*0.341*1000 = 523 kN, Vu at d/2 = 296.9*2.35*(0.875-0.1705) = 492 kN.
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
