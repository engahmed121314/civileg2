package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mesh notes cite the selected code: SBC numbers under SBC, words with no number under ACI. */
class FootingSheetMeshCitationTest {
    private fun dxf(code: String) = DxfExporter().renderToString(
        ElementDxfDrawings.footingSheet(
            title = "FOOTING Isolated", widthMm = 2000.0, lengthMm = 2000.0, thicknessMm = 500.0, coverMm = 75.0,
            barDiaMm = 16.0, barSpacingMm = 150.0, columnWidthMm = 300.0, columnDepthMm = 500.0,
            fyMpa = 420.0, fcuMpa = 30.0, code = code, codeLabel = code
        )
    )

    private val sbcMeshNumbers = listOf("Table 8.6.1.1", "13.3.3.1", "25.2.1", "Table 25.4.2.2")

    @Test fun sbcSheetKeepsItsMeshCitations() {
        val d = dxf("SBC")
        for (n in sbcMeshNumbers) assertTrue(n, d.contains(n))
    }

    @Test fun aciSheetCarriesNoSbcMeshNumber() {
        val d = dxf("ACI")
        for (n in sbcMeshNumbers) assertFalse(n, d.contains(n))
        assertTrue(d.contains("Mesh bar fit in one layer"))
        assertTrue(d.contains("Bottom mesh minimum steel"))
    }

    @Test fun ecpSheetCarriesNoSbcMeshNumber() {
        val d = dxf("ECP")
        for (n in sbcMeshNumbers) assertFalse(n, d.contains(n))
    }
}
