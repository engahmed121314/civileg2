// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.drawing.SheetPaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The column sheet is a piece of paper.
 *
 * It used to frame itself with `sheetFrame(contentWidth, contentHeight)`, which sizes the border to the drawing
 * instead of to a page. The sheet then measured about 7.4 m across, the notes band measured 97.5 mm of model text,
 * and the raster that reached the PDF printed at about 1 mm. The measured evidence is in the exported DXF: its notes
 * sat at a 97.5 mm text height, which is exactly `heightMm * 0.025` for a 3.9 m sheet - the "nothing fits A4" branch
 * of the notes block, taken because the extra frame had inflated the extent past every standard scale.
 *
 * These assertions read the exported text, not the code that writes it.
 */
class ColumnSheetPaperTest {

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
     * The sheet as exported text, and the same text on disk.
     *
     * A red on this sheet used to say only that a number was wrong: the DXF was built in memory and thrown away, so
     * nobody could look at the drawing that produced it without a round trip. It is written next to the report the way
     * [FlatSlabDxfSheetTest] already writes its panel, so the next red carries its own evidence in the artifact.
     */
    private fun dxf(): String {
        val dxf = DxfExporter().renderToString(
            ElementDxfDrawings.columnSheet(
                title = "COLUMN RECTANGULAR",
                widthMm = 300.0, depthMm = 300.0, heightMm = 3000.0,
                coverMm = 40.0, barDiaMm = 12.0, barCount = 8,
                tieDiaMm = 10.0, tieSpacingMm = 180.0, fyMpa = 420.0, lapMm = 596.4,
                reviewNotes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        )
        File("build/reports/tests/dxf").mkdirs()
        File("build/reports/tests/dxf/column-sheet.dxf.txt").writeText(dxf)
        return dxf
    }

    @Test
    fun `the sheet states a standard plot scale`() {
        val scale = texts(dxf()).firstOrNull { it.startsWith("SCALE: 1:") }
        assertTrue("the sheet must state a plot scale, not NTS: $scale", scale != null)
        val denominator = scale!!.removePrefix("SCALE: 1:").trim().toIntOrNull()
        assertTrue("1:$denominator is not a standard scale", denominator in SheetPaper.STANDARD_SCALES)
    }

    /** The bounding box of every LWPOLYLINE on the SHEET layer, in file order. */
    private fun sheetFrameBoxes(dxf: String): List<DoubleArray> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        var entity = ""
        var layer = ""
        var inSheet = false
        val pts = ArrayList<Pair<Double, Double>>()
        val out = ArrayList<DoubleArray>()
        var pendingX: Double? = null
        fun flush() {
            if (inSheet && pts.size >= 2) {
                val bx0 = pts.minOf { it.first }; val bx1 = pts.maxOf { it.first }
                val by0 = pts.minOf { it.second }; val by1 = pts.maxOf { it.second }
                out.add(doubleArrayOf(bx0, by0, bx1, by1))
            }
            pts.clear(); inSheet = false
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val value = lines[i + 1].trim(); i += 2
            when (code) {
                "0" -> {
                    flush()
                    entity = value
                    layer = ""
                }
                "8" -> layer = value
                "10" -> { if (entity == "LWPOLYLINE") { pendingX = value.toDoubleOrNull(); if (layer == "SHEET") inSheet = true } }
                "20" -> {
                    val x = pendingX
                    if (entity == "LWPOLYLINE" && x != null) {
                        value.toDoubleOrNull()?.let { pts.add(x to it) }
                        pendingX = null
                    }
                }
            }
        }
        flush()
        return out
    }

    @Test
    fun `the border is the sheet's own paper at the scale it prints`() {
        val dxf = dxf()
        val all = texts(dxf)
        val scale = all.firstOrNull { it.startsWith("SCALE: 1:") }
        assertTrue("the sheet must state a plot scale, not NTS: $all", scale != null)
        val d = scale!!.removePrefix("SCALE: 1:").trim().toDouble()
        val boxes = sheetFrameBoxes(dxf)
        assertEquals("the sheet must have exactly one border on the SHEET layer, found: $boxes", 1, boxes.size)
        val box = boxes.first()
        val widthPaperMm = (box!![2] - box[0]) / d
        val heightPaperMm = (box[3] - box[1]) / d
        // The paper is SheetPaper.SHEET - the one constant the exporter lays every sheet out against - so a border
        // that measures anything else is not that paper. Named here as the object rather than as a size: a test that
        // hardcoded 297 or 420 would fail again the next time the paper moves, which is the whole point of the move.
        assertEquals(SheetPaper.SHEET.widthMm, widthPaperMm, 1.0)
        assertEquals(SheetPaper.SHEET.heightMm, heightPaperMm, 1.0)
    }

