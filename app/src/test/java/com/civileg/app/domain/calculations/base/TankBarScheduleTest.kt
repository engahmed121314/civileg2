package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun `a circular tank issues no schedule and says why`() {
        // The generator refuses hoop and radial layouts. The refusal is a sentence the page, the report and the sheet
        // print where the table would be: an empty list with nothing said read as a design that needed no bars, which is
        // the opposite of what happened.
        assertTrue(TankBarSchedule.entries(circular()).isEmpty())
        val why = TankBarSchedule.refusal(circular())
        assertNotNull(why)
        assertTrue(why!!.startsWith("NO BAR SCHEDULE:"))
        assertTrue(why.contains("hoop rings and radial bars"))
    }

    @Test
    fun `a scheduled tank states no refusal`() {
        assertNull(TankBarSchedule.refusal(rectangular()))
        assertTrue(TankBarSchedule.entries(rectangular()).isNotEmpty())
    }

    @Test
    fun `a design that recorded no cover says so instead of printing nothing`() {
        assertTrue(TankBarSchedule.entries(rectangular(coverMm = 0.0)).isEmpty())
        assertNotNull(TankBarSchedule.refusal(rectangular(coverMm = 0.0)))
    }

    @Test
    fun `a partial total says which designed group it leaves out`() {
        val notes = TankBarSchedule.withheld(rectangular())

        assertEquals(1, notes.size)
        assertTrue(notes.single().contains("Wall horizontal bars"))
        assertTrue(notes.single().contains("\u00d810 at 250 mm centres"))
        assertTrue(notes.single().contains("the total above is the wall vertical bars and the base bottom mat only"))
        // The sentence names a bar group, it is not a callout: "@" is the callout form (TankSheetBarLine), and the sheet
        // glyph check reads every printed text carrying it as count, diameter, spacing. This sentence has no count to
        // give, so it must not borrow the form - the run that produced 52253518014 failed on exactly that.
        assertFalse("the withheld note must not read as a callout: " + notes.single(), notes.single().contains("@"))
    }

    @Test
    fun `a tank with no recorded cover issues no schedule`() {
        // coverMm 0 = the engine recorded none. The sheet refuses that design, and the schedule refuses with it rather
        // than cutting every bar at the generator's 50 mm fallback.
        assertTrue(TankBarSchedule.entries(rectangular(coverMm = 0.0)).isEmpty())
        assertTrue(TankBarSchedule.withheld(rectangular(coverMm = 0.0)).isEmpty())
    }

    @Test
    fun `a tank with no horizontal bars and a tank with no schedule carry no note`() {
        assertTrue(TankBarSchedule.withheld(rectangular(horizontalBars = false)).isEmpty())
        assertTrue(TankBarSchedule.withheld(circular()).isEmpty())
    }
}
