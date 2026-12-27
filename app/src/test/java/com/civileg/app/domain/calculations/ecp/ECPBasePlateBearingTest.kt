// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 205 LRFD base-plate basis, read from the printed code:
 * - 8.11 a: the design bearing strength φ Pp uses φ = 0.6 for bearing on concrete.
 * - 8.11 b-ii: Pp = 0.85 f'c A1 √(A2/A1) ≤ 0.85 f'c (2 A1), so √(A2/A1) is capped at 2.
 * - 8.10.6: the shear and tensile strength of anchor bolts and threaded tie rods
 *   fabricated from round bars is decreased by 15%.
 * The AISC 360 J8 basis (φ = 0.65, no 15% reduction) stays the value for ACI/SBC.
 * Hand-computed (no compiler in the fix environment).
 */
class ECPBasePlateBearingTest {

    private val designer = SteelBasePlateDesign()

    private fun input(a2OverA1: Double = 2.0) = SteelBasePlateDesign.ConcentricInput(
        Pu = 500.0,
        Mux = 0.0,
        Muy = 0.0,
        Vu = 0.0,
        bf = 300.0,
        dc = 300.0,
        Fy = 250.0,
        fpc = 25.0,
        boltDiameter = 20.0,
        holeDiameter = 22.0,
        a2OverA1 = a2OverA1,
        // The count is a required input now that the design refuses without one. Bearing capacity
        // does not depend on it, and 4 is the value this fixture used when the parameter defaulted.
        numAnchorBolts = 4
    )

    @Test
    fun `ECP bearing on concrete uses phi 0_60`() {
        val ecp = designer.designConcentricBasePlate(input(), DesignCode.ECP)
        val aisc = designer.designConcentricBasePlate(input(), DesignCode.ACI)

        // 0.60 x 0.85 x 25 x sqrt(2) = 18.03 MPa ; 0.65 x 0.85 x 25 x sqrt(2) = 19.53 MPa
        assertEquals(18.031, ecp.concreteCapacity, 0.01)
        assertEquals(19.534, aisc.concreteCapacity, 0.01)
        assertEquals(0.60, ecp.bearingPhi, 1e-9)
        assertEquals(0.65, aisc.bearingPhi, 1e-9)
    }

    @Test
    fun `ECP sqrt A2 over A1 is capped at 2`() {
        val full = designer.designConcentricBasePlate(input(a2OverA1 = 100.0), DesignCode.ECP)
        val cap = designer.designConcentricBasePlate(input(a2OverA1 = 4.0), DesignCode.ECP)
        // 0.60 x 0.85 x 25 x 2 = 25.5 MPa, and 100/1 is clamped to the same 2
        assertEquals(25.5, cap.concreteCapacity, 0.01)
        assertEquals(cap.concreteCapacity, full.concreteCapacity, 1e-9)
    }

    @Test
    fun `no area increase when the plate covers the support`() {
        val flat = designer.designConcentricBasePlate(input(a2OverA1 = 1.0), DesignCode.ECP)
        // 0.60 x 0.85 x 25 x 1 = 12.75 MPa
        assertEquals(12.75, flat.concreteCapacity, 0.01)
    }

    @Test
    fun `ECP anchor bolt strengths carry the 15 percent reduction`() {
        // M20, Fu 400 (grade 4.6): tension 0.75 x 0.75 x 400 x 314.159 / 1000 = 70.686 kN
        assertEquals(70.686, designer.calculateBoltTensionCapacity(20.0, 400.0), 0.01)
        assertEquals(60.083, designer.calculateBoltTensionCapacity(20.0, 400.0, DesignCode.ECP), 0.01)
        // shear 0.75 x 0.45 x 400 x 314.159 / 1000 = 42.412 kN
        assertEquals(42.412, designer.calculateBoltShearCapacity(20.0, 400.0), 0.01)
        assertEquals(36.050, designer.calculateBoltShearCapacity(20.0, 400.0, DesignCode.ECP), 0.01)
    }

    @Test
    fun `the design result reports the reduced anchor capacity under ECP`() {
        val ecp = designer.designConcentricBasePlate(input(), DesignCode.ECP)
        val aisc = designer.designConcentricBasePlate(input(), DesignCode.ACI)
        assertEquals(aisc.anchorBolts.tensionCapacity * 0.85, ecp.anchorBolts.tensionCapacity, 0.01)
        assertEquals(aisc.anchorBolts.shearCapacity * 0.85, ecp.anchorBolts.shearCapacity, 0.01)
    }

