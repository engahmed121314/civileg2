package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank page's schedule is wired, not empty.
 *
 * These pin the list the screen's card and the PDF's schedule section both read, and the note that stops a partial
 * total from reading as the tank's whole steel.
 */
class TankBarScheduleTest {

    private fun rectangular(
        coverMm: Double = 35.0,
        horizontalBars: Boolean = true
    ) = CalculatorEngine.TankResult(
        type = CalculatorEngine.TankType.UNDERGROUND,
        length = 4.0, width = 3.0, height = 2.5,
        wallThickness = 0.25, baseThickness = 0.30,
        wallReinforcement = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 200.0),
        baseReinforcement = CalculatorEngine.ReinforcementBar(diameter = 12, spacing = 200.0),
        isSafe = true, concreteVolume = 12.0, steelWeight = 600.0, cost = 0.0, code = DesignCode.ECP,
        coverMm = coverMm,
        wallHorizontalBar = if (horizontalBars) {
            CalculatorEngine.ReinforcementBar(diameter = 10, spacing = 250.0)
        } else {
            CalculatorEngine.ReinforcementBar(diameter = 0, spacing = 0.0)
        }
    )

    private fun circular() = rectangular().copy(
        type = CalculatorEngine.TankType.CIRCULAR_GROUND,
        length = 3.0, width = 3.0
    )

    @Test
    fun `a designed rectangular tank issues the schedule the page draws`() {
        val entries = TankBarSchedule.entries(rectangular())

        assertEquals(3, entries.size)
        assertEquals(listOf("01", "02", "03"), entries.map { it.barMark })
        assertTrue(entries.all { it.memberMark == TankBarSchedule.MEMBER_MARK })
        assertTrue(entries.all { it.count > 0 && it.totalLengthPerBar > 0.0 && it.totalWeightKg > 0.0 })
        // The schedule is the generator's own list, not a second one assembled on the page.
        assertEquals(entries, com.civileg.app.domain.calculations.utils.BbsGenerator.generateTankBbs("T1", rectangular()))
    }

    @Test
    fun `a circular tank schedules its hoop rings and its vertical bars`() {
        val entries = TankBarSchedule.entries(circular())
        assertEquals(listOf("01", "02"), entries.map { it.barMark })
        val hoop = entries.first { it.barMark == "01" }
        val vert = entries.first { it.barMark == "02" }
        // (2500 - 2 x 35) / 250 + 1 = 10 rings a layer, two layers.
        assertEquals(20, hoop.count)
        // The ring is cut on the wall's mean line: pi x (3000 + 250) = 10210 mm, and no lap is recorded here.
        assertEquals(10210.2, hoop.totalLengthPerBar, 0.5)
        // A closed ring is the app's own custom shape, not a printed shape code.
        assertEquals(com.civileg.app.domain.entities.BbsShapeCode.CUSTOM.code, hoop.shapeCode)
        // Vertical bars counted round the same mean line: 10210 / 200 + 1 = 52 per face, two faces, cut one cover below
        // the wall top to one cover above the base bottom: (2500 + 300) - 70 = 2730.
        assertEquals(104, vert.count)
        assertEquals(2730.0, vert.totalLengthPerBar, 1e-6)
    }

    @Test
    fun `a partial total says which designed group it leaves out`() {
        val notes = TankBarSchedule.withheld(rectangular())

        assertEquals(1, notes.size)
        assertTrue(notes.single().contains("Wall horizontal bars"))
        assertTrue(notes.single().contains("\u00d810 @ 250 mm"))
        assertTrue(notes.single().contains("the total above is the wall vertical bars and the base bottom mat only"))
    }

    @Test
    fun `a tank with no recorded cover issues no schedule`() {
        // coverMm 0 = the engine recorded none. The sheet refuses that design, and the schedule refuses with it rather
        // than cutting every bar at the generator's 50 mm fallback.
        assertTrue(TankBarSchedule.entries(rectangular(coverMm = 0.0)).isEmpty())
        assertTrue(TankBarSchedule.withheld(rectangular(coverMm = 0.0)).isEmpty())
    }

    @Test
    fun `a circular tank's partial total names the base mat and the ring's lap`() {
        val notes = TankBarSchedule.withheld(circular())
        assertEquals(1, notes.size)   // no lap recorded on this design, so the mat is the only group left out
        assertTrue(notes.single().contains("Base mat"))
        assertTrue(notes.single().contains("chord"))
        val lapped = circular().copy(
            bondLengths = TankBondLengths(wallVerticalDevelopmentMm = 600.0, wallHorizontalLapMm = 780.0, baseDevelopmentMm = 500.0)
        )
        val withLap = TankBarSchedule.withheld(lapped)
        assertTrue("the ring's lap is stated: $withLap", withLap.any { it.contains("closed with one lap") && it.contains("780 mm") })
    }

    @Test
    fun `a tank with no horizontal bars and a tank with no schedule carry no note`() {
        assertTrue(TankBarSchedule.withheld(rectangular(horizontalBars = false)).isEmpty())
        assertTrue(TankBarSchedule.withheld(rectangular(coverMm = 0.0)).isEmpty())
    }
}
