package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
        listOf(
            "FLAT SLAB - TYPICAL DESIGNED PANEL (INTERIOR PANEL)",
            "COLUMN STRIP X = 3000", "COLUMN STRIP Y = 3000",
            "C1: 400 x 400",
            "CS-X BOT: 22%%c10@135", "MS-X BOT: 34%%c8@130",
            "CS-Y BOT: 30%%c10@100", "MS-Y BOT: 28%%c8@105",
            "CS-X TOP: 28%%c12@105 (0.30 LN)", "MS-X TOP: 34%%c8@130 (0.22 LN)",
            "CS-Y TOP: 30%%c14@100 (0.30 LN)", "MS-Y TOP: 28%%c8@105 (0.22 LN)",
            "PUNCHING STUDS: 48%%c8@105 (SCHEMATIC)",
            "SECTION A-A (COLUMN STRIP)", "SECTION B-B (MIDDLE STRIP)",
            "VERDICT: NOT ASSESSED - Not assessed: the punching section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Fig 4-14) is not assessed",
            "NO OPENINGS IN THIS DESIGN. OPENINGS NEAR COLUMNS REQUIRE A PUNCHING RECHECK."
        ).forEach { needle -> assertTrue("missing: $needle", dxf.contains(needle)) }
    }
}
