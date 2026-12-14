package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The row the card prints, not the row the engine keeps.
 *
 * The beam card iterates CalculatorEngine.BeamResult.safetyChecks, which is a list of DesignSafetyCheck - a different
 * type from the engine's own SafetyCheckItem row. A fix that populated the engine's row and left this one silent
 * compiled green and printed nothing, which is why this test reads the card's list. It fails if the card's crack row
 * loses the not-run state, whatever the engine's row says.
 */
class BeamCrackRowOnTheCardTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(exposure: EcpExposureClass?) = engine.designBeam(
        width = 300.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 400.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
        exposureClass = exposure
    )

    private fun crackRow(exposure: EcpExposureClass?) =
        design(exposure).safetyChecks.firstOrNull { it.name == "Crack Width" }

    @Test
    fun withNoClassEnteredTheCardCarriesTheReasonAndDoesNotPass() {
        val row = crackRow(null)
        assertNotNull("the card's list must carry the crack row, not only the engine's", row)
        assertTrue("a check that produced no width is not assessed on the card", row!!.notAssessed)
        assertFalse("and it is not a pass", row.isSafe)
        assertEquals(
            "the card carries the reason as the enum, so it can render either language",
            CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED, row.notComputedReason
        )
    }

    @Test
    fun withAClassEnteredTheCardCarriesTheNumberAndItsVerdict() {
        val row = crackRow(EcpExposureClass.SECOND)
        assertNotNull(row)
        assertFalse("a computed row is not a not-run row", row!!.notAssessed)
        assertNull("and it carries no reason", row.notComputedReason)
        assertTrue("it carries a width", row.value > 0.0)
        assertTrue("against a positive allowable", row.limit > 0.0)
        assertEquals("and its verdict follows those two numbers", row.value <= row.limit, row.isSafe)
    }

    @Test
    fun theOverallVerdictCannotReadSafeWhileTheCrackCheckDidNotRun() {
        val r = design(null)
        assertFalse("no exposure class means no crack width, so the design is not safe", r.isSafe)
    }
}
