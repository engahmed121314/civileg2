// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The landing steel comes from the ECP lane's landing design (length, width and thickness all required).
 * The old engine-side strip design used length and thickness only, so a landing without a width used to get steel
 * there; it must now get none, which shows the old path is gone.
 */
class StairLandingPathTest {
    private fun engine(): CalculatorEngine {
        val type = Class.forName("sun.misc.Unsafe")
        val field = type.getDeclaredField("theUnsafe").apply { isAccessible = true }
        return type.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), CalculatorEngine::class.java) as CalculatorEngine
    }

    private fun run(width: Double?) = engine().designStaircase(
        CalculatorEngine.StairType.DOUBLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 420.0,
        DesignCode.ECP, 1200.0, StairSupportCondition.UNSPECIFIED, 1500.0, width, 150.0,
        LandingSpanDirection.SHORT_SIDE
    )

    @Test fun `a landing with length width and thickness is designed by the lane`() {
        // The landing steel is the same callout shape as the flight steel, so the label starts with the count rather
        // than with Ø: <bars per metre> Ø<dia> @ <spacing> mm, where the count is the selection's own number
        // (1000 / spacing, the spacing having been derived from the required area).
        assertTrue(
            "landing label is not a bar callout: ${run(1200.0).landingRebar}",
            run(1200.0).landingRebar.matches(Regex("""^\d+ Ø\d+ @ \d+ mm$"""))
        )
    }

    @Test fun `a landing without a width gets no steel from a second path`() {
        assertEquals("", run(null).landingRebar)
    }

    private fun square(sideMm: Double) = engine().designStaircase(
        CalculatorEngine.StairType.DOUBLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 420.0,
        DesignCode.ECP, 1200.0, StairSupportCondition.UNSPECIFIED, sideMm, sideMm, 150.0,
        LandingSpanDirection.SHORT_SIDE
    )

    /** Input-change test: a larger landing carries a larger moment, so its steel changes and its schedule row follows. */
    @Test fun `changing the landing size changes the landing steel and its schedule row`() {
        val small = square(1200.0)
        val large = square(3000.0)
        assertTrue(small.landingRebar != large.landingRebar)
        val rowOf = { r: CalculatorEngine.StairResult ->
            BbsGenerator.generateStairBbs("ST1", r, r.stairWidthMm).first { it.barMark == "05" }
        }
        val a = rowOf(small)
        val b = rowOf(large)
        // The bar is longer on the larger landing (hook + landing length - cover + hook), and its steel weight is larger.
        assertTrue(b.totalLengthPerBar > a.totalLengthPerBar)
        assertTrue(b.totalWeightKg > a.totalWeightKg)
    }
}
