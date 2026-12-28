package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A circular section is designed on its own section, on every code.
 *
 * It used to be refused here, because the equal-area square it was designed as carries more moment than the circle at the
 * same steel and so does not fail safe. The refusal is gone: the capacity comes from the circle's own diagram - the
 * compression segment, the bars on the ring and strain compatibility - and the curve is that same diagram. What this file
 * pins is that the shape designs on every code and that nothing on the result still reports it as refused.
 *
 * The last case is the one that matters for regression: a rectangular section must not be touched by the circular path.
 */
class CircularColumnDesignTest {

    // CalculatorEngine takes a SettingsManager. A relaxed mock is what the rest of this package constructs, so the
    // file uses the same thing rather than inventing a second way of standing the engine up: see
    // CalculatorEngineInputGuardTest:20 and ColumnDesignEntryTest:24 beside this file.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun circular(code: DesignCode = DesignCode.ECP) = engine.designColumn(
        width = 600.0, depth = 600.0, pu = 1500.0, mx = 200.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code, isCircular = true
    )

    @Test
    fun `a circular section is designed on its own section, not as the square of equal area`() {
        val result = circular()
        assertTrue(
            "the shape refusal is gone: ${result.safetyChecks.map { it.name }}",
            result.safetyChecks.none { it.name == "Circular section" }
        )
        assertTrue("a moment capacity is formed at the design load", result.mxCapacity > 0.0)
        assertTrue("the steel behind it is a number", result.astRequiredMm2 > 0.0)
        assertTrue("the curve is drawn, not an empty box", !result.pmCurves.isEmpty)
        // Not the square: a 600 mm square over the 3 m clear height prices 1.08 m3, and the circle prices pi/4 of it.
        assertEquals(Math.PI / 4.0 * 1.08, result.concreteVolume, 1e-6)
    }

    @Test
    fun `every code designs the same circular section, not only the one that was gated`() {
        // The shape used to be gated on the code as well: `isCircular && code == DesignCode.ECP` came back refused
        // while the same column under SBC and ACI was designed on the equal-area square. Pinning every value of the
        // enum, not the two that were wrong, is what stops the next code added from reopening the hole silently - and it
        // is the same reason the case is now asserted as designed on all of them.
        for (code in DesignCode.values()) {
            val result = circular(code)
            assertTrue(
                "$code: no shape refusal is left: ${result.safetyChecks.map { it.name }}",
                result.safetyChecks.none { it.name == "Circular section" }
            )
            assertTrue("$code: a moment capacity is formed", result.mxCapacity > 0.0)
            assertEquals("$code: the circle's own volume", Math.PI / 4.0 * 1.08, result.concreteVolume, 1e-6)
        }
    }

    @Test
    fun `a rectangular section is not caught by the refusal, on any code`() {
        for (code in DesignCode.values()) {
            val result = engine.designColumn(
                width = 400.0, depth = 400.0, pu = 1000.0, mx = 100.0, my = 0.0,
                fcu = 30.0, fy = 420.0, code = code, isCircular = false
            )
            assertNotEquals(
                "$code: the rectangular path must not return the circular refusal",
                "Circular section",
                result.safetyChecks.firstOrNull()?.name
            )
            assertFalse(
                "$code: the rectangular path must not carry the circular basis",
                result.pmCurves.basis.contains("no circular P-M", ignoreCase = true)
            )
        }
    }
}

