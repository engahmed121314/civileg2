package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 4 of the flat-slab page prints the expression the engine sized the column-strip steel with.
 * It printed "As = M / (0.87fy·j·d)" on every code. No flat-slab engine computes that: ECP uses the
 * K-method lever arm z with fs = fy/gamma_s, and ACI/SBC solve the reinforcement ratio from
 * Rn = Mu/(phi b d^2). The expected text is the engine's own constant, so the row cannot drift from
 * the expression that produced the number beside it.
 */
class FlatSlabSteelBasisTest {

    private fun step(code: DesignCode): Pair<FlatSlabResult, CalculationStep> {
        val res = CalculationFactory.getFlatSlabDesign(code).design(FlatSlabInput())
        return res to res.calculationSteps.first { it.stepNumber == 4 }
    }

    @Test fun `ECP column strip steel prints the K-method lever arm it was sized with`() {
        val (res, step) = step(DesignCode.ECP)
        assertEquals(ECPFlatSlab.STEEL_BASIS, step.formula)
        assertEquals(res.columnStripSteelBasis, step.formula)
        assertFalse(step.formula, step.formula.contains("0.87fy"))
    }

    @Test fun `ACI and SBC column strip steel print the ratio from Rn basis`() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val (res, step) = step(code)
            assertEquals("$code", FlatSlab318Core.STEEL_BASIS, step.formula)
            assertEquals("$code", res.columnStripSteelBasis, step.formula)
            assertFalse("$code", step.formula.contains("0.87fy"))
        }
    }

    @Test fun `the row prints the engine's own strip areas and layout, never NaN`() {
        for (code in DesignCode.values()) {
            val (res, step) = step(code)
            val r = res.columnStripTopRebar
            assertEquals(
                "$code",
                "As,req,top = ${"%.0f".format(r.requiredArea)} mm², As,prov = ${"%.0f".format(r.providedArea)} mm²",
                step.formulaWithValues
            )
            assertEquals("$code", "${r.bars}Ø${r.diameter} @ ${r.spacing} mm", step.result)
            assertTrue("$code basis", step.formula.isNotEmpty())
            assertFalse("$code NaN", (step.formula + step.formulaWithValues + step.result).contains("NaN"))
        }
    }
}
