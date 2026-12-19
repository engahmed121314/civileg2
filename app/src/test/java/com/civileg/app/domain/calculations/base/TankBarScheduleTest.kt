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
    fun `a circular tank issues no schedule instead of failing the page`() {
        // The generator refuses hoop and radial layouts; the page then shows no table rather than a partial one.
        assertTrue(TankBarSchedule.entries(circular()).isEmpty())
    }

    @Test
    fun `a tank with no schedule still says why on the page and in the report`() {
        // The card is drawn for the statement alone, so an absent table cannot read as a design with no steel.
        val en = TankBarSchedule.statement(circular(), arabic = false)
        val ar = TankBarSchedule.statement(circular(), arabic = true)
        assertTrue("the English statement must name the reason: $en",
            en != null && en.contains("No bar schedule") && en.contains("not modelled"))
        assertTrue("the Arabic statement must be there: $ar", ar != null && ar.startsWith("لا يصدر جدول تسليح"))
        // A rectangular tank's table says everything except the group the total leaves out, and the statement names it.
        val rect = TankBarSchedule.statement(rectangular(), arabic = false)
        assertTrue("the partial-total statement must name the missing group: $rect",
            rect != null && rect.contains("partial") && rect.contains("wall horizontal bars"))
        // Nothing to say when the table is whole.
        assertEquals(null, TankBarSchedule.statement(rectangular(horizontalBars = false), arabic = false))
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
    fun `the wall cut carries the joint lap and the schedule says so`() {
        val lapped = rectangular(horizontalBars = false).copy(
            bondLengths = TankBondLengths(
                wallVerticalDevelopmentMm = 600.0,
                wallVerticalLapMm = 780.0,
                baseDevelopmentMm = 500.0
            )
        )
        val wall = TankBarSchedule.entries(lapped).first { it.barMark == "01" }
        // (2500 + 300) - 2 x 35 = 2730 of wall and base, plus the 780 lap the engine recorded: the same lap the sheet
        // draws at the wall-base joint.
        assertEquals(3510.0, wall.totalLengthPerBar, 1e-6)
        val note = TankBarSchedule.statement(lapped, arabic = false)
        assertTrue("the lap is stated: $note", note != null && note.contains("includes one lap at the wall-base joint"))
    }

    @Test
    fun `a tank with no horizontal bars and a tank with no schedule carry no note`() {
        assertTrue(TankBarSchedule.withheld(rectangular(horizontalBars = false)).isEmpty())
        assertTrue(TankBarSchedule.withheld(circular()).isEmpty())
    }
}
