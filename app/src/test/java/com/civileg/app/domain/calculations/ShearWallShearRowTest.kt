package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 4 of the shear wall page prints the engine's own wall shear check, or nothing numeric.
 * Engines set shearCapacity to NaN on purpose; the sourced comparison lives in safetyChecks
 * (ECP Eq 6-65 stress in N/mm2, SBC/ACI 11.5.4 force in kN). No hand value is pinned: the row must equal that check.
 */
class ShearWallShearRowTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun row(code: DesignCode, input: ShearWallInput) =
        engine.designShearWall(input, code).let { r -> r to r.calculationSteps.first { it.stepNumber == 4 } }

    @Test fun `ordinary SBC wall prints its own check, value, limit and unit`() {
        val (res, step) = row(DesignCode.SBC, ShearWallInput())
        val c = res.safetyChecks.first { it.name.startsWith("Wall shear") }
        assertEquals(c.name, step.formula)
        assertEquals("${"%.3f".format(c.value)} vs ${"%.3f".format(c.limit)} ${c.unit}", step.formulaWithValues)
        assertEquals(c.unit, step.unit)
        assertEquals(if (c.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL, step.status)
    }

    @Test fun `ductile ECP wall with d prints the Eq 6-65 stress row in N per mm2`() {
        val (res, step) = row(DesignCode.ECP, ShearWallInput(wallType = WallType.SPECIAL, shearDepth = 3200.0))
        val c = res.safetyChecks.first { it.name.contains("Eq 6-65") }
        assertEquals(c.name, step.formula)
        assertEquals("N/mm2", step.unit)
    }

    @Test fun `a wall with no shear comparison prints no number and no verdict`() {
        for ((code, input) in listOf(
            DesignCode.ECP to ShearWallInput(),
            DesignCode.SBC to ShearWallInput(wallType = WallType.SPECIAL)
        )) {
            val (res, step) = row(code, input)
            if (res.safetyChecks.any { it.name.startsWith("Wall shear") }) continue
            assertEquals("$code", StepStatus.WARNING, step.status)
            assertFalse("$code: ${step.result}", step.result.contains("OK") || step.result.contains("Increase"))
            assertTrue(step.formulaWithValues, step.formulaWithValues.contains("no shear comparison"))
        }
    }

    @Test fun `NaN never prints`() {
        for (code in DesignCode.values()) for (t in WallType.values()) {
            val (_, s) = row(code, ShearWallInput(wallType = t))
            assertFalse("$code $t", (s.formula + s.formulaWithValues + s.result).contains("NaN"))
        }
    }
}
