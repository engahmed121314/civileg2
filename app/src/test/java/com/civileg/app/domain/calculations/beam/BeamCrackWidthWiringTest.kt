// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live beam page must not read SAFE over a crack-width check that never ran.
 *
 * These assert states and relationships, not a width: the width this engine computes is not a hand number, so a test
 * that pinned it would be pinning whatever the code prints. What is pinned here is that the check is present, that a
 * missing exposure class is a named not-run rather than a default class, and that the verdict reads the same field the
 * row prints.
 */
class BeamCrackWidthWiringTest {

    // designBeam is an instance method on the engine class (CalculatorEngine.kt:2208), so the test holds an engine the
    // way the rest of the suite does rather than calling it off the type.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(exposure: EcpExposureClass?) = engine.designBeam(
        width = 300.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 400.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
        exposureClass = exposure
    )

    @Test
    fun `a beam with no exposure class entered is not safe and says which check did not run`() {
        val r = design(null)
        val check = r.crackWidthCheck
        assertTrue("the live path must carry a crack-width result", check != null)
        assertNull("a class that was not entered produces no width", check!!.calculatedWidth)
        assertEquals(
            CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED,
            check.notComputed
        )
        assertEquals("no class, no allowable width", 0.0, check.allowableWidth, 0.0)
        assertEquals("the row names the table that gives the limit, not the one that picks the class", "ECP 203 Table 4-12", check.clause)
        assertTrue("and the citation names it too", check.codeReference.contains("Table 4-12"))
        assertFalse("Table 4-11 classifies the surface; it does not set Wkmax", check.codeReference.contains("Table 4-11"))
        assertFalse("a check that did not run cannot read as safe", check.isSafe)
        assertFalse("the verdict reads the check", r.isSafe)
    }

    /**
     * ACI and SBC do not limit a crack width in 24.3: they limit the spacing of the bar closest to the tension face.
     * The row has to be the spacing row, read from the selected code's own table, and it has to run without an
     * exposure class - that input is ECP's, and neither code reads it here.
     */
    private fun designFor(code: DesignCode, exposure: EcpExposureClass?) = engine.designBeam(
        width = 300.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 400.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = code,
        exposureClass = exposure
    )

    @Test
    fun `an SBC beam is judged by Table 24 point 3 point 2 and not by ECP's exposure limit`() {
        val r = designFor(DesignCode.SBC, null)
        val check = r.crackWidthCheck!!
        assertTrue("no exposure class is needed for a spacing rule", check.isComputed)
        assertNull("a spacing rule prints no width", check.calculatedWidth)
        assertTrue("the row carries the spacing the section provides", check.hasSpacing)
        assertTrue(
            "the citation is the code's own table",
            check.clause.startsWith("SBC 304 24.3.2")
        )
        assertFalse("no ECP table is named at an SBC beam", check.codeReference.contains("ECP"))
        assertEquals(
            "the row's verdict is the spacing against the table's limit",
            check.spacingProvidedMm!! <= check.spacingMaxMm!!,
            check.isSafe
        )
    }

    @Test
    fun `an ACI beam is judged by ACI's own table, not by ECP's`() {
        val r = designFor(DesignCode.ACI, null)
        val check = r.crackWidthCheck!!
        assertTrue("no exposure class is needed for a spacing rule", check.isComputed)
        assertTrue(check.hasSpacing)
        assertTrue(check.clause.startsWith("ACI 318 24.3.2"))
        assertFalse("no ECP table is named at an ACI beam", check.codeReference.contains("ECP"))
        assertFalse("the ECP exposure reason is not what an ACI beam reports", check.notComputed == CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED)
    }

    @Test
    fun `an entered exposure class carries its own limit and the verdict reads the computed width`() {
        val r = design(EcpExposureClass.SECOND)
        val check = r.crackWidthCheck
        assertTrue("the live path must carry a crack-width result", check != null)
        assertTrue("an entered class produces a width", check!!.isComputed)
        assertEquals("the limit is the class's own number", 0.20, check.allowableWidth, 0.0)
        assertEquals("the row cites the table the limit comes from", "ECP 203 Table 4-12", check.clause)
        assertTrue("a cracked section under service moment has a positive width", check.calculatedWidth!! > 0.0)
        assertEquals(
            "the row's verdict is the width against the class limit",
            check.calculatedWidth!! <= check.allowableWidth,
            check.isSafe
        )
        assertEquals(
            "the beam verdict carries the same check",
            r.isSafe,
            check.isSafe && r.safetyChecks.all { it.isSafe }
        )
    }
}
