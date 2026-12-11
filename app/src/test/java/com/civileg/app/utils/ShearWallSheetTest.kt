package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear wall sheet is what the report now carries, so these are the properties the report depends on: the bars the
 * design selected, the thickness, and the lines the view model writes into it (code, verdict, every check).
 *
 * The sheet draws its bars from the spacing parameters, which the view model reads from the result - so a bar change
 * follows into the report on its own, with no second copy of the design in the drawing code.
 */
class ShearWallSheetTest {
    private fun sheet(verticalSpacingMm: Double = 200.0) = ElementDxfDrawings.wallElevation(
        title = "SHEAR WALL FLANGE",
        widthMm = 4000.0,
        heightMm = 3000.0,
        coverMm = 40.0,
        verticalBarDiaMm = 16.0,
        verticalSpacingMm = verticalSpacingMm,
        horizontalBarDiaMm = 12.0,
        horizontalSpacingMm = 250.0,
        thicknessMm = 300.0,
        summaryLines = listOf("CODE: ECP", "VERDICT: PASS", "VERTICAL STEEL: 1.234 / 1.000 kN PASS")
    )

    private fun region(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        val s = dxf.indexOf("2\nENTITIES")
        return dxf.substring(s, dxf.indexOf("0\nENDSEC\n", s))
    }

    private fun count(dxf: String, entity: String): Int = Regex("\n0\n$entity\n").findAll(dxf).count()

    @Test fun carriesTheBarsTheThicknessAndTheVerdictLines() {
        val e = region(sheet())
        assertTrue(e.contains("SHEAR WALL FLANGE"))
        assertTrue(e.contains("VERT Ø16 @ 200"))
        assertTrue(e.contains("HORZ Ø12 @ 250"))
        assertTrue(e.contains("WALL THICKNESS 300 mm"))
        // The lines the view model builds from the result: the code, the verdict and the check rows.
        assertTrue(e.contains("CODE: ECP"))
        assertTrue(e.contains("VERDICT: PASS"))
        assertTrue(e.contains("VERTICAL STEEL: 1.234 / 1.000 kN PASS"))
    }

    @Test fun theBarCountFollowsTheSpacingTheDesignGives() {
        // 4000 wide, 40 cover: at 200 mm the bars sit at 40, 240 ... 3840 - 20 of them; at 400 mm, 40, 440 ... 3840 - 10.
        // The difference is the only thing the spacing changes, so the sheet's line count moves by exactly 10.
        val wide = count(region(sheet(200.0)), "LINE")
        val sparse = count(region(sheet(400.0)), "LINE")
        assertEquals(10, wide - sparse)
    }
}
