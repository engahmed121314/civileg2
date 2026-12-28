package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing's PDF drawing gets the transverse row the design states, and the sheet's sentence names it.
 *
 * The report was handed `res.barsY` at `res.barDiameter` and the main row's spacing, so the transverse direction was
 * drawn at the main bar whatever the design had selected, and the sheet printed "Same bars both directions (the calc
 * gives one spacing)" beside a table that carries mark 2 as its own row. The page and the DXF sheet already read
 * `transverseBottom`. These assert the argument assembly, because the Bitmap cannot be read back.
 */
class FootingPdfTransverseRowTest {

    private fun result(
        transverse: CalculatorEngine.ReinforcementBar?
    ) = CalculatorEngine.FootingResult(
        type = CalculatorEngine.FootingType.ISOLATED,
        width = 2000.0, length = 2200.0, thickness = 500.0,
        soilPressure = 180.0, allowablePressure = 200.0,
        reinforcementBottom = CalculatorEngine.ReinforcementBar(numBars = 10, diameter = 16, spacing = 150.0),
        isSafe = true, code = DesignCode.ECP,
        concreteVolume = 2.2, steelWeight = 180.0, cost = 0.0,
        barsX = 10, barsY = 7, barDiameter = 16,
        transverseBottom = transverse
    )

    @Test
    fun `the sheet is given the transverse row, not the main row`() {
        val r = footingPdfTransverseRow(result(CalculatorEngine.ReinforcementBar(numBars = 12, diameter = 12, spacing = 200.0)))
        assertEquals("the design's transverse count", 12, r.count)
        assertEquals("the design's transverse bar", 12.0, r.diaMm, 0.0)
        assertEquals("the design's transverse spacing", 200.0, r.spacingMm, 0.0)
    }

    @Test
    fun `a stated transverse row is named in the note`() {
        val note = footingPdfTransverseNote(result(CalculatorEngine.ReinforcementBar(numBars = 12, diameter = 12, spacing = 200.0)))
        assertTrue("the note must state the row that is drawn: $note", note.contains("12 dia 12 mm at 200 mm"))
        assertFalse("the old sentence claimed one spacing for both directions", note.contains("Same bars both directions"))
    }

    @Test
    fun `a record with no transverse row says the main row is what is drawn`() {
        val res = result(null)
        val row = footingPdfTransverseRow(res)
        assertEquals("the main row is the only row such a record has", 7, row.count)
        val note = footingPdfTransverseNote(res)
        assertTrue("the sheet must not imply a second row the design never chose: $note", note.contains("states no transverse row"))
    }

    @Test
    fun `one row for both directions is said plainly`() {
        val note = footingPdfTransverseNote(result(CalculatorEngine.ReinforcementBar(numBars = 10, diameter = 16, spacing = 150.0)))
        assertTrue("an identical row is a fact worth stating: $note", note.contains("repeats the main row"))
    }
}
