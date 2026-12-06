package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The slab page's demand step: the entered spans and area loads become the factored load and the design moment.
 *
 * Entered through CalculatorEngine.designSlab, the function the page calls
 * (SlabViewModel.design -> calculatorEngine.designSlab(...)), on a CalculatorEngine instance the way the
 * page holds one. The engine is built with a relaxed mock for the SettingsManager because this path does
 * not read a setting; that is the same construction SlabFlatCaseReproTest.kt:23 already uses.
 *
 * Units, as the engine takes them: lx and ly in METRES (CalculatorEngine.kt:2335-2337 turns the shorter one
 * into shortSpan by multiplying by 1000), thickness and diameters in millimetres, loads in kN/m2.
 *
 * Hand numbers, ACI 318:
 *   wu = 1.2 x DL + 1.6 x LL = 1.2 x 2.50 + 1.6 x 3.00 = 3.00 + 4.80 = 7.80 kN/m2
 *        (CodeProvisions.forCode(ACI).loadFactorDead = 1.2, loadFactorLive = 1.6)
 *   short span lx = 3.0 m, long span ly = 7.0 m
 *   one way, because ly = 7.0 > 2 x lx = 6.0, so the short direction carries the whole load
 *   Mu = wu x lx^2 / 8 = 7.80 x 9.00 / 8 = 70.20 / 8 = 8.775 kN.m/m
 *
 * Tolerances: the factored load is exact arithmetic and is asserted to 1e-9. The moment is exact to three
 * decimals (8.775) and is asserted to 0.001, the last digit of the hand number. Neither is a margin tuned
 * to the engine.
 *
 * Inputs chosen deliberately: ly = 7.0 m against lx = 3.0 m puts the panel just past the two-way limit
 * (2 x 3.0 = 6.0), so the pin sits on the branch where the moment is pure statics and no coefficient table
 * can satisfy it by accident. The dead and live loads differ, so an engine that applied one factor to both
 * fails the pin. ts = 150 mm is the ACI minimum for a simply supported 3.0 m span (L/20), so the pin does
 * not depend on a thickness refusal.
 */
class SlabDemandHandCheckTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `the one way moment comes from the factored load the page builds`() {
        val r = engine.designSlab(
            lx = 3.0,
            ly = 7.0,
            deadLoad = 2.5,
            liveLoad = 3.0,
            fcu = 30.0,
            fy = 400.0,
            ts = 150.0,
            preferredDiameter = 12,
            code = DesignCode.ACI
        )

        assertEquals(
            "wu = 1.2 x 2.50 + 1.6 x 3.00 = 7.80 kN/m2",
            7.80,
            r.totalLoad,
            1e-9
        )

        assertEquals(
            "Mu = (1.2 x 2.50 + 1.6 x 3.00) x 3.00^2 / 8 = 8.775 kN.m/m",
            8.775,
            r.momentX,
            0.001
        )
    }
}
