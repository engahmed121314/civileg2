package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A design the engine refused carries no quantity.
 *
 * The beam takeoff weighs what the drawing shows, and the BOQ bills what the takeoff weighs. When the flexural design
 * is refused - the section cannot take the moment as drawn - the engine still holds the bars it tried, so a schedule
 * built from the result would list them and the BOQ would bill a member that does not exist. The quantity layer
 * refuses a result whose notAssessedReason is set, and the page prints the engine's reason in its place.
 */
class BeamRefusedDesignQuantityTest {

    private fun beamResult(notAssessedReason: String?) = CalculatorEngine.BeamResult(
        width = 250.0, depth = 300.0, span = 6.0,
        concreteVolume = 0.45, steelWeight = 120.0,
        notAssessedReason = notAssessedReason
    )

    @Test
    fun aRefusedDesignHasNoBoqRows() {
        val rows = BoqEstimator.beamRows(beamResult("the section is too small for this moment"))
        assertTrue("a refused design was billed: ${rows.map { it.description }}", rows.isEmpty())
    }

    @Test
    fun aDesignedBeamStillHasItsRows() {
        val rows = BoqEstimator.beamRows(beamResult(null))
        assertFalse("a designed beam lost its BOQ rows", rows.isEmpty())
        val steel = rows.first { it.description.contains("Reinforcement") }
        assertEquals("a designed beam must still carry its steel weight", 120.0, steel.quantity, 1e-9)
    }
}
