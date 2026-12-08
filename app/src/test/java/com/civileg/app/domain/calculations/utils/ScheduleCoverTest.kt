package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.column.ColumnCover
import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingResult
import com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingType
import com.civileg.app.domain.calculations.utils.CalculatorEngine.ReinforcementBar
import com.civileg.app.domain.calculations.utils.CalculatorEngine.StirrupReinforcement
import com.civileg.app.domain.calculations.utils.CalculatorEngine.StirrupZone
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bar schedule is cut between the cover lines. The footing schedule used to cut at a flat 75 mm when the result
 * carried no cover, and the column schedule used a flat 40 mm on every tie whatever code and design said. Both put a
 * number on a schedule that nothing backed. These tests hold the schedule to the cover it is given, and to withholding
 * the row when it has none.
 */
class ScheduleCoverTest {

    private fun column() = ColumnResult(
        width = 400.0,
        depth = 400.0,
        pu = 1200.0,
        reinforcement = ReinforcementBar(
            numBars = 8,
            diameter = 20,
            spacing = 0.0,
            type = "Main",
            weightKg = 30.0,
            barLength = 3600.0
        ),
        stirrups = StirrupReinforcement(
            diameter = 10,
            spacing = 200.0,
            zones = listOf(StirrupZone(name = "Zone1", startLocation = 0.0, endLocation = 1500.0, spacing = 100.0, numLegs = 2, diameter = 10))
        ),
        isSafe = true,
        concreteVolume = 0.48
    )

    private fun footing(coverMm: Double) = FootingResult(
        type = FootingType.ISOLATED,
        width = 2000.0,
        length = 2000.0,
        thickness = 500.0,
        soilPressure = 150.0,
        allowablePressure = 200.0,
        reinforcementBottom = ReinforcementBar(numBars = 10, diameter = 16, spacing = 200.0, type = "Bottom", weightKg = 20.0),
        isSafe = true,
        code = DesignCode.ECP,
        concreteVolume = 2.0,
        steelWeight = 40.0,
        cost = 0.0,
        barsX = 10,
        barsY = 10,
        barDiameter = 16,
        coverMm = coverMm
    )

    @Test
    fun `column ties are cut at the cover the caller states`() {
        val at50 = BbsGenerator.generateColumnBbs("C1", column(), coverMm = 50.0)
        val at40 = BbsGenerator.generateColumnBbs("C1", column(), coverMm = 40.0)
        assertEquals("main bar and one tie row", 2, at50.size)
        assertEquals("main bar and one tie row", 2, at40.size)
        val tie50 = at50.single { it.barMark == "02" }
        val tie40 = at40.single { it.barMark == "02" }
        // Four sides, two covers each: the perimeter grows by 8 x the cover difference.
        assertEquals(80.0, tie40.totalLengthPerBar - tie50.totalLengthPerBar, 1e-9)
        assertEquals(300.0, tie50.lengthA, 1e-9)
        assertEquals(300.0, tie50.lengthB, 1e-9)
    }

    @Test
    fun `a column with no recorded cover issues its main bars and no ties, and says why`() {
        val entries = BbsGenerator.generateColumnBbs("C1", column(), coverMm = null)
        assertEquals("only the main bar is cut", 1, entries.size)
        assertEquals("01", entries.single().barMark)
        assertFalse(BbsGenerator.columnTieCoverIssued(null))
        assertTrue(
            "the withheld state names the cover",
            BbsGenerator.columnBbsWithheld(lapIssued = true, tieCoverIssued = false).single().contains("cover")
        )
    }

    @Test
    fun `a footing with no recorded cover issues no schedule, and says why`() {
        val entries = BbsGenerator.generateFootingBbs("F1", footing(coverMm = 0.0))
        assertTrue("no bar is cut at a cover nobody chose", entries.isEmpty())
        assertTrue(
            "the withheld state names the cover",
            BbsGenerator.footingBbsWithheld(footing(coverMm = 0.0)).single().contains("cover")
        )
        assertTrue(BbsGenerator.footingBbsWithheld(footing(coverMm = 50.0)).isEmpty())
    }

    @Test
    fun `footing bars are cut at the design's cover, not at 75 mm`() {
        val at50 = BbsGenerator.generateFootingBbs("F1", footing(coverMm = 50.0))
        assertEquals(1900.0, at50.single { it.barMark == "01" }.totalLengthPerBar, 1e-9)
        val at75 = BbsGenerator.generateFootingBbs("F1", footing(coverMm = 75.0))
        assertEquals(1850.0, at75.single { it.barMark == "01" }.totalLengthPerBar, 1e-9)
    }

    @Test
    fun `the SBC column reports the cover it designs at`() {
        assertEquals(50.0, SBCColumn().getMinCover(), 1e-9)
        assertEquals(
            "the column and every sheet read one cover",
            ColumnCover.mm(DesignCode.SBC),
            SBCColumn().getMinCover(),
            1e-9
        )
    }
}
