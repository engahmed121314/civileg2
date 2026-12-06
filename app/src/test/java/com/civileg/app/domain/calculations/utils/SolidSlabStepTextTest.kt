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
 * Hand check of the factored load on lx 4.0, ly 5.0, DL 2.5, LL 3.0 with the pair CodeProvisions holds today:
 * ECP 1.4 x 2.5 + 1.6 x 3.0 = 8.30 kN/m2, SBC 1.2 x 2.5 + 1.6 x 3.0 = 7.80 kN/m2, ACI 1.2 x 2.5 + 1.6 x 3.0 = 7.80 kN/m2.
 * The step used to print a literal instead: 1.4DL + 1.6LL for ECP and 1.2DL + 1.6LL for every other code.
 *
 * Which pair is right for SBC is in dispute inside this repo (CodeProvisions 1.2/1.6 against
 * SBC301LoadCombinations and the flat-slab engines' 1.4/1.7). These tests therefore pin the step to the object the
 * engine multiplied by and say nothing about which reading the code supports.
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
    fun theSbcStepPrintsThePairItsProvisionHolds() {
        val p = CodeProvisions.forCode(DesignCode.SBC)
        val sbc = steps(DesignCode.SBC).first { it.title == "Factored Load" }
        assertEquals(
            "SBC prints the pair the object holds",
            "wu = %.1fDL + %.1fLL".format(Locale.US, p.loadFactorDead, p.loadFactorLive),
            sbc.formula
        )
        val other = if (p.loadFactorDead == 1.2) 1.4 else 1.2
        assertFalse(
            "the step restates a pair its provision does not hold: ${sbc.formula}",
            sbc.formula.contains("%.1fDL".format(Locale.US, other))
        )
    }

    @Test
    fun theEcpFlexureStepPrintsTheLeverArmTheEngineUsed() {
        val step = steps(DesignCode.ECP).first { it.title == "Main Flexural Steel" }
        // The engine computes As = Mu / (fy/1.15 x z) with z from the K method capped at 0.95d: no fixed j exists.
        assertTrue(step.formula, step.formula.contains("z from the K method"))
        assertFalse(step.formula, step.formula.contains("j·d"))
    }
}
