package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A deflection check has three outcomes, and only one of them is a pass.
 *
 * The type used to carry isSafe with a default of true, so a check an engine never ran read as a pass, and the
 * pages that turned a false into "limit exceeded" reported a failure the engine never found. The state is now the
 * single source of truth: PASS, FAIL or NOT_RUN.
 */
class CheckStateTest {

    @Test
    fun `a deflection check that states nothing is not run and not a pass`() {
        val unstated = DeflectionCheckResult()
        assertEquals(CheckState.NOT_RUN, unstated.state)
        assertFalse("a check that did not run must not read as a pass", unstated.isSafe)
    }

    @Test
    fun `pass and fail are the two outcomes of a comparison that ran`() {
        assertEquals(CheckState.PASS, DeflectionCheckResult(state = CheckState.PASS).state)
        assertTrue(DeflectionCheckResult(state = CheckState.PASS).isSafe)
        assertFalse(DeflectionCheckResult(state = CheckState.FAIL).isSafe)
        assertEquals(CheckState.FAIL, CheckState.of(false))
        assertEquals(CheckState.PASS, CheckState.of(true))
    }
}
