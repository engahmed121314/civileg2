package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025, البند ٤-٣-٢, printed pages 4-67 to 4-70:
 *   Eq 4-83  wk = β · s_rm · ε_sm
 *   Eq 4-84  s_rm = 50 + 0.25 · k1 · k2 · φ / ρ_r
 *   Eq 4-85  ε_sm = (f_s / E_s) · [1 − β1 · β2 · (f_sr / f_s)²]
 *   Table 4-12 limits: class 1 = 0.30, class 2 = 0.20, class 3 = 0.15, class 4 = 0.10 mm (printed 4-69).
 *
 * The hand check below is worked from those three equations and printed 4-70 for ρ_r and h_eff:
 *   φ = 16 mm, A_s = 1000 mm², b = 250 mm, cover to the steel centroid 50 mm
 *   h_eff = 2.5 × 50 = 125 mm, A_cef = 250 × 125 = 31250 mm², ρ_r = 1000 / 31250 = 0.032
 *   s_rm = 50 + 0.25 × 0.8 × 1.0 × 16 / 0.032 = 150.0 mm
 *   f_s = 200 MPa, E_s = 200000 MPa, f_sr = 100 MPa, β1 = 0.8, β2 = 1.0
 *   ε_sm = (200/200000) × [1 − 0.8 × (0.5)²] = 0.001 × 0.8 = 0.0008
 *   wk = 1.7 × 150.0 × 0.0008 = 0.204 mm
 * 0.204 mm passes class 1 (0.30) and fails class 2 (0.20).
 */
class EcpCrackWidthTest {

    private fun section(exposure: EcpCrackWidth.ExposureClass?) = EcpCrackWidth.Section(
        exposureClass = exposure,
        barDiameterMm = 16.0,
        tensionSteelMm2 = 1000.0,
        widthMm = 250.0,
        tensionFaceToSteelCentroidMm = 50.0,
        serviceSteelStressMpa = 200.0,
        firstCrackSteelStressMpa = 100.0
    )

    @Test
    fun `table 4-12 limits by exposure class`() {
        assertEquals(0.30, EcpCrackWidth.ExposureClass.CLASS_1.limitMm, 0.0)
        assertEquals(0.20, EcpCrackWidth.ExposureClass.CLASS_2.limitMm, 0.0)
        assertEquals(0.15, EcpCrackWidth.ExposureClass.CLASS_3.limitMm, 0.0)
        assertEquals(0.10, EcpCrackWidth.ExposureClass.CLASS_4.limitMm, 0.0)
        assertEquals(1, EcpCrackWidth.ExposureClass.CLASS_1.number)
        assertEquals(4, EcpCrackWidth.ExposureClass.CLASS_4.number)
    }

    @Test
    fun `no exposure class declared means no result`() {
        assertNull(EcpCrackWidth.compute(section(null)))
    }

    @Test
    fun `hand check of equations 4-83 4-84 4-85`() {
        val r = EcpCrackWidth.compute(section(EcpCrackWidth.ExposureClass.CLASS_1))
        assertNotNull(r)
        r!!
        assertEquals(125.0, r.effectiveTensionDepthMm, 1e-9)
        assertEquals(0.032, r.rhoR, 1e-9)
        assertEquals(150.0, r.srmMm, 1e-9)
        assertEquals(0.0008, r.epsilonSm, 1e-12)
        assertEquals(0.204, r.wkMm, 1e-9)
        assertTrue(r.withinLimit)
    }

    @Test
    fun `the same section fails once the class is 2`() {
        val class1 = EcpCrackWidth.compute(section(EcpCrackWidth.ExposureClass.CLASS_1))!!
        val class2 = EcpCrackWidth.compute(section(EcpCrackWidth.ExposureClass.CLASS_2))!!
        assertEquals(0.204, class1.wkMm, 1e-9)
        assertEquals(0.204, class2.wkMm, 1e-9)
        assertTrue(class1.withinLimit)
        assertFalse(class2.withinLimit)
        assertEquals(2, class2.classNumber)
        assertEquals(0.20, class2.limitMm, 0.0)
    }