    @Test
    fun `eccentric bearing capacity carries the 0_85 f'c on both bases`() {
        // Mux = 40 kN.m on Pu = 500 kN is e = 80 mm on a 640 mm plate, inside L/6 = 106.7 mm. The
        // fixture used to sit at 60 kN.m, e = 120 mm, which is past the limit and is now refused.
        val ecc = SteelBasePlateDesign.EccentricInput(
            Pu = 500.0,
            Mux = 40.0,
            Muy = 0.0,
            Vu = 40.0,
            bf = 300.0,
            dc = 300.0,
            Fy = 250.0,
            fpc = 25.0,
            boltDiameter = 20.0,
            holeDiameter = 22.0,
            numAnchorBolts = 4
        )
        val ecp = designer.designEccentricBasePlate(ecc, DesignCode.ECP)
        val aisc = designer.designEccentricBasePlate(ecc, DesignCode.ACI)
        // 0.60 x 0.85 x 25 x sqrt(2) = 18.03 MPa ; 0.65 x 0.85 x 25 x sqrt(2) = 19.53 MPa
        assertEquals(18.031, ecp.concreteCapacity, 0.01)
        assertEquals(19.534, aisc.concreteCapacity, 0.01)
        assertEquals(0.60, ecp.bearingPhi, 1e-9)
    }

    @Test
    fun `an eccentricity above L over 6 refuses instead of printing a pressure`() {
        // Pu = 500 kN on a 300 x 300 column: the plate comes out 640 x 640, so L/6 = 106.7 mm.
        // Mux = 40 kN.m gives e = 80 mm, inside; Mux = 200 kN.m gives e = 400 mm, outside.
        fun ecc(mux: Double) = SteelBasePlateDesign.EccentricInput(
            Pu = 500.0, Mux = mux, Muy = 0.0, Vu = 40.0,
            bf = 300.0, dc = 300.0, Fy = 250.0, fpc = 25.0,
            numAnchorBolts = 4,
            boltDiameter = 20.0,
            holeDiameter = 22.0
        )

        val inside = designer.designEccentricBasePlate(ecc(40.0), DesignCode.ECP)
        val outside = designer.designEccentricBasePlate(ecc(200.0), DesignCode.ECP)

        assertFalse("e = 80 mm is inside L/6 = 106.7 mm", inside.refused)
        assertTrue("e = 400 mm is outside L/6 = 106.7 mm", outside.refused)
        assertEquals(0.0, outside.maxBearingPressure, 1e-9)
        assertEquals(0.0, outside.concreteCapacity, 1e-9)
        assertEquals(0.0, outside.plateThickness, 1e-9)
        assertTrue(
            "the reason names L/6 and says the case is not implemented",
            outside.warnings.any { it.contains("L/6") && it.contains("not implemented") }
        )
    }

    @Test
    fun `a moment above B over 6 refuses instead of printing a pressure`() {
        // The fixture is a 450 x 450 plate on Pu = 500 kN, so B/6 = 75 mm and e = Mux / Pu in metres.
        // Mux = 35 kN.m gives e = 70 mm, inside the limit; Mux = 50 kN.m gives e = 100 mm, outside it.
        val inside = designer.designConcentricBasePlate(input().copy(Mux = 35.0), DesignCode.ECP)
        val outside = designer.designConcentricBasePlate(input().copy(Mux = 50.0), DesignCode.ECP)

        assertFalse("e = 70 mm is inside B/6 = 75 mm", inside.refused)
        assertTrue("e = 100 mm is outside B/6 = 75 mm", outside.refused)
        // Nothing that looks like a result comes out of the refusal.
        assertEquals(0.0, outside.maxBearingPressure, 1e-9)
        assertEquals(0.0, outside.concreteCapacity, 1e-9)
        assertEquals(0.0, outside.plateWidth, 1e-9)
        assertEquals(0.0, outside.plateThickness, 1e-9)
        assertTrue(
            "the reason names B/6 and the eccentric tab",
            outside.warnings.any { it.contains("B/6") && it.contains("eccentric") }
        )
    }

    @Test
    fun `the bearing fixture carries a count so the design runs`() {
        // Without this guard the assertions below compare zeros: a refused design returns no
        // capacity at all, so every expectation here would fail for a reason that has nothing to
        // do with bearing, or worse, pass if it were written as equality against a refusal.
        val r = designer.designConcentricBasePlate(input(), DesignCode.ECP)
        assertFalse("the fixture must carry a bolt count", r.refused)
    }

    @Test
    fun `only the factors move on a typical concentric base`() {
        val ecp = designer.designConcentricBasePlate(input(), DesignCode.ECP)
        val aisc = designer.designConcentricBasePlate(input(), DesignCode.ACI)
        // 450 x 450 x 22 mm on both bases: bearing and anchors do not govern the plate here
        assertEquals(aisc.plateWidth, ecp.plateWidth, 1e-9)
        assertEquals(aisc.plateLength, ecp.plateLength, 1e-9)
        assertEquals(aisc.plateThickness, ecp.plateThickness, 1e-9)
        val ecpBearing = ecp.maxBearingPressure / ecp.concreteCapacity
        val aiscBearing = aisc.maxBearingPressure / aisc.concreteCapacity
        assertTrue("the same pressure is a higher fraction of the ECP capacity", ecpBearing > aiscBearing)
    }
}
