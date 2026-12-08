package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refusal is read by an engineer, not by a compiler.
 *
 * An empty or non-numeric field parses to NaN, so every guard on a screen that hands it the parse result used to
 * answer "must be finite and positive, got NaN": correct, and useless to the person looking at the form. The
 * message must name the field, say what it needs, and never print NaN, Infinity or a type name.
 */
class InputGuardMessageTest {

    private fun refusal(block: () -> Unit): String {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return e.message.orEmpty()
        }
        throw AssertionError("the guard did not refuse")
    }

    @Test
    fun `an empty field is named and reported as required, not as NaN`() {
        val m = refusal { InputGuard.positive("buildingHeight", Double.NaN) }
        assertTrue(m, m.contains("buildingHeight"))
        assertTrue(m, m.contains("required"))
        assertFalse("the message must not print NaN: $m", m.contains("NaN", ignoreCase = false))
        assertTrue("the message is bilingual: $m", m.contains("يجب إدخال"))
    }

    @Test
    fun `an infinite value is not printed as Infinity`() {
        val m = refusal { InputGuard.positive("topographyFactor", Double.POSITIVE_INFINITY) }
        assertTrue(m, m.contains("topographyFactor"))
        assertFalse("the message must not print Infinity: $m", m.contains("Infinity"))
        assertFalse(m, m.contains("Double"))
    }

    @Test
    fun `a finite refusal still shows the number the engineer typed`() {
        val m = refusal { InputGuard.positive("dampingRatio", -2.5) }
        assertTrue(m, m.contains("dampingRatio"))
        assertTrue(m, m.contains("-2.5"))
        assertTrue(m, m.contains("greater than zero"))
    }

    @Test
    fun `a range refusal names the range and the value`() {
        val m = refusal { InputGuard.inRange("dampingRatio", 0.5, 0.001, 0.1) }
        assertTrue(m, m.contains("dampingRatio") && m.contains("0.001") && m.contains("0.1") && m.contains("0.5"))
        val empty = refusal { InputGuard.inRange("dampingRatio", Double.NaN, 0.001, 0.1) }
        assertTrue(empty, empty.contains("required"))
        assertFalse("the message must not print NaN: $empty", empty.contains("NaN"))
    }

    @Test
    fun `a computed intermediate that is not a number is described, never printed`() {
        val nan = refusal { InputGuard.finite("combinedUtilization", Double.NaN) }
        assertFalse("the message must not print NaN: $nan", nan.contains("NaN"))
        assertTrue(nan, nan.contains("combinedUtilization") && nan.contains("not a number"))
        val inf = refusal { InputGuard.finite("combinedUtilization", Double.NEGATIVE_INFINITY) }
        assertFalse("the message must not print Infinity: $inf", inf.contains("Infinity"))
        assertTrue(inf, inf.contains("not a finite number"))
    }

    @Test
    fun `a non-negative refusal keeps zero legal`() {
        assertTrue(InputGuard.nonNegative("roofSlope", 0.0) == 0.0)
        val m = refusal { InputGuard.nonNegative("roofSlope", -1.0) }
        assertTrue(m, m.contains("roofSlope") && m.contains("-1") && m.contains("zero or greater"))
    }
}
