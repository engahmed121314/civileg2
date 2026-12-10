package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The step list is what the sheet's reader checks the numbers against, so its basis has to be the basis the check
 * table prints, and its text has to be text the report's face can actually set.
 *
 * Two defects this pins, both seen on the exported sheet:
 *  - every step cited "ECP 203 §4" while the check table on the next page cited 4-2-1, 4-2-2 and 4-3 for the same
 *    three checks, so the page and the paper named different clauses for one number;
 *  - the deflection step's printed line began with a Greek delta, which the embedded face does not carry, so the
 *    line printed as "  = 0.00 mm vs 0.00 mm" with the symbol missing.
 *
 * What it cannot prove: that the clause is the right one for the check. That is the audit's reading of the code,
 * not something a test can settle; the numbers here are the ones the app already prints elsewhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamReportStepBasisTest {

    // The repository dependency is not on the beam design path; a relaxed mock satisfies the constructor only.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun beam() = engine.designBeam(
        width = 300.0,
        height = 500.0,
        span = 6.0,
        fcu = 30.0,
        fy = 420.0,
        deadLoad = 15.0,
        liveLoad = 10.0,
        preferredDiameter = 16,
        code = DesignCode.ECP
    )

    @Test
    fun `the flexure shear and deflection steps cite the clause the check table prints`() {
        val steps = beam().calculationSteps.associateBy { it.title }
        assertEquals("ECP 203 4-2-1", steps.getValue("Flexural Steel").codeReference)
        assertEquals("ECP 203 4-2-2", steps.getValue("Shear Reinforcement").codeReference)
        assertEquals("ECP 203 4-3", steps.getValue("Deflection").codeReference)
    }

    @Test
    fun `the steps the audit has not named keep the chapter reference`() {
        val steps = beam().calculationSteps.associateBy { it.title }
        listOf("Ultimate Load", "Design Moment", "Design Shear").forEach { title ->
            assertEquals(
                "$title must not carry a clause the register does not hold",
                "ECP 203 §4", steps.getValue(title).codeReference
            )
        }
    }

    /**
     * The sheet prints the step's substituted line and its result, not the bare formula, so those two are the
     * strings the face has to set. The formula line is the screen's, and the screen has a face that carries Greek.
     */
    @Test
    fun `no printed step line carries a Greek letter the report face cannot set`() {
        val greek = Regex("[\\u0370-\\u03FF\\u1F00-\\u1FFF]")
        val offenders = beam().calculationSteps.flatMap { listOf(it.formulaWithValues, it.result) }
            .filter { greek.containsMatchIn(it) }
        assertTrue("a printed step line still carries a Greek letter: $offenders", offenders.isEmpty())
    }
}
