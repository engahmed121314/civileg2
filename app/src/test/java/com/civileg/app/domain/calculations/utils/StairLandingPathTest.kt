package com.civileg.app.domain.calculations.utils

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
        CalculatorEngine.StairType.DOUBLE_FLIGHT, 4.0, 150.0, 300.0, 5.0, 4.0, 25.0, 420.0, 12,
        DesignCode.ECP, 1200.0, StairSupportCondition.UNSPECIFIED, 1500.0, width, 150.0
    )

    @Test fun `a landing with length width and thickness is designed by the lane`() {
        assertTrue(run(1200.0).landingRebar.startsWith("Ø"))
    }

    @Test fun `a landing without a width gets no steel from a second path`() {
        assertEquals("", run(null).landingRebar)
    }
}
