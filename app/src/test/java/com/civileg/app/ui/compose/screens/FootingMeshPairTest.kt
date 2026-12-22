package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The page handed the drawing the main row twice, so the screen drew one mesh where the exported sheet drew two.
 *
 * These assert the pair the drawing is handed, which is where the defect was: the drawing already takes two of
 * everything and steps X and Y separately, so nothing here tests Compose.
 */
class FootingMeshPairTest {

    private fun result(
        barsX: Int = 10,
        barsY: Int = 8,
        barDiameter: Int = 16,
        mainSpacing: Double = 150.0,
        transverse: CalculatorEngine.ReinforcementBar? = null
    ) = CalculatorEngine.FootingResult(
        type = CalculatorEngine.FootingType.ISOLATED,
        width = 2000.0,
        length = 2200.0,
        thickness = 500.0,
        soilPressure = 180.0,
        allowablePressure = 200.0,
        reinforcementBottom = CalculatorEngine.ReinforcementBar(
            numBars = barsX, diameter = barDiameter, spacing = mainSpacing
        ),
        isSafe = true,
        code = DesignCode.ECP,
        concreteVolume = 2.2,
        steelWeight = 180.0,
        cost = 0.0,
        barsX = barsX,
        barsY = barsY,
        barDiameter = barDiameter,
        transverseBottom = transverse
    )

    @Test
    fun `a stated transverse row is the Y mesh, not the main row again`() {
        val pair = footingMeshPair(
            result(transverse = CalculatorEngine.ReinforcementBar(numBars = 12, diameter = 14, spacing = 200.0))
        )
        assertEquals(10, pair.xCount)
        assertEquals(16.0, pair.xDiameterMm, 0.0)
        assertEquals(150.0, pair.xSpacingMm, 0.0)
        assertEquals(12, pair.yCount)
        assertEquals(14.0, pair.yDiameterMm, 0.0)
        assertEquals(200.0, pair.ySpacingMm, 0.0)
        // The defect this exists to stop: one diameter for both directions.
        assertNotEquals(pair.xDiameterMm, pair.yDiameterMm, 0.0)
        assertNotEquals(pair.xSpacingMm, pair.ySpacingMm, 0.0)
    }

    @Test
    fun `a record that states no transverse row keeps the mesh it was built with`() {
        val pair = footingMeshPair(result())
        assertEquals(10, pair.xCount)
        assertEquals(8, pair.yCount)
        assertEquals(16.0, pair.yDiameterMm, 0.0)
        assertEquals(150.0, pair.ySpacingMm, 0.0)
    }

    @Test
    fun `a stated row with no spacing falls back to the main spacing rather than zero`() {
        val pair = footingMeshPair(
            result(transverse = CalculatorEngine.ReinforcementBar(numBars = 12, diameter = 14))
        )
        assertEquals(12, pair.yCount)
        assertEquals(14.0, pair.yDiameterMm, 0.0)
        assertEquals(150.0, pair.ySpacingMm, 0.0)
    }
}
