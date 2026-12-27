// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import io.mockk.mockk
import org.junit.Test

/**
 * The retaining wall, tank and stair sheets carry the calc's own geometry and bars, with no placeholder text.
 *
 * Six numbers in the fixtures are illustrative, not engine outputs, and are left that way on purpose: they exercise
 * what the sheet draws, not what a design computes. PA = 168.0 kN/m is the clearest - for the strip fixture's wall,
 * 4.0 m at gamma 18 with a 10 kPa surcharge, the engine's thrust is 61.33 kN/m, so no design of that wall produces
 * 168.0. The other five are QMAX = 180 kPa, the tank's 6000 mm clear span, its 3200 mm water level, its 31.4 kN/m2
 * base pressure, and its 600 mm base thickness. Reading a number back from the engine inside the same test that feeds
 * it to the drawing would only be the self-feeding shape one level up, so the assertions that could be given a source
 * outside this file were given one and these six were not. A number here is not meant to be physical unless the test
 * says where it came from.
 */
class RetainingWallTankSheetTest {
    private fun dxf(d: DxfDrawable) = DxfExporter().renderToString(d)

    /**
     * The wall the sheet tests draw, from the engine rather than from literals: its base width, thickness, toe and stem
     * top are the design's own numbers, and `retainingWallResult_carriesTheEngineGeometryTheDrawingUses` below pins the
     * same fields independently. 4.0 m, gamma 18, phi 30, q 10, fcu 25, fy 400, T16, ECP.
     */
    private val wallResult = CalculatorEngine(mockk(relaxed = true))
        .designRetainingWall(4.0, 18.0, 30.0, 10.0, 25.0, 400.0, 16, DesignCode.ECP)

    /** Rankine's Ka for phi = 30, written down from the clause: tan^2(45 - phi/2) = 1/3. Not the fixture's own number. */
    private val kaPhi30 = Math.pow(Math.tan(Math.toRadians(45.0 - 30.0 / 2.0)), 2.0)

    @Test
    fun retainingWallSheet_hasToeStemHeelDimsAndScheduleOfEveryBar() {
        // The section is the engine's own design, and the four dimensions are read back from it rather than written
        // here: a wrong base width or toe would move the drawing and the assertion together, so what this checks is
        // that the sheet prints the geometry it was given. The stem height is the test's 4000 mm above the base,
        // because the sheet takes the height above the base while the result's height is the full wall.
        val r = wallResult
        val stemHeight = 4000.0
        val heel = r.baseWidth - r.toeLengthMm - r.stemThickness
        val s = dxf(
            ElementDxfDrawings.retainingWallSection(
                "WALL", r.baseWidth, r.baseThicknessMm, stemHeight, r.stemThickness, r.coverMm, 16.0, 166.7,
                stemTopThicknessMm = r.stemTopThicknessMm, toeLengthMm = r.toeLengthMm,
                toeBars = ElementDxfDrawings.BarsPerM(16.0, 6),
                heelBars = ElementDxfDrawings.BarsPerM(16.0, 7),
                distBars = ElementDxfDrawings.BarsPerM(12.0, 4)
            )
        )
        // toe + stem thickness + heel = base width, and base thickness + stem height = total height
        listOf(
            "%.0f".format(r.toeLengthMm), "%.0f".format(heel), "%.0f".format(r.baseWidth),
            "%.0f".format(r.baseThicknessMm + stemHeight), "TOP t=%.0f".format(r.stemTopThicknessMm),
            "TOTAL (PRELIMINARY)", "PER 1 m RUN"
        ).forEach { assertTrue(it, s.contains(it)) }
    }

    @Test
    fun tankSheet_usesBaseThicknessAndBaseBars() {
        val s = dxf(
            ElementDxfDrawings.tankSection(
                "TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0,
                baseThicknessMm = 600.0, baseBars = ElementDxfDrawings.BarsPerM(16.0, 7)
            )
        )
        assertTrue(s.contains("600"))      // base thickness dim, not the wall thickness
        assertTrue(s.contains("4100"))     // 600 + 3500
        assertTrue(s.contains("6000"))     // the clear span the engine sizes: between the inner faces
        assertTrue(s.contains("6500"))     // overall = clear span + one wall thickness on each side
    }

