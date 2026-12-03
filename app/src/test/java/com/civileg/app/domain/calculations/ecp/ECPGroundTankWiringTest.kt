package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * CalculatorEngine wiring of the rested/underground rectangular tank method (the tank design notes):
 * the PDF "Design Moment" row is 1.5 x the working support moment (the notes' ultimate factor),
 * and the Water Pressure step names gamma_w = 10 kN/m3 (the notes' loads).
 *
 * Hand values: capacity 92.5 m3, H 4.0 -> side 5.0 m, hW 3.7 m; the strip method gives
 * M_ba = 11.78 kN.m/m (hand_check_ground_engine.py), so mu = 1.5 x 11.78 = 17.67.
 * The elevated path keeps the 1.4 fluid factor (ECP 203-2025 Eq 3-3, printed):
 * capacity 67.5 m3, H 3.0 -> side 5.0 m, hW 2.7 m; M = 9.81*2.7^3/6 = 32.18, mu = 1.4 x 32.18 = 45.05.
 */
class ECPGroundTankWiringTest {

    private val eng = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test fun designMomentIsOneAndHalfTimesWorkingForTheNotesMethod() {
        val g = eng.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0)
        assertEquals(17.67, g.mu, 0.05)   // 1.5 x 11.78 (working M_ba, the tank design notes)
        val u = eng.designTank(CalculatorEngine.TankType.UNDERGROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0)
        assertEquals(17.67, u.mu, 0.05)
    }

    @Test fun waterPressureStepNamesTheNotesUnitWeight() {
        val g = eng.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0)
        val pressureStep = g.calculationSteps.first { it.title == "Water Pressure" }
        assertTrue(pressureStep.formulaWithValues.startsWith("p = 10 ×"))
        assertEquals("37.0 kN/m²", pressureStep.result)   // 10 x 3.7 (the tank design notes' gamma_w)
    }

    @Test fun siteInputsDriveBearingAndUpliftRows() {
        // capacity 92.5, H 4.0 -> side 5.0, hW 3.7: f_gross = 70.65 kN/m2; uplift with GWT at 3.0 m:
        // empty weight (tf 450, tw 300) / buoyancy over 1.0 m = 941.25/250 = 3.765 (hand_check_ground_engine.py)
        val g = eng.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0, allowableBearing = 100.0)
        val bearing = g.safetyChecks.first { it.name == "Soil Bearing (user input)" }
        assertEquals(70.65, bearing.value, 0.01)
        assertEquals(100.0, bearing.limit, 1e-9)
        assertTrue(bearing.isSafe)
        val u = eng.designTank(CalculatorEngine.TankType.UNDERGROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0, gwtDepthM = 3.0)
        val uplift = u.safetyChecks.first { it.name == "Uplift, empty tank (user GWT)" }
        assertEquals(3.765, uplift.value, 0.01)
        assertEquals(1.5, uplift.limit, 1e-9)
        assertTrue(uplift.isSafe)
        // unsupplied inputs: no rows (user-input-driven, nothing invented)
        val bare = eng.designTank(CalculatorEngine.TankType.UNDERGROUND, capacity = 92.5, heightM = 4.0, fcu = 25.0, fy = 360.0)
        assertTrue(bare.safetyChecks.none { it.name.contains("Soil Bearing") })
        assertTrue(bare.safetyChecks.none { it.name.contains("Uplift") })
    }

    @Test fun elevatedPathKeepsTheOnePointFourFluidFactor() {
        val e = eng.designTank(CalculatorEngine.TankType.RECTANGULAR_ELEVATED, capacity = 67.5, heightM = 3.0, fcu = 30.0, fy = 420.0)
        assertEquals(45.05, e.mu, 0.05)   // 1.4 x 32.18 (ECP 203-2025 Eq 3-3, printed)
        val pressureStep = e.calculationSteps.first { it.title == "Water Pressure" }
        assertTrue(pressureStep.formulaWithValues.startsWith("p = 9.81 ×"))
    }
}
