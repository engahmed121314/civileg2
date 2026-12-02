package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Renders the flat slab panel sheet to DXF text for cases 1-8; files land under the uploaded test-report folder. */
class FlatSlabDxfSampleTest {

    private fun input(
        slab: Double = 250.0, lx: Double = 6000.0, col: Double = 400.0, drop: Double = 0.0, live: Double = 3.0
    ) = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = lx, ly = 7500.0, slabThickness = slab,
        dropThickness = drop, dropSizeX = if (drop > 0) 2000.0 else 0.0, dropSizeY = if (drop > 0) 2000.0 else 0.0,
        columnWidth = col, columnDepth = col, fcu = 30.0, fy = 400.0,
        liveLoad = live, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    private val outDir = File("build/reports/tests/dxf").also { it.mkdirs() }

    private fun run(name: String, code: DesignCode, label: String, inp: FlatSlabInput) {
        val res = CalculationFactory.getFlatSlabDesign(code).design(inp)
        val dxf = DxfExporter().renderToString(
            FlatSlabDxfSheet.build("FLAT SLAB ${inp.panelType.displayName}", inp, res, label, code == DesignCode.ECP)
        )
        File(outDir, "flatslab-$name.dxf.txt").writeText(dxf)
        assertTrue("$name: empty DXF", dxf.contains("ENTITIES") && dxf.length > 1000)
    }

    @Test fun case1_ecpDefault() = run("case1-ecp-default", DesignCode.ECP, "ECP 203", input())
    @Test fun case2_slab100() = run("case2-slab100", DesignCode.ECP, "ECP 203", input(slab = 100.0))
    @Test fun case3_lx7() = run("case3-lx7000", DesignCode.ECP, "ECP 203", input(lx = 7000.0))
    @Test fun case4_col500() = run("case4-col500", DesignCode.ECP, "ECP 203", input(col = 500.0))
    @Test fun case5_drop() = run("case5-drop", DesignCode.ECP, "ECP 203", input(drop = 100.0))
    @Test fun case6_live25() = run("case6-live25", DesignCode.ECP, "ECP 203", input(live = 25.0))
    @Test fun case7_sbc() = run("case7-sbc", DesignCode.SBC, "SBC 304", input())
    @Test fun case8_aci() = run("case8-aci", DesignCode.ACI, "ACI 318", input())
}