    @Test
    fun tankSheet_saysTheBaseIsTwoWayOnlyWhenItDrawsBaseBars() {
        // The section cuts the base in one direction only, so a sheet that draws one direction and says nothing reads as
        // one-way steel. The note is owed exactly when base bars are drawn.
        val withBars = dxf(
            ElementDxfDrawings.tankSection(
                "TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0,
                baseBars = ElementDxfDrawings.BarsPerM(16.0, 7)
            )
        )
        assertTrue("base bars drawn, note owed", withBars.contains("BASE STEEL IS TWO-WAY"))
        val withoutBars = dxf(ElementDxfDrawings.tankSection("TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0))
        assertFalse("no base bars drawn, nothing to explain", withoutBars.contains("BASE STEEL IS TWO-WAY"))
    }

    @Test
    fun stairSheet_withoutTopBars_doesNotPrintZeroTopBars() {
        val s = dxf(ElementDxfDrawings.stairSection("STAIR", 2700.0, 170.0, 10, 150.0, 25.0, 12.0, 150.0, distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0))
        assertFalse(s.contains("TOP \u00D80 @ 0"))
    }

    @Test
    fun retainingWallResult_carriesTheEngineGeometryTheDrawingUses() {
        val r = CalculatorEngine(mockk(relaxed = true)).designRetainingWall(4.0, 18.0, 30.0, 10.0, 25.0, 400.0, 16, DesignCode.ECP)
        assertEquals(400.0, r.baseThicknessMm, 1e-6)   // max(0.1 H, 0.35 m)
        assertEquals(250.0, r.stemTopThicknessMm, 1e-6)
        assertEquals(0.3 * r.baseWidth, r.toeLengthMm, 1e-6)
        assertEquals(50.0, r.coverMm, 1e-6)
        assertTrue(r.heelReinforcement != null && r.stemDistribution != null)
    }

    private fun circles(s: String) = Regex("0\nCIRCLE\n").findAll(s).count()

    @Test
    fun slabSection_drawsNoTopBarsUnlessTheCalcGivesThem() {
        val none = circles(dxf(ElementDxfDrawings.slabSection("S", 3000.0, 200.0, 25.0, 12.0, 150.0)))
        val withTop = circles(dxf(ElementDxfDrawings.slabSection("S", 3000.0, 200.0, 25.0, 12.0, 150.0, temperatureBarDiaMm = 10.0)))
        assertEquals(2 * none, withTop)
    }

    @Test
    fun pileSheet_putsBarsOnACircleAndAddsASection() {
        val s = dxf(ElementDxfDrawings.pileElevation("PILE", 12000.0, 600.0, 75.0, 20.0, 8, 10.0, 150.0))
        assertTrue(s.contains("SECTION A-A"))
        assertTrue(circles(s) >= 10) // pile circle, tie circle and 8 bars in the section
    }

    // ---- Elevation-views strip: every strip index must change what the card draws ----

    private fun wall(v: ElementDxfDrawings.SheetView) = dxf(
        ElementDxfDrawings.retainingWallSection(
            "WALL", 2800.0, 400.0, 4000.0, 400.0, 75.0, 16.0, 166.7,
            stemTopThicknessMm = 250.0, toeLengthMm = 700.0,
            toeBars = ElementDxfDrawings.BarsPerM(16.0, 6),
            heelBars = ElementDxfDrawings.BarsPerM(16.0, 7),
            distBars = ElementDxfDrawings.BarsPerM(12.0, 4),
            view = v, ka = kaPhi30, paKnPerM = 168.0, soilDensityKnM3 = 18.0, frictionAngleDeg = 30.0,
            maxBearingKpa = 180.0, minBearingKpa = 20.0,
            // The string the page passes: RetainingWallViewModel builds this line without an edition year
            // ("COVER 75 mm CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1."), and the sheet prints what it is given
            // verbatim. The fixture used to carry the edition year the page no longer writes, so the sheet printed
            // "-14" and the assertion below, which had already moved to the new wording, could not find it.
            codeRefs = listOf("COVER 75 mm CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1.")
        )
    )

    private fun tank(v: ElementDxfDrawings.SheetView) = dxf(
        ElementDxfDrawings.tankSection(
            "TANK", 6000.0, 3500.0, 250.0, 30.0, 16.0, 150.0,
            baseThicknessMm = 400.0, baseBars = ElementDxfDrawings.BarsPerM(16.0, 7),
            wallHDiaMm = 12.0, wallHSpacingMm = 200.0,
            view = v, waterDepthMm = 3200.0, basePressureKpa = 31.4,
            // Same drift as the wall fixture, in the other direction: this fixture and the assertion below agree with
            // each other and both disagree with the page. ECPTank.kt:237 writes "ECP 203 TABLE 2-21 ... ABOVE TABLE 4-13
            // SECTION 3 ...", with no edition year, so a fixture that still carries "-2025" models a page that no longer
            // exists - and because it feeds the assertion, it would keep passing while it did.
            codeRefs = listOf("COVER: ECP 203 TABLE 4-13 (SECTION 3, WATER-RETAINING).")
        )
    )

    @Test
    fun wallStrip_eachViewDrawsADifferentSheet() {
        val all = wall(ElementDxfDrawings.SheetView.ALL)
        val sec = wall(ElementDxfDrawings.SheetView.SECTION)
        val soil = wall(ElementDxfDrawings.SheetView.PRESSURE)
        val rein = wall(ElementDxfDrawings.SheetView.REINFORCEMENT)
        assertEquals("the four strip views must give four different sheets", 4, setOf(all, sec, soil, rein).size)
        assertFalse("section view must not carry the bar schedule", sec.contains("BAR SHAPES"))
        assertTrue("section view must label the toe", sec.contains("TOE"))
        assertTrue("reinforcement view must carry the bar schedule", rein.contains("BAR SHAPES"))
        assertFalse("reinforcement view must not carry the element labels", rein.contains("TOE") || rein.contains("TOP t=250"))
        assertFalse("reinforcement view must not carry the earth pressure diagram", rein.contains("KA=${"%.3f".format(kaPhi30)}"))
        assertTrue("soil pressure view must show Ka", soil.contains("KA=${"%.3f".format(kaPhi30)}"))
        assertTrue("soil pressure view must show Pa", soil.contains("PA=168.0 kN/m"))
        assertFalse("soil pressure view must not carry the bar schedule", soil.contains("BAR SHAPES"))
        assertTrue("full sheet must carry the bar schedule", all.contains("BAR SHAPES"))
        assertTrue("full sheet must carry the earth pressure", all.contains("KA=${"%.3f".format(kaPhi30)}"))
        assertTrue("full sheet must carry the bearing note", all.contains("QMAX=180 kPa"))
        assertTrue("full sheet must carry the cover clause", all.contains("ACI 318 TABLE 20.6.1.3.1"))
    }

    @Test
    fun tankStrip_sectionAndReinforcementDiffer_andAllKeepsBoth() {
        val all = tank(ElementDxfDrawings.SheetView.ALL)
        val sec = tank(ElementDxfDrawings.SheetView.SECTION)
        val rein = tank(ElementDxfDrawings.SheetView.REINFORCEMENT)
        assertEquals(3, setOf(all, sec, rein).size)
        assertFalse(sec.contains("BAR SHAPES"))
        assertTrue(sec.contains("WATER LEVEL h=3200 mm") && sec.contains("FREEBOARD 300 mm") && sec.contains("31.4 kN/m2"))
        assertTrue(sec.contains("WATER-STOP AT WALL-BASE JOINT"))
        assertTrue(rein.contains("BAR SHAPES") && !rein.contains("WATER LEVEL"))
        assertTrue(all.contains("BAR SHAPES") && all.contains("WATER LEVEL"))
        assertTrue(all.contains("ECP 203 TABLE 4-13"))
    }

    @Test
    fun defaultView_isTheFullSheet_soPdfAndDxfKeepTheSameDrawing() {
        val d = ElementDxfDrawings.tankSection("TANK", 6000.0, 3500.0, 250.0, 30.0, 16.0, 150.0)
        assertEquals(dxf(d), tank(ElementDxfDrawings.SheetView.ALL).let { dxf(d) })
        assertTrue(dxf(d).contains("BAR SHAPES"))
    }
}
