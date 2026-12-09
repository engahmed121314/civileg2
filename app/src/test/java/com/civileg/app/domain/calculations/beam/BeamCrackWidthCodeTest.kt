package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.BeamDesignEnginePart2
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam's crack width step, one code at a time.
 *
 * The property: the step never prints one code's equation under another code's clause. ECP 203 is the only crack
 * width rule this engine holds, so under ECP the step carries the ECP reference and a width, and under ACI 318 and
 * SBC 304 the step carries no width at all and says in words that the width was not computed and why. The
 * coefficient itself is not asserted here: whether 3.3 or 3.4 is ECP 203's is with the clause audit, and this file
 * would otherwise pin a number nobody has checked against the print.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class BeamCrackWidthCodeTest {

    private fun step(code: DesignCode) = BeamDesignEnginePart2.checkCrackWidth(
        b = 300.0, d = 500.0, span = 5000.0, mu = 120.0, fcu = 28.0, fy = 420.0,
        code = code, asProvided = 1200.0, nADepth = 150.0, es = 200000.0, ec = 30000.0
    )

    @Test
    fun `under ECP the step carries the ECP reference and a width`() {
        val r = step(DesignCode.ECP)
        assertEquals("ECP 203 4-3-2", r.step.codeReference)
        assertTrue("a width is computed and printed", r.step.result.startsWith("wk = "))
        assertTrue("the width is a real number", r.calculated > 0.0)
        assertEquals(0.3, r.allowable, 0.0)
        assertTrue(r.step.status == StepStatus.CHECK_PASS || r.step.status == StepStatus.CHECK_FAIL)
    }

    @Test
    fun `under ACI 318 the step computes no width and says so`() {
        val r = step(DesignCode.ACI)
        assertEquals(0.0, r.calculated, 0.0)
        assertEquals("Crack width not computed under ACI 318", r.step.result)
        assertEquals(StepStatus.INFO, r.step.status)
        assertTrue("the reason names the rule that is not implemented", r.step.formulaWithValues.contains("24.3.2"))
    }

    @Test
    fun `under ACI 318 no width is printed anywhere in the step`() {
        val r = step(DesignCode.ACI)
        assertFalse("formula prints no wk", r.step.formula.contains("wk ="))
        assertFalse("values print no wk", r.step.formulaWithValues.contains("wk ="))
        assertFalse("result prints no wk", r.step.result.contains("wk ="))
    }

    @Test
    fun `under ACI 318 the step does not claim an ACI clause as the source of a computed width`() {
        val r = step(DesignCode.ACI)
        assertFalse("no ACI clause is offered as the equation's source", r.step.codeReference.contains("24.5"))
        assertEquals("no crack width is computed under this code", r.step.codeReference)
    }

    @Test
    fun `under SBC 304 the step computes no width either`() {
        val r = step(DesignCode.SBC)
        assertEquals(0.0, r.calculated, 0.0)
        assertEquals(StepStatus.INFO, r.step.status)
        assertFalse(r.step.result.contains("wk ="))
    }
}
