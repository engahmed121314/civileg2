package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stirrup row is a callout - count, diameter, spacing - or a sentence saying the count is not stated.
 *
 * It printed "Ø8 @ 200 mm": a diameter and a spacing with no count, which the artifact checker cannot parse and a
 * reader cannot turn into a number of stirrups.
 */
class StrapStirrupCalloutTest {

    private fun result(distanceMm: Double, dia: Double = 8.0, spacing: Double = 200.0) =
        CalculatorEngine.StrapFootingResult(
            code = com.civileg.app.domain.entities.DesignCode.ECP,
            footing1 = CalculatorEngine.FootingResult(
                type = CalculatorEngine.FootingType.ISOLATED, width = 1.0, length = 1.0, thickness = 0.3,
                soilPressure = 0.0, allowablePressure = 0.0,
                reinforcementBottom = CalculatorEngine.ReinforcementBar(),
                isSafe = true, code = com.civileg.app.domain.entities.DesignCode.ECP,
                concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
            ),
            footing2 = CalculatorEngine.FootingResult(
                type = CalculatorEngine.FootingType.ISOLATED, width = 1.0, length = 1.0, thickness = 0.3,
                soilPressure = 0.0, allowablePressure = 0.0,
                reinforcementBottom = CalculatorEngine.ReinforcementBar(),
                isSafe = true, code = com.civileg.app.domain.entities.DesignCode.ECP,
                concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
            ),
            strapBeamWidth = 400.0, strapBeamDepth = 600.0,
            strapTopReinforcement = CalculatorEngine.ReinforcementBar(),
            strapBottomReinforcement = CalculatorEngine.ReinforcementBar(),
            reactions = Pair(0.0, 0.0), isSafe = true, concreteVolume = 0.0, steelWeight = 0.0,
            utilizationRatio = 0.0, stirrupDiaMm = dia, stirrupSpacingMm = spacing, distanceMm = distanceMm
        )

    @Test
    fun `the row carries a count, a diameter and a spacing`() {
        assertEquals("11Ø8 @ 200 mm", StrapFootingReinforcementText.stirrup(result(2000.0)))
        assertEquals("1Ø8 @ 200 mm", StrapFootingReinforcementText.stirrup(result(100.0)))
    }

    @Test
    fun `a design with no span states that instead of counting one stirrup`() {
        val line = StrapFootingReinforcementText.stirrup(result(0.0))
        assertTrue(line!!.contains("count not stated"))
        assertTrue(line.contains("200"))
    }

    @Test
    fun `no stirrup row when the engine recorded none`() {
        assertEquals(null, StrapFootingReinforcementText.stirrup(result(2000.0, dia = 0.0)))
        assertEquals(null, StrapFootingReinforcementText.stirrup(result(2000.0, spacing = 0.0)))
    }
}
