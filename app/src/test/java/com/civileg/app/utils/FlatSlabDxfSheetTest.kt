package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.BbsGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Flat slab typical-panel DXF sheet: ECP default case, ASCII-only output with the fixed callouts. */
class FlatSlabDxfSheetTest {

    private fun defaultInput() = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    @Test
    fun ecpDefaultSheetContainsFixedCallouts() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })
        File("build/reports/tests/dxf").mkdirs()
        File("build/reports/tests/dxf/flatslab-typical-panel.dxf.txt").writeText(dxf)
        // Middle-strip Y bars (3000 mm wide, M = 0.15 M0Y = 96.2 kN.m) sit above the X middle-strip phi8 bars, which are the outer layer, so
        // d = 250 - 25 - 8 - 4 = 213 mm (was 250 - 25 - 12 - 4 = 209 with a fixed phi12 under the Y layer):
        // As,req 1393.5 -> 1367.4 mm2, spacing floor(108.2/5)*5 = 105 -> floor(110.3/5)*5 = 110, bars floor(3000/s) 28 -> 27.
        listOf(
            "FLAT SLAB - TYPICAL DESIGNED PANEL (INTERIOR PANEL)",
            "COLUMN STRIP X = 3000", "COLUMN STRIP Y = 3000",
            "C1: 400 x 400",
            "CS-X BOT: 22%%c10@135", "MS-X BOT: 34%%c8@130",
            "CS-Y BOT: 30%%c10@100", "MS-Y BOT: 27%%c8@110",
            "CS-X TOP: 28%%c12@105 (0.30 LN)", "MS-X TOP: 34%%c8@130 (0.22 LN)",
            "CS-Y TOP: 30%%c14@100 (0.30 LN)", "MS-Y TOP: 27%%c8@110 (0.22 LN)",
            "PUNCHING STUDS: 48%%c8@105 (SCHEMATIC)",
            "SECTION A-A (COLUMN STRIP)", "SECTION B-B (MIDDLE STRIP)",
            "VERDICT: NOT ASSESSED - Not assessed: the punching section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Fig 4-14) is not assessed",
            "NO OPENINGS IN THIS DESIGN. OPENINGS NEAR COLUMNS REQUIRE A PUNCHING RECHECK."
        ).forEach { needle -> assertTrue("missing: $needle", dxf.contains(needle)) }
    }

    /**
     * The schedule belongs on the sheet, inside the frame: the DXF file, the PDF drawing page and
     * the app's DXF view all render the drawing alone, so a block appended below the border by
     * DxfExporter would sit outside the sheet and never reach the PDF page.
     */
    @Test
    fun scheduleIsDrawnOnTheSheetOnceWhenEntriesAreGiven() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val entries = BbsGenerator.generateFlatSlabBbs(
            "FS1", res, input.lx, input.ly, input.clearCover, input.columnWidth, input.columnDepth,
            input.dropThickness > 0.0, sourceSupported = true
        )
        assertTrue("the ECP schedule must issue rows", entries.isNotEmpty())
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)", entries)
        )
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })
        val total = String.format(Locale.US, "%.2f", entries.sumOf { it.totalWeightKg })
        assertTrue("missing schedule banner", dxf.contains("BAR BENDING SCHEDULE (BBS)"))
        assertTrue("missing schedule total", dxf.contains("TOTAL STEEL WEIGHT = $total kg"))
        assertEquals("schedule must be drawn once, on the sheet", 1, dxf.split("BAR BENDING SCHEDULE (BBS)").size - 1)
    }
}
