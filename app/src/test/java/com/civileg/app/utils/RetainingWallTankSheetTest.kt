package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
                baseThicknessMm = 600.0, baseBars = ElementDxfDrawings.BarsPerM(16.0, 7)
            )
        )
        assertTrue(s.contains("600"))      // base thickness dim, not the wall thickness
        assertTrue(s.contains("4100"))     // 600 + 3500
        assertTrue(s.contains("6250"))     // wall centreline span + one wall thickness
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
}
