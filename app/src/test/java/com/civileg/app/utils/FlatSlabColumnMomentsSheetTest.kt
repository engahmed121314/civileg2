// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-2-5-5 item هـ asks the designer for the moment each column takes out of the column-strip negative
 * moment. The engine carries the two totals; this guards the surface a reader actually looks at - the sheet - so a
 * design cannot come out looking complete while the column moment is missing from it.
 *
 * The clause divides each moment between the columns above and below the slab and gives no rule for the division, so
 * the sheet prints totals and says the split is not made. It must never print a share that was not computed, and it
 * must not print a row for a code that forms no column moment at all.
 */
class FlatSlabColumnMomentsSheetTest {

    private fun defaultInput() = FlatSlabInput(
        panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
        lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
        dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
        columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
    )

    private fun sheet(input: FlatSlabInput, code: DesignCode): String {
        val res = CalculationFactory.getFlatSlabDesign(code).design(input)
        return DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203", "fcu = 30.0 MPa (cube)")
        )
    }

    @Test
    fun `the ecp sheet states both column moments and says the split is not made`() {
        val input = defaultInput()
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        val interior = res.columnMomentInterior
        val exterior = res.columnMomentExterior
        assertNotNull("the ECP engine forms the interior column moment", interior)
        assertNotNull("the ECP engine forms the exterior column moment", exterior)

        val dxf = sheet(input, DesignCode.ECP)
        assertTrue("DXF must be ASCII only", dxf.all { it.code < 128 })

        val line = dxf.lines().firstOrNull { it.contains("COLUMN MOMENTS (") }
        assertTrue(
            "the sheet prints no column moment, so a reader sees a complete sheet that is not",
            line != null
        )
        val shown = line ?: ""
        assertTrue("the interior column moment is not the one the result carries: $shown",
            shown.contains("%.1f".format(interior)))
        assertTrue("the exterior column moment is not the one the result carries: $shown",
            shown.contains("%.1f".format(exterior)))
        assertTrue("the line has to name the clause the moment comes from: $shown", shown.contains("6-2-5-5-e"))
        assertTrue("the line has to name the table the share comes from: $shown", shown.contains("TABLE 6-5"))

        val split = dxf.lines().firstOrNull { it.contains("NOT SPLIT") }
        assertTrue(
            "the sheet must say the upper and lower split is not made, not leave a reader to assume one",
            split != null
        )
    }

    @Test
    fun `a code that forms no column moment prints no line for one`() {
        val dxf = sheet(defaultInput(), DesignCode.ACI)
        assertFalse(
            "ACI forms no column moment, so the sheet must carry no line and no row for one",
            dxf.contains("COLUMN MOMENTS")
        )
    }
}
