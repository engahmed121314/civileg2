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
 * The deflection verdict is one of two checks, and only one of them has two numbers to compare.
 *
 * ECP 203, ACI 318 and SBC 304 all check a beam's deflection by a span/depth rule that permits omitting the computed
 * deflection when the ratio is within the tabulated limit. The engines therefore return 0 for the two millimetre
 * fields, and the sheet used to print them: "Deflection 0.00 mm" against "Allowable Deflection 0.00 mm" with the
 * verdict OK. That reads as a comparison that passed when no comparison in millimetres happened, which is the worst
 * thing a sheet can say - a check that did not run, printed as a pass.
 *
 * The surface now prints the check that ran: the Ln/t it compared and the tabulated limit it compared it against. This
 * pins that, and pins that a millimetre comparison is printed only when both millimetre numbers exist.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamDeflectionRowTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The case the page's device artifact exports: 6.0 m span, 300 x 500, DL 15, LL 10, fcu 30, fy 420. */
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
    fun `the deflection row prints the span depth comparison, not two zeros`() {
        val res = beam()
        assertTrue("this case computes no deflection in millimetres, or the branch below is the wrong one",
            res.deflection == 0.0 && res.allowableDeflection == 0.0)
        val row = res.safetyChecks.first { it.name.startsWith("Deflection") }
        assertEquals("the row is the span/depth check", "Ln/t", row.unit)
        assertTrue("the ratio is the span/depth ratio it compared: ${row.value}", row.value > 0.0)
        assertTrue("the tabulated limit is printed beside it: ${row.limit}", row.limit > 0.0)
        assertFalse("a check that ran is not marked as one that did not", row.notAssessed)
        assertTrue("the reason names the clause and the two numbers: ${row.reason}",
            row.reason.orEmpty().contains("Ln/t ="))
    }

    @Test
    fun `step six never prints a millimetre comparison the engine did not make`() {
        val step = beam().calculationSteps.first { it.title == "Deflection" }
        assertFalse("two zeros must not print as a comparison: ${step.formulaWithValues}",
            step.formulaWithValues.contains("0.00 mm vs 0.00 mm"))
        assertFalse("the verdict is not a bare OK: ${step.result}", step.result == "OK")
        assertTrue("the printed line is the span/depth comparison that ran: ${step.formulaWithValues}",
            step.formulaWithValues.contains("Ln/t"))
    }
}
