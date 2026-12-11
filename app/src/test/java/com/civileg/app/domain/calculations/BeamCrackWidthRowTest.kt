package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.beam.CrackWidthBasis
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The live beam page runs a crack-width check on the service moment, and when it cannot run the result says so and
 * does not read safe. Before this, the page had no crack-width row at all: a beam read SAFE with the check never run.
 */
class BeamCrackWidthRowTest {

    // The repo's own no-Android engine: it throws if any design path reads a setting.
    private val engine = testCalculatorEngine()

    private fun design(customMoment: Double? = null) = engine.designBeam(
        width = 300.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 400.0,
        deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
        customMoment = customMoment
    )

    @Test
    fun `an ordinary beam carries a computed crack width with its basis`() {
        val result = design()
        val crack = result.safetyChecks.first { it.name == "Crack Width" }
        assertFalse("the check ran", crack.notAssessed)
        assertNull("a check that ran has no not-run reason", crack.reason)
        assertEquals(CrackWidthBasis.NOTE, crack.basis)
        assertTrue("a width was produced: ${crack.value}", crack.value > 0.0)
        // The allowable is the check's own limit, not a number invented here: it must be positive and it is printed.
        assertTrue(crack.limit > 0.0)
    }

    @Test
    fun `a custom design moment leaves crack width not run, with its reason, and the beam not safe`() {
        val result = design(customMoment = 200.0)
        val crack = result.safetyChecks.first { it.name == "Crack Width" }
        assertTrue("a check that could not run is not a pass", crack.notAssessed)
        assertNotNull(crack.reason)
        assertNull("a check that did not run carries no basis for a number", crack.basis)
        assertFalse("the verdict refuses safe on a check that did not run", result.isSafe)
    }

    @Test
    fun `the crack row is part of the result's checks, not a note`() {
        val result = design()
        assertEquals(1, result.safetyChecks.count { it.name == "Crack Width" })
    }
}