    @Test
    fun `a section that has not cracked has no crack width`() {
        val uncracked = section(EcpCrackWidth.ExposureClass.CLASS_4).copy(
            firstCrackSteelStressMpa = 250.0
        )
        val r = EcpCrackWidth.compute(uncracked)!!
        assertEquals(0.0, r.epsilonSm, 1e-15)
        assertEquals(0.0, r.wkMm, 1e-15)
        assertTrue(r.withinLimit)
    }

    @Test
    fun `restraint factors follow the 300 and 800 mm dimensions`() {
        // β = 1.30 and k1 = 1.00 for extrinsic restraint in a 300 mm section: printed 4-69 and 4-70.
        val small = section(EcpCrackWidth.ExposureClass.CLASS_1).copy(
            crackOrigin = EcpCrackWidth.CrackOrigin.EXTRINSIC_RESTRAINT,
            lesserDimensionMm = 300.0
        )
        // s_rm = 50 + 0.25 × 1.0 × 1.0 × 16 / 0.032 = 175.0; ε_sm unchanged at 0.0008
        // wk = 1.30 × 175.0 × 0.0008 = 0.182 mm
        assertEquals(0.182, EcpCrackWidth.compute(small)!!.wkMm, 1e-9)

        // Imposed deformation in an 800 mm section: k1 falls to 0.50 and β rises to 1.70.
        // s_rm = 50 + 0.25 × 0.5 × 16 / 0.032 = 112.5; wk = 1.70 × 112.5 × 0.0008 = 0.153 mm
        val large = section(EcpCrackWidth.ExposureClass.CLASS_1).copy(
            crackOrigin = EcpCrackWidth.CrackOrigin.IMPOSED_DEFORMATION,
            lesserDimensionMm = 800.0
        )
        assertEquals(0.153, EcpCrackWidth.compute(large)!!.wkMm, 1e-9)
    }

    @Test
    fun `plain bars carry the print's own beta1 and k1`() {
        val plain = section(EcpCrackWidth.ExposureClass.CLASS_1).copy(
            barType = EcpCrackWidth.BarType.PLAIN
        )
        // k1 = 1.60: s_rm = 50 + 0.25 × 1.6 × 16 / 0.032 = 250.0
        // β1 = 0.50: ε_sm = 0.001 × (1 − 0.5 × 0.25) = 0.000875
        // wk = 1.70 × 250.0 × 0.000875 = 0.371875
        assertEquals(250.0, EcpCrackWidth.compute(plain)!!.srmMm, 1e-9)
        assertEquals(0.371875, EcpCrackWidth.compute(plain)!!.wkMm, 1e-9)
    }

    @Test
    fun `beam page gives no crack width until a class is declared`() {
        val engine = ECPAdvancedBeam()
        val beamType = BeamType.SimplySupported(6.0)

        val withoutClass = engine.designBeam(
            beamType = beamType,
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 25.0,
            liveLoad = 15.0,
            width = 250.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertNull(withoutClass.crackWidthCheck)

        val classOne = engine.designBeam(
            beamType = beamType,
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 25.0,
            liveLoad = 15.0,
            width = 250.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            exposureClass = EcpCrackWidth.ExposureClass.CLASS_1
        )
        val cw = classOne.crackWidthCheck
        assertNotNull(cw)
        assertEquals(1, cw!!.exposureClassNumber)
        assertEquals(0.30, cw.allowableWidth, 0.0)
        assertTrue(cw.calculatedWidth > 0.0)
        assertTrue(cw.crackSpacingMm > 0.0)
        assertTrue(cw.codeReference.contains("4-3-2"))

        val classFour = engine.designBeam(
            beamType = beamType,
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 400.0,
            deadLoad = 25.0,
            liveLoad = 15.0,
            width = 250.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            exposureClass = EcpCrackWidth.ExposureClass.CLASS_4
        )
        val cw4 = classFour.crackWidthCheck!!
        assertEquals(4, cw4.exposureClassNumber)
        assertEquals(0.10, cw4.allowableWidth, 0.0)
        assertFalse(cw4.isSafe)
    }
}
