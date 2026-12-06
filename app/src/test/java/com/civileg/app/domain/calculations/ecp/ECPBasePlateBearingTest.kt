package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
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
        a2OverA1 = a2OverA1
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
    fun `ECP anchor bolt strengths are the ECP equations on As, then the 15 percent`() {
        // AISC basis (ACI/SBC), unchanged: M20, Fu 400 (grade 4.6), Ab 314.159
        // tension 0.75 x 0.75 x 400 x 314.159 / 1000 = 70.686 kN, shear 0.75 x 0.45 x 400 x 314.159 / 1000 = 42.412 kN
        assertEquals(70.686, designer.calculateBoltTensionCapacity(20.0, 400.0), 0.01)
        assertEquals(42.412, designer.calculateBoltShearCapacity(20.0, 400.0), 0.01)
        // ECP 205 LRFD 8.5.4 Eq 8.5 on As 244.784 then 8.10.6: 0.70 x 0.66 x 400 x 244.784 x 0.85 / 1000 = 38.451 kN
        assertEquals(38.451, designer.calculateBoltTensionCapacity(20.0, 400.0, DesignCode.ECP), 0.01)
        // 8.5.2 Eq 8.2 on As then 8.10.6: 0.60 x 0.60 x 400 x 244.784 x 0.85 / 1000 = 29.962 kN
        assertEquals(29.962, designer.calculateBoltShearCapacity(20.0, 400.0, DesignCode.ECP), 0.01)
    }

    @Test
    fun `the design result carries the ECP anchor capacity, not 0_85 of the AISC one`() {
        val ecp = designer.designConcentricBasePlate(input(), DesignCode.ECP)
        val aisc = designer.designConcentricBasePlate(input(), DesignCode.ACI)
        // ECP 205 LRFD 8.5.4 Eq 8.5 and 8.10.6 on As: 38.451 kN ; 8.5.2 Eq 8.2: 29.962 kN
        assertEquals(38.451, ecp.anchorBolts.tensionCapacity, 0.01)
        assertEquals(29.962, ecp.anchorBolts.shearCapacity, 0.01)
        // AISC 360-16 J3.2/J3.6 on Ab stays the value for ACI and SBC
        assertEquals(70.686, aisc.anchorBolts.tensionCapacity, 0.01)
        assertEquals(42.412, aisc.anchorBolts.shearCapacity, 0.01)
        // and the page carries the stress area it used
        assertEquals(244.784, ecp.anchorBolts.tensileStressArea, 0.01)
    }

    @Test
    fun `eccentric bearing capacity carries the 0_85 f'c on both bases`() {
        val ecc = SteelBasePlateDesign.EccentricInput(
            Pu = 500.0,
            Mux = 60.0,
            Muy = 0.0,
            Vu = 40.0,
            bf = 300.0,
            dc = 300.0,
            Fy = 250.0,
            fpc = 25.0
        )
        val ecp = designer.designEccentricBasePlate(ecc, DesignCode.ECP)
        val aisc = designer.designEccentricBasePlate(ecc, DesignCode.ACI)
        // 0.60 x 0.85 x 25 x sqrt(2) = 18.03 MPa ; 0.65 x 0.85 x 25 x sqrt(2) = 19.53 MPa
        assertEquals(18.031, ecp.concreteCapacity, 0.01)
        assertEquals(19.534, aisc.concreteCapacity, 0.01)
        assertEquals(0.60, ecp.bearingPhi, 1e-9)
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
