package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The underground switch asks one question and the answer reaches the calculation as one row: the buoyancy ratio.
 * No engine adds lateral earth pressure or groundwater, so the result says that in words for every code, and the
 * structural-system string does not claim a soil analysis that does not exist.
 */
class TankUndergroundWaterOnlyTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun run(code: DesignCode, type: CalculatorEngine.TankType) =
        engine.designTank(type, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, code = code)

    private fun CalculatorEngine.TankResult.saysNoEarthPressure() =
        warningsEn.orEmpty().any { it.contains("earth pressure", ignoreCase = true) }

    @Test
    fun `an underground tank says the soil is not in the design, for every code`() {
        for (c in DesignCode.entries) {
            val under = run(c, CalculatorEngine.TankType.UNDERGROUND)
            assertTrue(
                "${c.name}: underground tank does not state that earth pressure and groundwater are not modelled",
                under.saysNoEarthPressure()
            )
            assertTrue(
                "${c.name}: underground tank lost its buoyancy row",
                under.safetyChecks.any { it.name.startsWith("Uplift Safety Factor") }
            )
        }
    }

    @Test
    fun `a ground tank does not carry the underground warning`() {
        for (c in DesignCode.entries) {
            val ground = run(c, CalculatorEngine.TankType.RECTANGULAR_GROUND)
            assertFalse("${c.name}: ground tank carries the underground warning", ground.saysNoEarthPressure())
            assertFalse("${c.name}: ground tank has a buoyancy row", ground.safetyChecks.any { it.name.startsWith("Uplift Safety Factor") })
        }
    }

    @Test
    fun `the structural system string does not claim a soil analysis`() {
        val under = ECPTank().calculateTank(4300.0, 4300.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_UNDERGROUND)
        assertFalse(under.structuralSystem, under.structuralSystem.contains("soil", ignoreCase = true))
        assertTrue(under.structuralSystem.contains("Water Load Only"))
    }
}
