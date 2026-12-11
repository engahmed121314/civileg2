package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live beam path runs the ECP crack-width check, and says so when it cannot.
 *
 * The hand case is worked by hand and not read off the code: a 250 x 600 beam, d = 544 mm, 4 bars of 16 mm
 * (As = 804 mm2), fcu = 30 N/mm2, service moment 129.375 kN.m (28.75 kN/m over 6.0 m simply supported), exposure
 * class second, Table 4-12 limit 0.20 mm. The printed terms give x = 145.79 mm, Icr = 1.3163e9 mm4, fs = 324.82
 * N/mm2, eps_sm = 1.4354e-3, s_rm = 119.7 mm, and w_k = 1.70 x 119.7 x 1.4354e-3 = 0.292 mm, which exceeds the
 * limit: the check fails on this beam and the page must say so.
 */
class BeamCrackWidthWiringTest {

    private val inputs = EcpCrackWidth.Inputs(
        sectionWidthMm = 250.0,
        sectionDepthMm = 600.0,
        effectiveDepthMm = 544.0,
        steelAreaMm2 = 804.0,
        barDiameterMm = 16.0,
        fcuMpa = 30.0,
        serviceMomentKnm = 129.375,
        exposureClass = EcpExposureClass.SECOND
    )

    @Test
    fun theHandCaseFailsTheSecondClassLimit() {
        val r = EcpCrackWidth.check(inputs)
        assertTrue(r.isComputed)
        assertEquals(0.292, r.calculatedWidth!!, 0.001)
        assertEquals(0.20, r.allowableWidth, 1e-9)
        assertFalse("0.292 mm exceeds the 0.20 mm limit", r.isSafe)
    }

    @Test
    fun noClassIsNotTheMildestClass() {
        val r = EcpCrackWidth.check(inputs.copy(exposureClass = null))
        assertNull(r.calculatedWidth)
        assertEquals(CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED, r.notComputed)
        assertEquals(0.0, r.allowableWidth, 1e-9)
        assertFalse(r.isSafe)
    }

    @Test
    fun theLivePathCarriesTheCheck() {
        val withClass = testCalculatorEngine().designBeam(
            width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
            deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
            exposureClass = EcpExposureClass.SECOND
        )
        assertNotNull(withClass.crackWidthCheck)
        assertTrue("the service moment is not zero on this beam", withClass.crackWidthCheck!!.isComputed)

        val withoutClass = testCalculatorEngine().designBeam(
            width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
            deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals(
            CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED,
            withoutClass.crackWidthCheck?.notComputed
        )
        assertFalse(withoutClass.crackWidthCheck!!.isSafe)
    }

    @Test
    fun aRecordSavedBeforeTheFieldStillConstructs() {
        // Every parameter defaulted keeps the no-arg constructor the saved records are read through.
        val old = CalculatorEngine.BeamResult()
        assertNull(old.crackWidthCheck)
    }
}
