package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The retaining wall's stem moment, pinned to a hand number rather than to the engine it feeds.
 *
 * The stem moment is the input to the stem steel, the shear row and the anchorage row below it, so reading it back off
 * the engine proves only that the engine agrees with itself.
 *
 * 3.00 m wall, soil 18.00 kN/m3, friction 30 degrees, surcharge 10.00 kN/m2, ECP (live factor 1.6):
 *   Ka    = tan^2(45 - 30/2) = 1/3
 *   the app derives the base thickness max(0.1 x H, 0.35) = 0.35 m, and the stem is measured from the top of the base:
 *   stemH = 3.00 - 0.35 = 2.65 m
 *   the water table it assumes is H + 1.0 = 4.00 m, below the base, so the dry-stem expression is the one that runs:
 *   Mu    = 1.6 x (Ka x 18.00 x 2.65^3 / 6 + Ka x 10.00 x 2.65^2 / 2)
 *         = 1.6 x (18.609625 + 11.7041667) = 1.6 x 30.3137917 = 48.502 kN.m/m
 */
class RetainingWallDemandStepHandNumbersTest {

    private val engine = testCalculatorEngine()

    private fun design() = engine.designRetainingWall(
        height = 3.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 360.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun `the earth pressure step prints the hand coefficient`() {
        val step = design().calculationSteps.first { it.stepNumber == 1 }
        // 1/3 to three decimals, and the line carries the angle it was taken at.
        assertEquals("ka = tan²(45° - 30°/2) = 0.333", step.formulaWithValues)
        assertEquals("ka = 0.333", step.result)
    }

    @Test
    fun `the stem moment step prints the hand moment`() {
        val step = design().calculationSteps.first { it.stepNumber == 2 }
        assertEquals("Mu = ka·γs·H³/6 + ks·q·H²/2", step.formula)
        assertEquals("Mu = 48.5 kN·m/m", step.formulaWithValues)
        assertEquals("48.5 kN·m/m", step.result)
    }
}
