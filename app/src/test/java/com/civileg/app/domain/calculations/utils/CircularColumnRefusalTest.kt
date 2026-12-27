// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * A circular section has no P-M interaction in this engine, and every circular column used to be designed as the
 * square of equal gross area. That square carries more moment than the circle at the same steel, so the design was not
 * conservative. The engine now refuses at the entry: one check that did not run, carrying the reason, and a curve whose
 * basis says the same thing.
 *
 * The second case is the one that matters for regression: a rectangular section must not be touched by this refusal.
 */
class CircularColumnRefusalTest {

    // CalculatorEngine takes a SettingsManager. A relaxed mock is what the rest of this package constructs, so the
    // file uses the same thing rather than inventing a second way of standing the engine up: see
    // CalculatorEngineInputGuardTest:20 and ColumnDesignEntryTest:24 beside this file.
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun circular(code: DesignCode = DesignCode.ECP) = engine.designColumn(
        width = 600.0, depth = 600.0, pu = 1500.0, mx = 200.0, my = 0.0,
        fcu = 30.0, fy = 420.0, code = code, isCircular = true
    )

    @Test
    fun `a circular section is refused, not designed as a square`() {
        val result = circular()
        assertFalse("a refused section must not come back safe", result.isSafe)
        val check = result.safetyChecks.firstOrNull { it.name == "Circular section" }
        assertNotNull("the refusal must be one of the checks", check)
        assertTrue("the check must read as not assessed", check!!.notAssessed)
        assertTrue(
            "nothing may come back as a passing check on a refused section",
            result.safetyChecks.none { it.isSafe && !it.notAssessed }
        )
        val reason = check.reason.orEmpty()
        assertTrue("the reason must name the circular section: $reason", reason.contains("circular", ignoreCase = true))
        assertTrue(
            "the reason must say the engine has no circular P-M: $reason",
            reason.contains("P-M", ignoreCase = true)
        )
        assertTrue("no curve may be handed downstream", result.pmCurves.isEmpty)
        assertTrue(
            "the curve's basis must carry the same reason",
            result.pmCurves.basis.contains("circular", ignoreCase = true)
        )
    }

    @Test
    fun `every code refuses the same circular section, not only the one that was gated`() {
        // The gate is the shape. It used to be `isCircular && code == DesignCode.ECP`, so the same 600 mm column with
        // the same steel came back designed, with a capacity and a pass, under SBC and ACI - on the equal-area-square
        // path this engine's own comment calls unsafe. A refusal that depends on the chosen code is not a limitation
        // of the engine. Pinning every value of the enum, not the two that were wrong, is what stops the next code
        // added from reopening the hole silently.
        for (code in DesignCode.values()) {
            val result = circular(code)
            assertFalse("$code: a circular section must not come back safe", result.isSafe)
            val check = result.safetyChecks.firstOrNull { it.name == "Circular section" }
            assertNotNull("$code: the refusal must be one of the checks", check)
            assertTrue("$code: the check must read as not assessed", check!!.notAssessed)
            assertEquals("$code: no capacity may be printed", 0.0, result.axialCapacity, 1e-9)
            assertEquals("$code: and no quantity", 0.0, result.concreteVolume, 1e-9)
            val reason = check.reason.orEmpty()
            assertTrue("$code: the reason names the circular section", reason.contains("circular", ignoreCase = true))
            assertTrue("$code: and says the engine cannot form the number", reason.contains("P-M", ignoreCase = true))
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
