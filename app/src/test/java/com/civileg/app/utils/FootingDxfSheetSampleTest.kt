package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Writes a real footing sheet so the DXF validator has a file to audit, and so the layout the app
 * produces is the thing under the guard.
 *
 * The sheet comes from [ElementDxfDrawings.footingSheet], the builder the footing page calls, with
 * the page's own arguments: 850 x 1350 x 600, 75 mm cover, Dia 16 bars. The text is produced by
 * [DxfExporter.renderToString], which is the body of the page's `exportDxf`, so the bytes are the
 * page's bytes; the file is written here rather than through `exportDxf` because that path spends
 * the free-trial drawing quota, and a guard must not be a quota test.
 *
 * The spacing is a drawing input. The page passes the calc's reinforcementBottom.spacing; this
 * sample passes 150 mm, the value the other footing sheet tests use.
 */
class FootingDxfSheetSampleTest {

    private val outDir = File("build/reports/tests/dxf")

    private fun sheet() = ElementDxfDrawings.footingSheet(
        title = "FOOTING Isolated",
        widthMm = 850.0,
        lengthMm = 1350.0,
        thicknessMm = 600.0,
        coverMm = 75.0,
        barDiaMm = 16.0,
        barSpacingMm = 150.0,
        columnWidthMm = 400.0,
        columnDepthMm = 400.0,
        fyMpa = 420.0,
        fcuMpa = 30.0,
        code = "SBC",
        soilPressureKpa = 150.0,
        codeLabel = "SBC"
    )

    @Test
    fun footing850x1350x600IsWrittenAsADxfTheValidatorCanRead() {
        val dxf = DxfExporter().renderToString(sheet())
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })
        assertTrue("DXF must be terminated", dxf.contains("0\nEOF"))
        assertTrue("the sheet must carry line entities", dxf.contains("\nLINE\n"))
        assertTrue("the sheet must carry text entities", dxf.contains("\nTEXT\n"))
        assertTrue("the sheet must name the footing", dxf.contains("FOOTING Isolated"))

        outDir.mkdirs()
        File(outDir, "footing-850x1350x600.dxf").writeText(dxf)
    }
}
