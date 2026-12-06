package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DeflectionCheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A deflection verdict is printed only for a check that ran.
 *
 * The surface used to print "Check passed? No" whenever there was no calculated deflection, which
 * turned a member nobody checked into a failed one. [deflectionVerdict] is now the single place the
 * verdict is derived, so these cases cover every surface that shows one.
 */
class DeflectionVerdictTest {

    private fun check(
        assessed: Boolean,
        calculated: Double = 5.0,
        isSafe: Boolean = true
    ) = DeflectionCheckResult(
        calculatedDeflection = calculated,
        allowableDeflection = 10.0,
        ratio = calculated / 10.0,
        isSafe = isSafe,
        assessed = assessed,
        message = if (assessed) "" else "no serviceability declaration was entered"
    )

    @Test
    fun `a check that did not run yields no verdict, even though isSafe is false`() {
        assertNull(
            "assessed = false must never print as a failure",
            deflectionVerdict(check(assessed = false, isSafe = false))
        )
    }

    @Test
    fun `a check that did not run yields no verdict even when isSafe is true`() {
        assertNull(deflectionVerdict(check(assessed = false, isSafe = true)))
    }

    @Test
    fun `no calculated deflection yields no verdict`() {
        assertNull(
            "an empty field is not a failure",
            deflectionVerdict(check(assessed = true, calculated = 0.0, isSafe = false))
        )
    }

    @Test
    fun `a check that ran and passed yields true`() {
        assertEquals(true, deflectionVerdict(check(assessed = true, isSafe = true)))
    }

    @Test
    fun `a check that ran and failed yields false`() {
        assertEquals(false, deflectionVerdict(check(assessed = true, isSafe = false)))
    }
}
