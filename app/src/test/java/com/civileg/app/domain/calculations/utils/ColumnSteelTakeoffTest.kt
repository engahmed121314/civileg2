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

    @Test
    fun theLapIsTheOneColumnLapGivesForThisBarByHand() {
        // Hand figure, ECP 203-2025 4-2-5-4-1 with the development length of Eq. 4-66 at fcu 30, fy 400, 20 mm bar:
        //   fbu = 0.30 sqrt(30 / 1.5) = 1.34164
        //   ld  = 1.0 x 0.75 x 1.0 x (400 / 1.15) / (4 x 1.34164) x 20 = 972.20 mm, above the max(40 db, 300) = 800 floor
        //   lap = 1.3 ld = 1263.86 mm
        // and the bar cut from it: 240 hook + 2960 clear height + 1263.86 lap = 4463.86, less the 50.04 bend
        // (2 (60 + 20) - (pi/2) (60 + 10) at the 6 db = 120 mm bend diameter) = 4413.82 mm.
        // This figure is arithmetic on the printed clause, not a call into ColumnLap: it is the test that proves the
        // takeoff reaches the lap rule at all. The ColumnLap-derived case above proves the composition.
        val t = takeoff()
        assertEquals(1263.86, t.lapMm, 0.1)
        assertEquals(4413.82, t.line("1")!!.cutMm, 0.1)
    }

    @Test
    fun theInnerClosedStirrupIsCutOnTheFourMidFaceBarsByHand() {
        // 600 x 900 with twelve 20 mm bars: the layout rule puts three extra bars on each long face and one on each
        // short face, so the gaps are 780/4 - 20 = 175 mm across and 480/2 - 20 = 220 mm up: both over 150 mm, and with
        // extra bars on both faces the section takes the closed diamond through the four mid-face bars.
        // Side = hypot(390, 240) = 457.93; four sides 1831.72; two 135 deg hooks 2 x (58.90 arc at r 25 + 75 tail)
        // = 267.81; total 2099.53, rounded up to 2100 mm, one per tie level.
        val t = ColumnSteelTakeoff.of(
            widthMm = 600.0, depthMm = 900.0, clearHeightMm = 3000.0, code = DesignCode.ECP,
            mainDiaMm = 20.0, mainCount = 12, tieDiaMm = 10.0, tieSpacingMm = 200.0,
            fcuMpa = 30.0, fyMpa = 400.0
        )
        val m3 = t.line("3") ?: error("the section needs a mark 3 and the takeoff issued none")
        assertEquals(ColumnSteelTakeoff.Shape.DIAMOND, m3.shape)
        assertEquals(2100.0, m3.cutMm, 1e-9)
        assertEquals("one diamond at every tie level", t.line("2")!!.count, m3.count)
    }

    @Test
    fun theCrosstieIsCutAcrossTheFaceWithExtraBarsByHand() {
        // 300 x 1000 with eight 20 mm bars: the extra bars all go on the two long faces (880/3 = 293 mm apart) and none
        // on the short ones, so the section takes two crossties per tie level, not a diamond.
        // Cut: 220 - 10 centreline + 58.90 hook arc + 75 tail + 39.27 quarter arc + 75 tail = 458.18, rounded up to 460 mm.
        val t = ColumnSteelTakeoff.of(
            widthMm = 300.0, depthMm = 1000.0, clearHeightMm = 3000.0, code = DesignCode.ECP,
            mainDiaMm = 20.0, mainCount = 8, tieDiaMm = 10.0, tieSpacingMm = 200.0,
            fcuMpa = 30.0, fyMpa = 400.0
        )
        val m3 = t.line("3") ?: error("the section needs crossties and the takeoff issued none")
        assertEquals(ColumnSteelTakeoff.Shape.CROSSTIE, m3.shape)
        assertEquals(460.0, m3.cutMm, 1e-9)
        assertEquals("two crossties at every tie level", 2 * t.line("2")!!.count, m3.count)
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
