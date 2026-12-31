package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.base.BeamSteelBasis
import com.civileg.app.domain.calculations.base.TankSteelBasis
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What each element's factory puts on the summary, so the sheet and the BOQ describe one figure one way.
 *
 * The basis sentences are asserted against the basis objects themselves, never against a copy of their text.
 */
class SheetSteelBasisFactoryTest {

    @Test
    fun `the tank's schedule figure is issued as a quantity`() {
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            length = 4.0, width = 3.0, height = 2.5,
            wallThickness = 0.25, baseThickness = 0.30,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 1200.0, cost = 0.0,
            code = DesignCode.ECP, steelFromSchedule = true
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.SCHEDULE_NOTE, summary.steelBasis)
        assertTrue(summary.steelIsQuantity)
        assertEquals(1200.0, summary.steelWeight, 0.0)
    }

    @Test
    fun `a circular tank says the page cannot schedule it, not that the steel is zero`() {
        // The circular tank issues no schedule. The sheet must print no weight rather than a ratio standing in for a
        // take-off, and the sentence has to name why: a reader who sees 0.0 kg beside "no weight is computed" takes the
        // zero for a quantity, and here the zero is the absence of a take-off.
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.CIRCULAR_GROUND,
            length = 4.0, width = 4.0, height = 2.5,
            wallThickness = 0.25, baseThickness = 0.30,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 0.0, cost = 0.0,
            code = DesignCode.ECP, steelFromSchedule = false
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.CIRCULAR_NOTE, summary.steelBasis)
        // The basis line is gated on a printed figure, so the sheet's notes are the only place this sentence reaches
        // the paper. It has to be the circular sentence, and the sheet must not add a second one that blames the
        // design: two excuses for one absence left the reader unsure whether the design failed or the page did.
        assertTrue(
            "the sheet's notes carry the circular sentence: ${summary.codeNotes}",
            summary.codeNotes.contains(TankSteelBasis.CIRCULAR_NOTE)
        )
        assertTrue(
            "and no note says the design issued no schedule: ${summary.codeNotes}",
            summary.codeNotes.none { it.contains("this design issues no bar schedule") }
        )
        assertFalse(summary.steelIsQuantity)
        assertEquals(0.0, summary.steelWeight, 0.0)
    }

    @Test
    fun `a rectangular tank with no schedule keeps the plain absence sentence`() {
        // The third state, kept distinct from the circular one: a rectangular design can issue no schedule for reasons
        // of its own (no cover recorded, no bar returned), and the sheet says only that no weight is computed.
        val result = CalculatorEngine.TankResult(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            length = 4.0, width = 3.0, height = 2.5,
            wallThickness = 250.0, baseThickness = 300.0,
            wallReinforcement = CalculatorEngine.ReinforcementBar(),
            isSafe = true, concreteVolume = 10.0, steelWeight = 0.0, cost = 0.0,
            code = DesignCode.ECP, steelFromSchedule = false
        )
        val summary = tankDrawingSummary(result)
        assertEquals(TankSteelBasis.NO_SCHEDULE_NOTE, summary.steelBasis)
        assertFalse(summary.steelIsQuantity)
    }

    @Test
    fun `a beam's designed bars are issued with the beam basis sentence`() {
        val result = CalculatorEngine.BeamResult(
            isSafe = true, concreteVolume = 1.2, steelWeight = 180.0, code = DesignCode.ECP
        )
        val summary = beamDrawingSummary(result)
        assertEquals(BeamSteelBasis.NOTE, summary.steelBasis)
        assertTrue(summary.steelIsQuantity)
        assertEquals("STEEL: 180.0 kg", summary.steelLine)
    }
}
