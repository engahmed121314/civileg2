// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The retaining wall sheet's dimension strings print at the paper height.
 *
 * This sheet goes through a4Notes, which wrote its dimensions before any scale was chosen and never handed the flush a
 * denominator: run 50241243951 measured 11 strings on it, 4 at 0.45 mm and 7 at 1.275 mm, while the sheet's own body
 * text printed at 2.50 mm. The failure is invisible from the code that writes it - the DIMSTYLE table says 2.5 model mm
 * for every family member, so an assertion on the table passes while the entity on the sheet carries 0.45.
 *
 * The assertions read the exported text, not the writer, and they are the same ones the column sheet already carries.
 */
class RetainingWallSheetPaperTest {

    private fun dxf(): String = DxfExporter().renderToString(
        ElementDxfDrawings.retainingWallSection(
            "WALL", 2000.0, 400.0, 4000.0, 400.0, 50.0, 16.0, 166.7,
            stemTopThicknessMm = 250.0, toeLengthMm = 600.0,
            toeBars = ElementDxfDrawings.BarsPerM(16.0, 6),
            heelBars = ElementDxfDrawings.BarsPerM(16.0, 7),
            distBars = ElementDxfDrawings.BarsPerM(12.0, 4)
        )
    )

    private fun texts(dxf: String): List<String> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<String>()
        var entity = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            if (code == "0") entity = value
            else if (code == "1" && (entity == "TEXT" || entity == "MTEXT")) out.add(value)
        }
        return out
    }

    /**
     * Every dimension string on the sheet, in millimetres of paper.
     *
     * A dimension string is one the exporter queued as a dimension, and the queue writes two things: a DIMENSION entity
     * naming its style, and a TEXT carrying the same value. Selecting by the DIMENSIONS layer instead counts the sheet's
     * in-drawing marks, which share that layer - so the DIMENSION entities define the values, and only TEXT whose string
     * is one of those values counts. The native entities carry their height in the style x the sheet scale, converted
     * the same way, and only for the styles an entity actually names.
     */
    private fun dimensionHeightsOnPaper(dxf: String): List<Double> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val denominator = texts(dxf).firstOrNull { it.startsWith("SCALE: 1:") }
            ?.removePrefix("SCALE: 1:")?.trim()?.toIntOrNull() ?: return emptyList()

        val dimensionValues = HashSet<String>()
        val dimensionStyles = HashSet<String>()
        var entity = ""; var value = ""; var style = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "DIMENSION") {
                        if (value.isNotBlank()) dimensionValues.add(value)
                        if (style.isNotBlank()) dimensionStyles.add(style)
                    }
                    entity = v; value = ""; style = ""
                }
                "1" -> if (entity == "DIMENSION") value = v
                "3" -> if (entity == "DIMENSION") style = v
            }
        }
        if (entity == "DIMENSION") {
            if (value.isNotBlank()) dimensionValues.add(value)
            if (style.isNotBlank()) dimensionStyles.add(style)
        }

        val out = ArrayList<Double>()
        entity = ""; var h = 0.0; var text = ""
        i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "TEXT" && h > 0.0 && text in dimensionValues) out.add(h / denominator)
                    entity = v; h = 0.0; text = ""
                }
                "40" -> h = v.toDoubleOrNull() ?: 0.0
                "1" -> text = v
            }
        }
        if (entity == "TEXT" && h > 0.0 && text in dimensionValues) out.add(h / denominator)
        dimensionStyles.forEach { name ->
            Regex("RBCT DIM (\\d+)").find(name)?.let { m ->
                out.add(SheetPaper.BODY_TEXT_MM * m.groupValues[1].toInt() / denominator)
            }
        }
        return out
    }

    @Test
    fun `every dimension string prints at or above the 2 mm floor`() {
        val dxf = dxf()
        val heights = dimensionHeightsOnPaper(dxf)
        assertTrue("the sheet must carry dimension strings to measure", heights.isNotEmpty())
        val smallest = heights.min()
        assertTrue(
            "a dimension string on the retaining wall prints at $smallest mm on paper; the floor is 2.0 mm. " +
                "Heights found: $heights",
            smallest >= 2.0
        )
    }
}
