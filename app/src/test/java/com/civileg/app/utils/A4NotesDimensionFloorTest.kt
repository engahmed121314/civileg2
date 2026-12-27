// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every dimension string on an a4Notes sheet prints at the paper height the sheet declares.
 *
 * The failure this pins was invisible on the column sheet and is visible here: the DIMSTYLE table says 2.5 model mm for
 * every family member, so a test against the table passes while the string on the sheet carries a fraction of it. These
 * read the exported text and the dimension entities, convert both by the denominator the title block declares, and fail
 * on the number a reader would actually see.
 *
 * Two writers reach the paper on this path and both are measured: the legacy strings written as TEXT on the DIMENSIONS
 * layer, and the native DIMENSION entities whose height comes from their style x the sheet's scale.
 */
class A4NotesDimensionFloorTest {

    private fun strapFooting(): String = DxfExporter().renderToString(
        ElementDxfDrawings.strapFootingSheet(
            "STRAP FOOTING", 5000.0, 300.0, 600.0, 300.0, 300.0,
            ElementDxfDrawings.StrapPad(1500.0, 1200.0, 500.0, 8, 16.0, 160.0),
            ElementDxfDrawings.StrapPad(1800.0, 1800.0, 550.0, 10, 16.0, 180.0),
            400.0, 700.0, 60.0, 4, 20.0, 3, 20.0, 8.0, 150.0,
            fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
        )
    )

    private fun retainingWall(): String = DxfExporter().renderToString(
        ElementDxfDrawings.retainingWallSection("WALL", 2500.0, 400.0, 4000.0, 300.0, 50.0, 16.0, 150.0)
    )

    /** The denominator the sheet itself declares, from its title block. */
    private fun declaredDenominator(dxf: String): Int {
        val m = Regex("SCALE:\\s*1\\s*:\\s*(\\d+)").find(dxf)
        assertTrue("the sheet must declare a plot scale: no 'SCALE: 1:n' found", m != null)
        return m!!.groupValues[1].toInt()
    }

    /**
     * Paper heights of every dimension string on the sheet: the TEXT strings on the DIMENSIONS layer, and the native
     * DIMENSION entities taken as their style's paper height times the style's scale over the declared denominator.
     */
    private fun dimensionHeightsOnPaper(dxf: String, denominator: Int): List<Double> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<Double>()
        var entity = ""; var layer = ""; var height = 0.0; var style = ""
        fun flushEntity() {
            if (entity == "TEXT" && layer == "DIMENSIONS" && height > 0.0) out.add(height / denominator)
            if (entity == "DIMENSION") {
                // RBCT DIM n is PAPER_TEXT_MM x n in model units; the paper height is that over the denominator.
                val n = Regex("RBCT DIM (\\d+)").find(style)?.groupValues?.get(1)?.toIntOrNull()
                if (n != null) out.add(SheetPaper.BODY_TEXT_MM * n / denominator)
            }
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> { flushEntity(); entity = value; layer = ""; height = 0.0; style = "" }
                "8" -> layer = value
                "40" -> height = value.toDoubleOrNull() ?: 0.0
                "3" -> if (entity == "DIMENSION") style = value
            }
        }
        flushEntity()
        return out
    }

    private fun assertFloor(name: String, dxf: String) {
        val denominator = declaredDenominator(dxf)
        val heights = dimensionHeightsOnPaper(dxf, denominator).sorted()
        assertTrue("$name carries dimension strings to measure", heights.isNotEmpty())
        assertTrue(
            "$name prints dimension strings below the 2.0 mm floor at 1:$denominator: ${heights.filter { it < 2.0 }} mm",
            heights.none { it < 2.0 }
        )
    }

    @Test
    fun `the strap footing sheet prints every dimension string at the floor`() = assertFloor("strap footing", strapFooting())

    @Test
    fun `the retaining wall sheet prints every dimension string at the floor`() = assertFloor("retaining wall", retainingWall())
}
