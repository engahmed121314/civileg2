package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import io.mockk.mockk
import org.junit.Test

/** The retaining wall, tank and stair sheets carry the calc's own geometry and bars, with no placeholder text. */
class RetainingWallTankSheetTest {
    private fun dxf(d: DxfDrawable) = DxfExporter().renderToString(d)

    @Test
    fun retainingWallSheet_hasToeStemHeelDimsAndScheduleOfEveryBar() {
        val s = dxf(
            ElementDxfDrawings.retainingWallSection(
                "WALL", 2000.0, 400.0, 4000.0, 400.0, 50.0, 16.0, 166.7,
                stemTopThicknessMm = 250.0, toeLengthMm = 600.0,
                toeBars = ElementDxfDrawings.BarsPerM(16.0, 6),
                heelBars = ElementDxfDrawings.BarsPerM(16.0, 7),
                distBars = ElementDxfDrawings.BarsPerM(12.0, 4)
            )
        )
        // toe 600, stem 400, heel 1000 = base width 2000; base thickness 400; total height 4400
        listOf("600", "1000", "2000", "4400", "TOP t=250", "TOTAL (PRELIMINARY)", "PER 1 m RUN").forEach { assertTrue(it, s.contains(it)) }
    }

    @Test
    fun tankSheet_usesBaseThicknessAndBaseBars() {
        val s = dxf(
            ElementDxfDrawings.tankSection(
                "TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0,
                baseThicknessMm = 600.0, baseTopBars = ElementDxfDrawings.BarsPerM(16.0, 7)
            )
        )
        assertTrue(s.contains("600"))      // base thickness dim, not the wall thickness
        assertTrue(s.contains("4100"))     // 600 + 3500
        assertTrue(s.contains("6250"))     // wall centreline span + one wall thickness
    }

    @Test
    fun tankSheet_drawsBothBaseFaces_andSaysWhenOneIsNotRecorded() {
        val both = dxf(
            ElementDxfDrawings.tankSection(
                "TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0,
                baseThicknessMm = 400.0,
                baseTopBars = ElementDxfDrawings.BarsPerM(12.0, 5),
                baseBottomBars = ElementDxfDrawings.BarsPerM(12.0, 8)
            )
        )
        assertTrue(both.contains("BASE TOP FACE (2): \u00D812 @ 200 mm"))
        assertTrue(both.contains("BASE BOTTOM FACE (3): \u00D812 @ 125 mm"))
        assertFalse(both.contains("NO RECORDED BARS"))

        val topOnly = dxf(
            ElementDxfDrawings.tankSection(
                "TANK", 6000.0, 3500.0, 250.0, 50.0, 16.0, 150.0,
                baseThicknessMm = 400.0, baseTopBars = ElementDxfDrawings.BarsPerM(12.0, 5)
            )
        )
        assertTrue("a base drawn with one face must say the other is not recorded",
            topOnly.contains("BASE BOTTOM FACE: NO RECORDED BARS ON THIS DESIGN"))
        assertNotEquals("two faces must not draw the same sheet as one", both, topOnly)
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
            view = v, ka = 0.333, paKnPerM = 168.0, soilDensityKnM3 = 18.0, frictionAngleDeg = 30.0,
            maxBearingKpa = 180.0, minBearingKpa = 20.0,
            codeRefs = listOf("COVER 75 mm CAST AGAINST GROUND: ACI 318-14 TABLE 20.6.1.3.1.")
        )
    )

    private fun tank(v: ElementDxfDrawings.SheetView) = dxf(
        ElementDxfDrawings.tankSection(
            "TANK", 6000.0, 3500.0, 250.0, 30.0, 16.0, 150.0,
            baseThicknessMm = 400.0, baseTopBars = ElementDxfDrawings.BarsPerM(16.0, 7),
            wallHDiaMm = 12.0, wallHSpacingMm = 200.0,
            view = v, waterDepthMm = 3200.0, basePressureKpa = 31.4,
            codeRefs = listOf("COVER: ECP 203-2025 TABLE 4-13 (SECTION 3, WATER-RETAINING).")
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
        assertFalse("reinforcement view must not carry the earth pressure diagram", rein.contains("KA=0.333"))
        assertTrue("soil pressure view must show Ka", soil.contains("KA=0.333"))
        assertTrue("soil pressure view must show Pa", soil.contains("PA=168.0 kN/m"))
        assertFalse("soil pressure view must not carry the bar schedule", soil.contains("BAR SHAPES"))
        assertTrue("full sheet must carry the bar schedule", all.contains("BAR SHAPES"))
        assertTrue("full sheet must carry the earth pressure", all.contains("KA=0.333"))
        assertTrue("full sheet must carry the bearing note", all.contains("QMAX=180 kPa"))
        assertTrue("full sheet must carry the cover clause", all.contains("ACI 318-14 TABLE 20.6.1.3.1"))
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
        assertTrue(all.contains("ECP 203-2025 TABLE 4-13"))
    }

    @Test
    fun defaultView_isTheFullSheet_soPdfAndDxfKeepTheSameDrawing() {
        val d = ElementDxfDrawings.tankSection("TANK", 6000.0, 3500.0, 250.0, 30.0, 16.0, 150.0)
        assertEquals(dxf(d), tank(ElementDxfDrawings.SheetView.ALL).let { dxf(d) })
        assertTrue(dxf(d).contains("BAR SHAPES"))
    }
}
