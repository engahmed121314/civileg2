package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.EcpCrackWidth
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's crack width is the ECP 203 4-6-2 print form, on the inputs the clause reads.
 *
 * Both numbers are worked by hand from the printed terms, not read off the code. Section 250 x 600, d = 544 mm,
 * 4 bars of 16 mm (As = 804 mm2), fcu = 30 N/mm2, exposure class second (Table 4-12 limit 0.20 mm):
 * x = 145.79 mm, Icr = 1.3163e9 mm4, n = 8.2988, Mcr = 49.30 kN.m, fsr = 123.76 N/mm2, s_rm = 119.7 mm.
 *
 * At a service moment of 129.375 kN.m: fs = 324.82, eps_sm = 1.4354e-3, w_k = 1.70 x 119.7 x 1.4354e-3 = 0.292 mm,
 * which exceeds 0.20 and fails. At 60 kN.m: fs = 150.64, eps_sm = 3.4647e-4, w_k = 0.0705 mm, which passes.
 * The same row must do both, so the tool is shown failing and passing rather than only one.
 */
class RebarToolCrackWidthTest {

    private fun check(serviceMomentKnm: Double, cls: EcpExposureClass? = EcpExposureClass.SECOND) =
        EcpCrackWidth.check(
            EcpCrackWidth.Inputs(
                sectionWidthMm = 250.0,
                sectionDepthMm = 600.0,
                effectiveDepthMm = 544.0,
                steelAreaMm2 = 804.0,
                barDiameterMm = 16.0,
                fcuMpa = 30.0,
                // The tool's crack tab holds no steel grade: Eq 4-71-b's first branch, stated on the result.
                steelGradeMpa = null,
                serviceMomentKnm = serviceMomentKnm,
                exposureClass = cls
            )
        )

    @Test
    fun theHeavyMomentFailsTheSecondClassLimit() {
        val r = check(129.375)
        assertTrue(r.isComputed)
        assertEquals(0.292, r.calculatedWidth!!, 0.002)
        assertEquals(0.20, r.allowableWidth, 1e-9)
        assertFalse(r.isSafe)
    }

    @Test
    fun theLightMomentPassesTheSameLimit() {
        val r = check(60.0)
        assertTrue(r.isComputed)
        assertEquals(0.0705, r.calculatedWidth!!, 0.002)
        assertEquals(0.20, r.allowableWidth, 1e-9)
        assertTrue(r.isSafe)
    }

    @Test
    fun theResultStatesTheBranchItReadTheStressAt() {
        // No grade on this tab, so the width is read at Eq 4-71-b's first branch and the sentence says why.
        val r = check(129.375)
        assertTrue(r.basis.contains("Eq 4-71-b"))
        assertTrue("the reader is told the grade was not entered: ${r.basis}", r.basis.contains("no steel grade was entered"))
    }

    @Test
    fun theLimitIsTheClassNotAChoice() {
        assertEquals(0.30, check(129.375, EcpExposureClass.FIRST).allowableWidth, 1e-9)
        assertEquals(0.10, check(129.375, EcpExposureClass.FOURTH).allowableWidth, 1e-9)
    }
}
