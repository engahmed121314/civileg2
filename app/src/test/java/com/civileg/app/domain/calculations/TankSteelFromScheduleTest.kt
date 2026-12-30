package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankBarSchedule
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank's steel figure comes from the bar schedule, not from a volumetric ratio.
 *
 * The page issues a schedule and prints a BOQ row beside it, so a ratio in the kg column was two answers to one question -
 * and the ratio was the one the project total added up.
 */
class TankSteelFromScheduleTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `the rectangular tank's steel is the bar schedule's own total`() {
        val res = engine.designTank(
            CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0
        )
        val entries = TankBarSchedule.entries(res)
        assertTrue("a rectangular tank must issue a schedule", entries.isNotEmpty())

        // Every row is its own hand check before the total is trusted: count x cutting length x the unit mass the app
        // bills with, d^2/162 kg/m. ES 262's printed 0.888 for 12 mm is a rounded citation, not the billing basis - the
        // schedule uses d^2/162 like every other member in the app - so a row checked against the table would be checked
        // against a number the app never bills.
        entries.forEach { entry ->
            val unitMass = entry.diameter.toDouble() * entry.diameter / 162.0
            assertEquals(
                "row ${entry.barMark}: ${entry.count} bars of ${entry.totalLengthPerBar} mm at ${entry.diameter} mm",
                entry.count * entry.totalLengthPerBar / 1000.0 * unitMass,
                entry.totalWeightKg,
                1e-6
            )
        }

        assertEquals(
            "the result's steel figure is the schedule's total",
            entries.sumOf { it.totalWeightKg },
            res.steelWeight,
            1e-6
        )
        assertTrue("and the result says where it came from", res.steelFromSchedule)
        assertNotEquals(
            "it is not the volumetric ratio it used to be",
            res.concreteVolume * 120.0,
            res.steelWeight,
            1e-6
        )
    }

    @Test
    fun `the circular tank issues no schedule and carries no steel figure`() {
        val res = engine.designTank(
            CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0
        )
        assertTrue("no schedule is issued for a circular tank", TankBarSchedule.entries(res).isEmpty())
        assertEquals("no weight is estimated in its place", 0.0, res.steelWeight, 0.0)
        assertFalse(res.steelFromSchedule)
    }
}
