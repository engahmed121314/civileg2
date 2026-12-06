package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The solid slab's own calculation steps must print the arithmetic behind the number beside them.
 *
 * Hand check of the factored load on lx 4.0, ly 5.0, DL 2.5, LL 3.0: ECP 1.4 x 2.5 + 1.6 x 3.0 = 8.30 kN/m2,
 * SBC 1.4 x 2.5 + 1.7 x 3.0 = 8.60 kN/m2, ACI 1.2 x 2.5 + 1.6 x 3.0 = 7.80 kN/m2. The step used to print
 * 1.2DL + 1.6LL for every non-ECP code, so the SBC page showed 1.2/1.6 above a number computed as 1.4/1.7.
 */
class SolidSlabStepTextTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun steps(code: DesignCode) = engine.designSlab(
        lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = 3.0, fcu = 25.0, fy = 400.0, ts = 150.0,
        preferredDiameter = 12, code = code, exposureClass = 1, deflectionConditionsConfirmed = true
    ).calculationSteps

    @Test
    fun theFactoredLoadStepPrintsTheCombinationItsOwnProvisionApplied() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val p = CodeProvisions.forCode(code)
            val step = steps(code).first { it.title == "Factored Load" }
            assertEquals(
                "$code must print the factors it multiplied by",
                "wu = %.1fDL + %.1fLL".format(Locale.US, p.loadFactorDead, p.loadFactorLive),
                step.formula
            )
        }
    }

    @Test
    fun theSbcStepNeverPrintsTheAciCombination() {
        val sbc = steps(DesignCode.SBC).first { it.title == "Factored Load" }
        assertFalse("SBC printed the ACI combination: ${sbc.formula}", sbc.formula.contains("1.2DL"))
        assertTrue("SBC prints 1.4D + 1.7L: ${sbc.formula}", sbc.formula.contains("1.4DL") && sbc.formula.contains("1.7LL"))
    }

    @Test
    fun theEcpFlexureStepPrintsTheLeverArmTheEngineUsed() {
        val step = steps(DesignCode.ECP).first { it.title == "Main Flexural Steel" }
        // The engine computes As = Mu / (fy/1.15 x z) with z from the K method capped at 0.95d: no fixed j exists.
        assertTrue(step.formula, step.formula.contains("z from the K method"))
        assertFalse(step.formula, step.formula.contains("j·d"))
    }
}
