package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover on the tank record is the cover the design ran on, for every code and both plan shapes, so the bar
 * schedule and the DXF sheet cannot print a cover the engine did not choose.
 *
 * The cover in all three tank engines is a constant or a function of fcu only (never of the plan size), so the
 * engine call below may use any plan dimensions: only its coverMm is compared.
 */
class TankSheetCoverTest {
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun run(code: DesignCode, type: CalculatorEngine.TankType) =
        engine.designTank(type, capacity = 50.0, heightM = 3.0, fcu = 30.0, fy = 420.0, code = code)

    @Test
    fun `every engine records a cover, so no caller has to substitute one`() {
        for (c in DesignCode.entries) {
            for (t in listOf(CalculatorEngine.TankType.RECTANGULAR_GROUND, CalculatorEngine.TankType.CIRCULAR_GROUND)) {
                val r = run(c, t)
                assertTrue("${c.name} $t records no cover (coverMm = ${r.coverMm})", r.coverMm > 0.0)
            }
        }
    }

    @Test
    fun `the record carries the engine's own cover, not a substituted default`() {
        for (c in DesignCode.entries) {
            val fromEngine = CalculationFactory.getTankDesign(c).calculateTank(
                length = 4300.0, width = 4300.0, height = 3000.0, waterDepth = 2700.0,
                fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
            ).coverMm
            val recorded = run(c, CalculatorEngine.TankType.RECTANGULAR_GROUND).coverMm
            assertEquals(c.name, fromEngine, recorded, 1e-9)
        }
    }
}