    @Test
    fun `the sheet prints its own notes, not a substitute caption`() {
        val dxf = dxf()
        val all = texts(dxf)
        assertTrue("the review notice belongs on the sheet: $all", all.any { it.startsWith("REVIEW ONLY") })
        // The units caption, pinned by what it has to do rather than by its wording: it must be on the sheet and it must
        // print at the paper floor or above. The long form of this caption capped at 1.678 mm in its column - under the
        // 2.0 mm floor - and a test that asserted the words could not see that. Shortening or lengthening it is allowed;
        // dropping it under the floor is not.
        val units = textHeights(dxf).filter { it.first.contains("ALL DIMENSIONS") }
        assertTrue("the title block must carry a units caption: $all", units.isNotEmpty())
        val denominator = all.firstOrNull { it.startsWith("SCALE: 1:") }?.removePrefix("SCALE: 1:")?.trim()?.toDouble()
        assertTrue("the sheet must state a plot scale for the caption to be measured against: $all", denominator != null)
        units.forEach { (caption, height) ->
            val onPaper = height / denominator!!
            assertTrue(
                "the units caption '$caption' prints at %.3f mm on paper, under the %.1f mm floor".format(onPaper, 2.0),
                onPaper >= 2.0 - 1e-6
            )
        }
    }

    /** Every TEXT/MTEXT entity as (text, height in model units), in the order the sheet writes them. */
    private fun textHeights(dxf: String): List<Pair<String, Double>> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<Pair<String, Double>>()
        var entity = ""
        var text: String? = null
        var height: Double? = null
        var i = 0
        fun flush() {
            val t = text
            val h = height
            if ((entity == "TEXT" || entity == "MTEXT") && t != null && h != null) out.add(t to h)
            text = null
            height = null
        }
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            if (code == "0") {
                flush()
                entity = value
            } else if (entity == "TEXT" || entity == "MTEXT") {
                if (code == "1") text = value
                else if (code == "40") height = value.toDoubleOrNull()
            }
        }
        flush()
        return out
    }

    /**
     * The dimension strings on the sheet print at the paper height, not at whatever scale the flush happened to run at.
     *
     * The failure this pins was invisible: the DIMSTYLE table says 2.5 model mm for every family member, so an assertion
     * on the table passes while the entity on the sheet carries 1.07 mm. These read the exported text heights and divide
     * by the denominator the sheet states.
     */
    private fun dimensionHeightsOnPaper(dxf: String): List<Double> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val denominator = texts(dxf).firstOrNull { it.startsWith("SCALE: 1:") }
            ?.removePrefix("SCALE: 1:")?.trim()?.toIntOrNull() ?: return emptyList()

        // A dimension string is one the exporter queued as a dimension, and the queue writes two things: a DIMENSION
        // entity naming its style, and a TEXT string carrying the same value. Selecting by the DIMENSIONS layer instead
        // counts the sheet's in-drawing marks, which share that layer and print at 65 and 130 model mm - that is where
        // the "1.3 mm" and "0.65 mm" failures came from, three real strings beside six marks. So the DIMENSION entities
        // define the values, and only TEXT whose string is one of those values counts.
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
        entity = ""; var layer = ""; var h = 0.0; var text = ""
        i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val v = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "TEXT" && h > 0.0 && text in dimensionValues) out.add(h / denominator)
                    entity = v; layer = ""; h = 0.0; text = ""
                }
                "8" -> layer = v
                "40" -> h = v.toDoubleOrNull() ?: 0.0
                "1" -> text = v
            }
        }
        if (entity == "TEXT" && h > 0.0 && text in dimensionValues) out.add(h / denominator)
        // The native entities carry their height in the style x the sheet scale, so they are converted the same way.
        // Only the styles the dimensions actually name - the DIMSTYLE table carries the whole family whether it is used
        // or not, so scanning the file for "RBCT DIM n" would count styles no entity references.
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
            "a dimension string prints at $smallest mm on paper; the floor is 2.0 mm. Heights found: $heights",
            smallest >= 2.0
        )
    }

    @Test
    fun `a sheet whose geometry forces another scale still prints its dimensions at the floor`() {
        // A taller, slender column fits at a larger denominator than the 3 m case, so this is the case where a
        // provisional flush would have written the strings one paper step off.
        val dxf = DxfExporter().renderToString(
            ElementDxfDrawings.columnSheet(
                title = "COLUMN RECTANGULAR",
                widthMm = 250.0, depthMm = 250.0, heightMm = 6000.0,
                coverMm = 40.0, barDiaMm = 16.0, barCount = 8,
                tieDiaMm = 10.0, tieSpacingMm = 200.0, fyMpa = 420.0, lapMm = 596.4,
                reviewNotes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        )
        val heights = dimensionHeightsOnPaper(dxf)
        assertTrue("the taller sheet must carry dimension strings", heights.isNotEmpty())
        assertTrue("the taller sheet prints a dimension at ${heights.min()} mm on paper", heights.min() >= 2.0)
    }
}
