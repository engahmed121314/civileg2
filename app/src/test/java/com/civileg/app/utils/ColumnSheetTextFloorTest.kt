// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every text the column sheet prints is at or above the floor a reader can read.
 *
 * The failure this pins was measured, not assumed: at 1:50 the artifact of the head before these changes carried text
 * at 87.5 model mm (1.75 mm on paper) - the tie callout on the elevation and the mark numbers in the bar-shapes
 * panel's cells - and 90.0 model mm (1.80 mm) on the section's callout digits. Each was a fraction of the sheet's body
 * height: 0.7 of it, 0.7 of the panel heading, and 0.9 of a callout that was itself passed 0.8 of it.
 *
 * The sheet is rendered through the real exporter and the heights are read off the entities, converted by the
 * denominator the title block declares, so the assertion is on the number a reader would see rather than on any
 * constant the writer uses.
 */
class ColumnSheetTextFloorTest {

    /** The slenderness note the column page passes in, which carries a Greek lambda the DXF font cannot draw. */
    private val slendernessNote =
        "Slender column (\u03BB=13.0 > 10.0): additional moment Madd = Pu x delta added to M2 (ECP 203 6-4-5-2); " +
            "He = 3900 mm from Eq 6-34 (unbraced) with Ho = 3000 mm the clear length (6-4-5-1)"

    private fun columnSheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.columnSheet(
            "COLUMN RECTANGULAR", 300.0, 300.0, 3000.0, 40.0, 20.0, 8, 10.0, 200.0, 400.0, 596.4,
            reviewNotes = listOf(slendernessNote)
        )
    )

    /** The denominator the sheet itself declares, from its title block. */
    private fun declaredDenominator(dxf: String): Int {
        val m = Regex("SCALE:\\s*1\\s*:\\s*(\\d+)").find(dxf)
        assertTrue("the sheet must declare a plot scale: no 'SCALE: 1:n' found", m != null)
        return m!!.groupValues[1].toInt()
    }

    /** Every TEXT string on the sheet, as its height in model millimetres and what it says. */
    private fun texts(dxf: String): List<Pair<Double, String>> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<Pair<Double, String>>()
        var entity = ""
        var height = 0.0
        var value = ""
        fun flush() {
            if (entity == "TEXT" && height > 0.0) out.add(height to value)
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val text = lines[i + 1]
            i += 2
            when (code) {
                "0" -> { flush(); entity = text.trim(); height = 0.0; value = "" }
                "1" -> value = text
                "40" -> height = text.trim().toDoubleOrNull() ?: 0.0
            }
        }
        flush()
        return out
    }

    @Test
    fun `the column sheet prints no text below the floor`() {
        val dxf = columnSheet()
        val denominator = declaredDenominator(dxf)
        val printed = texts(dxf).map { (h, t) -> (h / denominator) to t }.sortedBy { it.first }
        assertTrue("the sheet prints text to measure", printed.isNotEmpty())
        val below = printed.filter { it.first < 1.95 }
        assertTrue(
            "the column sheet prints text below 1.95 mm at 1:$denominator: " +
                below.joinToString("; ") { "%.3f mm '%s'".format(it.first, it.second.take(40)) },
            below.isEmpty()
        )
    }

    @Test
    fun `the slenderness note prints its lambda as a word instead of withholding the line`() {
        val dxf = columnSheet()
        val printed = texts(dxf).map { it.second }
        assertTrue(
            "the slenderness note is missing from the sheet entirely",
            printed.any { it.contains("Slender column") }
        )
        assertTrue(
            "the sheet withheld the slenderness note instead of printing it",
            printed.none { it.contains("cannot draw") }
        )
        assertTrue(
            "the note must spell the slenderness ratio in characters the sheet font has",
            printed.any { it.contains("lambda=13.0") }
        )
    }
}
