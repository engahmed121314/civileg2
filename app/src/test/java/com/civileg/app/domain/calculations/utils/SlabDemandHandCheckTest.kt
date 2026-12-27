// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The slab page's demand step: the entered spans and area loads become the design moment.
 *
 * Entered through CalculatorEngine.designSlab, the function the page calls
 * (SlabViewModel.design -> calculatorEngine.designSlab(...)), so the factored load and the moment
 * are the ones the page actually designs to.
 *
 * designSlab is an instance method on a class whose only dependency is SettingsManager, and the
 * page reaches it through an injected instance. This test does the same rather than pretending the
 * function is static: the engine is built with a relaxed mock of the settings manager, which is the
 * pattern the other engine tests in this suite already use, and the demand step reads nothing from
 * it.
 *
 * Hand numbers, ACI 318:
 *   wu = 1.2 x DL + 1.6 x LL = 1.2 x 2.50 + 1.6 x 3.00 = 3.00 + 4.80 = 7.80 kN/m2
 *        (CodeProvisions.forCode(ACI).loadFactorDead = 1.2, loadFactorLive = 1.6)
 *   short span lx = 3000 mm = 3.00 m, long span ly = 7000 mm = 7.00 m
 *   one way, because ly = 7.00 > 2 x lx = 6.00, so the short direction carries the whole load
 *   Mu = wu x lx^2 / 8 = 7.80 x 9.00 / 8 = 70.20 / 8 = 8.775 kN.m/m
 *
 * Tolerance 0.001: the hand number is exact to three decimals (8.775), so 0.001 is the last digit
 * of the arithmetic, not a margin tuned to the engine.
 *
 * Inputs chosen deliberately: ly = 7000 against lx = 3000 puts the panel just past the two-way
 * limit (2 x 3000 = 6000), so the pin sits on the one-way branch where the moment is pure statics
 * and cannot be satisfied by a coefficient table; the dead and live loads are different from each
 * other so a page that applies one factor to both fails; ts = 150 mm is the ACI minimum for a
 * simply supported 3.0 m span (L/20), so the pin does not depend on a thickness refusal.
 */
class SlabDemandHandCheckTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `the one way moment comes from the factored load the page builds`() {
        val r = engine.designSlab(
            lxM = 3000.0,
            lyM = 7000.0,
            deadLoad = 2.5,
            liveLoad = 3.0,
            fcu = 30.0,
            fy = 400.0,
            ts = 150.0,
            preferredDiameter = 12,
            code = DesignCode.ACI
        )

        // The engine reports momentX in N.mm and the hand number is in kN.m, so the engine value is
        // converted once, here, rather than the hand number being scaled to match it.
        assertEquals(
            "Mu = (1.2 x 2.50 + 1.6 x 3.00) x 3.00^2 / 8 = 8.775 kN.m/m, engine momentX = %.3f kN.m/m".format(r.momentX / 1_000_000.0),
            8.775,
            r.momentX / 1_000_000.0,
            0.001
        )
    }
}
