package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StirrupZone
import com.civileg.app.utils.ElementDxfDrawings.Detailing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column's one takeoff, pinned to hand figures: the counts come from the design's own tie zones and the bar
 * layout, the cut lengths from the bar that is actually cut (hook and lap included, the bend deducted), and the weight
 * from each line's own cut length. Nothing here is read back out of the object under test.
 */
class ColumnSteelTakeoffTest {

    private fun zones() = listOf(
        StirrupZone(name = "End", startLocation = 0.0, endLocation = 1500.0, spacing = 100.0, numLegs = 2, diameter = 10),
        StirrupZone(name = "Mid", startLocation = 1500.0, endLocation = 3000.0, spacing = 200.0, numLegs = 2, diameter = 10)
    )

    private fun takeoff() = ColumnSteelTakeoff.of(
        widthMm = 400.0, depthMm = 400.0, clearHeightMm = 3000.0,
        code = DesignCode.ECP,
        mainDiaMm = 20.0, mainCount = 8,
        tieDiaMm = 10.0, tieSpacingMm = 200.0,
        zones = zones(), fcuMpa = 30.0, fyMpa = 400.0
    )

    @Test
    fun theTieCountIsTheDesignsOwnDistribution() {
        // 0 to 1500 at 100 mm is 15 bays, 16 ties; 1500 to 3000 at 200 mm is 7 bays, 8 ties. 24 in all. One spacing
        // stepped over the height would give 15 and lose the nine ties the design puts at the ends.
        assertEquals(24, takeoff().line("2")!!.count)
    }

    @Test
    fun theMainBarIsCutAsHookPlusClearHeightPlusLapLessTheBend() {
        val line = takeoff().line("1")!!
        assertEquals(8, line.count)
        // 12 db hook = 240 mm, clear height = 3000 less the 40 mm ECP cover = 2960, and the lap ColumnLap gives for
        // ECP at fcu 30 / fy 400, less the 90 deg bend.
        val ld = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(30.0, 400.0, 20.0)
        val lap = com.civileg.app.domain.calculations.column.ColumnLap.design(
            code = DesignCode.ECP, branch = com.civileg.app.domain.calculations.column.ColumnLap.Branch.TENSION,
            barDiameterMm = 20.0, fyMpa = 400.0, fcuMpa = 30.0, ldMm = ld.length,
            tiedColumn = true, tieAreaMeetsReduction = false, specialMomentFrame = false, ldBasis = ld.basis
        ).lengthMm
        val expected = Detailing.cutLength(listOf(240.0 to 0.0, 0.0 to 0.0, 0.0 to 2960.0 + lap), 20.0)
        assertEquals(expected, line.cutMm, 1e-9)
    }

    @Test
    fun theTieIsCutBetweenTheCoverLinesOfTheCode() {
        val line = takeoff().line("2")!!
        // 400 x 400 with the 40 mm ECP cover: the tie runs between 320 and 320, plus two 135 deg hooks, less the bends.
        assertEquals(Detailing.stirrupCut(320.0, 320.0, 10.0), line.cutMm, 1e-9)
    }

    @Test
    fun theTotalIsTheSumOfTheLinesWeighedOnTheirOwnCutLengths() {
        val t = takeoff()
        // A 400 x 400 section with eight 20 mm bars holds every bar with the outer tie alone: the gap between bars is
        // (400 - 2 x 60) / 2 - 20 = 120 mm, under the 150 mm that asks for a crosstie, so there is no mark 3.
        assertNull(t.line("3"))
        val kgPerM = { dia: Double -> dia * dia * 0.006165 }
        val main = kgPerM(20.0) * t.line("1")!!.cutMm / 1000.0 * 8
        val tie = kgPerM(10.0) * t.line("2")!!.cutMm / 1000.0 * 24
        assertEquals(main + tie, t.totalKg, 1e-9)
        assertEquals(2, t.lines.size)
        assertTrue("The takeoff carries the lap it used", t.lapMm > 0.0)
        assertEquals(40.0, t.coverMm, 1e-9)
    }

    @Test(expected = ColumnSteelTakeoff.TakeoffInputException::class)
    fun aColumnWithNoTieSpacingAndNoZonesIsRefused() {
        ColumnSteelTakeoff.of(
            widthMm = 400.0, depthMm = 400.0, clearHeightMm = 3000.0, code = DesignCode.ECP,
            mainDiaMm = 20.0, mainCount = 8, tieDiaMm = 10.0, tieSpacingMm = 0.0,
            zones = emptyList(), fcuMpa = 30.0, fyMpa = 400.0
        )
    }
}
