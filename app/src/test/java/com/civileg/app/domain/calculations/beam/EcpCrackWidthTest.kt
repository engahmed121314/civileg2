package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The worked case the print form was checked against: 250 x 600, d = 550, 4 dia 16 (804.25 mm2), fcu 30,
 * service moment 135 kN.m, exposure class 1. Every expected number below is hand arithmetic from Eq 4-83 to 4-85,
 * not a reading of what the code printed.
 */
class EcpCrackWidthTest {

    private fun case(exposure: EcpExposureClass?) = EcpCrackWidth.Inputs(
        sectionWidthMm = 250.0,
        sectionDepthMm = 600.0,
        effectiveDepthMm = 550.0,
        steelAreaMm2 = 804.25,
        barDiameterMm = 16.0,
        fcuMpa = 30.0,
        steelGradeMpa = 420.0,
        serviceMomentKnm = 135.0,
        exposureClass = exposure
    )

    @Test
    fun `the worked case matches the hand numbers`() {
        val r = EcpCrackWidth.check(case(EcpExposureClass.FIRST))
        // 1.70 * 112.17 mm * 1.4963e-3
        assertEquals(0.2853, r.calculatedWidth!!, 1e-4)
        assertEquals(0.30, r.allowableWidth, 0.0)
        assertTrue(r.isSafe)
    }

    @Test
    fun `the terms are the ones the sheet prints`() {
        val t = EcpCrackWidth.terms(case(EcpExposureClass.FIRST))
        // Ec = 4400 sqrt(30) = 24099.8, n = 200000 / 24099.8
        assertEquals(8.2988, t.modularRatio, 1e-3)
        assertEquals(146.74, t.neutralAxisMm, 0.01)
        assertEquals(1.3487e9, t.crackedInertiaMm4, 1e6)
        // Mcr = 0.6 sqrt(30) * 4.5e9 / 300 = 49.30 kN.m
        assertEquals(49.30, t.crackingMomentKnm, 0.01)
        assertEquals(334.99, t.steelStressMpa, 0.01)
        assertEquals(122.32, t.crackingSteelStressMpa, 0.01)
        assertEquals(1.4963e-3, t.epsilonSm, 1e-7)
        // Fig 4-24(a): 250 * 2.5 * (600 - 550) = 31250 mm2
        assertEquals(31250.0, t.effectiveTensionAreaMm2, 1e-6)
        assertEquals(0.025736, t.rhoR, 1e-6)
        // 50 + 0.25 * 0.80 * 0.50 * 16 / 0.025736
        assertEquals(112.17, t.spacingSrmMm, 0.01)
        assertFalse(t.uncracked)
    }

    @Test
    fun `the exposure class is the only source of the allowable`() {
        val limits = EcpExposureClass.entries.map { EcpCrackWidth.check(case(it)).allowableWidth }
        assertEquals(listOf(0.30, 0.20, 0.15, 0.10), limits)
        val second = EcpCrackWidth.check(case(EcpExposureClass.SECOND))
        assertEquals("the width does not move with the class", 0.2853, second.calculatedWidth!!, 1e-4)
        assertFalse("0.285 mm against a 0.20 mm limit is a failure", second.isSafe)
    }

    @Test
    fun `a grade above 500 takes Eq 4-71-c, not Eq 4-71-b`() {
        // Eq 4-71-c: fctr = 0.37 sqrt(30) = 2.027 N/mm2, so Mcr = 2.027 x 4.5e9 / 300 = 30.40 kN.m and
        // fsr = 75.43 MPa against 122.32 on the first branch. eps_sm = (334.99/200000)(1 - 0.4 (75.43/334.99)^2)
        // = 1.6070e-3, so w_k = 1.70 x 112.17 x 1.6070e-3 = 0.3064 mm.
        val onSecondBranch = case(EcpExposureClass.FIRST).copy(steelGradeMpa = 600.0)
        val t = EcpCrackWidth.terms(onSecondBranch)
        assertEquals(0.37, t.fctrCoefficient, 0.0)
        assertEquals(2.027, t.fctrMpa, 0.001)
        assertEquals(30.40, t.crackingMomentKnm, 0.01)
        assertEquals(75.43, t.crackingSteelStressMpa, 0.01)
        assertEquals(1.6070e-3, t.epsilonSm, 1e-7)
        val r = EcpCrackWidth.check(onSecondBranch)
        assertEquals(0.3064, r.calculatedWidth!!, 1e-4)
        // 0.3064 mm against the class-1 limit of 0.30 mm fails, where the first branch passed at 0.2853.
        assertFalse("the second branch turns this case into a failure", r.isSafe)
        assertTrue("the first branch passes the same case", EcpCrackWidth.check(case(EcpExposureClass.FIRST)).isSafe)
    }

    @Test
    fun `the branch changes at the print's grade 500 and nowhere else`() {
        assertEquals(0.6, EcpCrackWidth.fctrCoefficient(240.0), 0.0)
        assertEquals(0.6, EcpCrackWidth.fctrCoefficient(420.0), 0.0)
        assertEquals(0.6, EcpCrackWidth.fctrCoefficient(500.0), 0.0)
        assertEquals(0.37, EcpCrackWidth.fctrCoefficient(500.1), 0.0)
        assertEquals(0.37, EcpCrackWidth.fctrCoefficient(600.0), 0.0)
    }

    @Test
    fun `the basis names the branch that produced the number`() {
        assertTrue(EcpCrackWidth.fctrBasis(420.0).contains("Eq 4-71-b"))
        assertTrue(EcpCrackWidth.fctrBasis(600.0).contains("Eq 4-71-c"))
        assertTrue("the grade the branch was read at is named", EcpCrackWidth.fctrBasis(600.0).contains("600"))
        // A caller holding no grade takes the first branch and says so; it never leaves the reader to assume.
        assertTrue(EcpCrackWidth.fctrBasis(null).contains("Eq 4-71-b"))
        assertTrue("the sentence has to say the grade was not entered: " + EcpCrackWidth.fctrBasis(null),
            EcpCrackWidth.fctrBasis(null).contains("no steel grade was entered"))
        assertEquals(
            EcpCrackWidth.fctrBasis(600.0),
            EcpCrackWidth.check(case(EcpExposureClass.FIRST).copy(steelGradeMpa = 600.0)).basis
        )
    }

    @Test
    fun `no exposure class means the check cannot be assessed`() {
        val r = EcpCrackWidth.check(case(null))
        assertNull(r.calculatedWidth)
        assertEquals(CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED, r.notComputed)
        assertEquals("no limit is invented either", 0.0, r.allowableWidth, 0.0)
        assertFalse(r.isSafe)
    }

    @Test
    fun `a section below its cracking moment carries a real zero`() {
        // 40 kN.m is under this section's 49.3 kN.m cracking moment, so there is no crack to measure.
        val r = EcpCrackWidth.check(case(EcpExposureClass.FIRST).copy(serviceMomentKnm = 40.0))
        assertEquals(0.0, r.calculatedWidth!!, 0.0)
        assertTrue(r.isSafe)
    }
}
