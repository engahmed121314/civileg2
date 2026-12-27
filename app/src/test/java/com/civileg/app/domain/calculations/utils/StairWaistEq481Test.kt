// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The adopted ECP waist is the smallest 10 mm multiple with Ln/t <= 25 / (0.40 + fy/700)
 * (Table 4-10 with Eq 4-81, note b: the table value is DIVIDED by the factor), so
 * t = span x (0.40 + fy/700) / 25. A higher fy needs a thicker waist, never a thinner one.
 * Hand values, span 4.0 m: fy 420 -> 4000 x 1.0 / 25 = 160.0 -> 160;
 * fy 360 -> 4000 x 0.914286 / 25 = 146.3 -> 150; fy 500 -> 4000 x 1.114286 / 25 = 178.3 -> 180.
 */
class StairWaistEq481Test {
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun waist(fy: Double) = engine().designStaircase(
        CalculatorEngine.StairType.SINGLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, fy,
        DesignCode.ECP, 1400.0, StairSupportCondition.UNSPECIFIED, null, null, null
    ).thickness

    @Test fun `waist follows span x factor over 25`() {
        assertEquals(160.0, waist(420.0), 1e-9)
        assertEquals(150.0, waist(360.0), 1e-9)
        assertEquals(180.0, waist(500.0), 1e-9)
    }

    @Test fun `higher fy is never thinner`() {
        assertEquals(true, waist(500.0) > waist(420.0))
        assertEquals(true, waist(420.0) > waist(360.0))
    }
}
