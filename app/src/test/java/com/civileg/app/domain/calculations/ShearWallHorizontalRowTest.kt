package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 5 of the shear wall page prints the expression the engine sized the horizontal steel with, plus the
 * required and provided area per metre of wall height. The retired row printed "Ash = Vs·s / (fy·d)" on every
 * code and wall type, which no engine computes, and labelled a per-metre area as mm².
 *
 * The expected basis is the engine's own constant, so the row cannot drift from the expression that produced
 * the number beside it.
 */
class ShearWallHorizontalRowTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun row(code: DesignCode, input: ShearWallInput) =
        engine.designShearWall(input, code).let { r -> r to r.calculationSteps.first { it.stepNumber == 5 } }

    @Test fun `ordinary SBC wall prints the Vs form it sized the bars with`() {
        val (res, step) = row(DesignCode.SBC, ShearWallInput())
        assertEquals(SBCShearWall.HORZ_BASIS_VS, step.formula)
        assertEquals(res.horizontalBasis, step.formula)
        assertTrue(step.formula, step.formula.contains("Vs,req"))
    }

    @Test fun `special SBC and ACI walls print the 18_10_4_1 stress form`() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val (res, step) = row(code, ShearWallInput(wallType = WallType.SPECIAL))
            assertEquals("$code", SBCShearWall.HORZ_BASIS_STRESS, step.formula)
            assertEquals("$code", res.horizontalBasis, step.formula)
        }
    }

    @Test fun `ECP ductile wall whose Eq 6-65 check sized the steel prints the ratio form`() {
        // qu = 1.25 x 800e3 / (300 x 3200) = 1.0417 N/mm2; cap = 0.55 x sqrt(30 / 1.5) = 2.4597 N/mm2.
        // qu is inside the cap, so mu_req sizes the steel and the ratio form is the basis.
        val (res, step) = row(DesignCode.ECP, ShearWallInput(wallType = WallType.SPECIAL, shearDepth = 3200.0))
        assertEquals(ECPShearWall.HORZ_BASIS_RATIO, step.formula)
        assertEquals(res.horizontalBasis, step.formula)
    }

    @Test fun `ECP wall the shear check did not size prints the minimum ratio only`() {
        // No effective depth entered (check does not run), and an ordinary wall (no shear clause): in both
        // cases the minimum ratio alone fixes the layout, and the row must say so rather than imply shear sizing.
        for (input in listOf(ShearWallInput(), ShearWallInput(wallType = WallType.SPECIAL))) {
            val (res, step) = row(DesignCode.ECP, input)
            assertEquals(ECPShearWall.HORZ_BASIS_MIN, step.formula)
            assertEquals(res.horizontalBasis, step.formula)
        }
    }

    @Test fun `the row prints the required and provided area per metre, never a total and never NaN`() {
        for (code in DesignCode.values()) for (t in WallType.values()) {
            val (res, step) = row(code, ShearWallInput(wallType = t))
            val r = res.horizontalReinforcement
            assertEquals("$code $t unit", "mm²/m", step.unit)
            assertEquals(
                "$code $t",
                "Ash req = ${"%.0f".format(r.requiredArea)} mm²/m → ${r.barString}, provided ${"%.0f".format(r.providedArea)} mm²/m",
                step.formulaWithValues
            )
            assertEquals("$code $t", r.barString, step.result)
            assertTrue("$code $t basis", step.formula.isNotEmpty())
            assertFalse("$code $t NaN", (step.formula + step.formulaWithValues + step.result).contains("NaN"))
        }
    }
}
