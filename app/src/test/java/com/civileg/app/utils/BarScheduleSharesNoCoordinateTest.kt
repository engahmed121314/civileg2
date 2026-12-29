package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No two strings in the bar schedule share a coordinate.
 *
 * The overlap gate measures the exported sheet and reports the pairs; this pins the same rule inside the build, on a
 * known row set, so a column width or a row pitch that puts the TOTAL label, the total value or a cell on top of
 * another string fails here instead of on a sheet. It cannot fail on the code as it stands if the arithmetic holds;
 * that is the point of adding it before the next change rather than after.
 *
 * The rows are the ones the footing sheet fed the same function, which is the densest set the app draws: dia 18, cut
 * 4109.9, spacing 111, counts 111 and 19, weights 156.0 and 168.3, total 324.3.
 */
class BarScheduleSharesNoCoordinateTest {

    private data class Placed(val text: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
        /** Area the two boxes share, mm squared. Touching edges share none. */
        fun sharedWith(o: Placed): Double {
            val ix = minOf(x1, o.x1) - maxOf(x0, o.x0)
            val iy = minOf(y1, o.y1) - maxOf(y0, o.y0)
            return if (ix > 0.0 && iy > 0.0) ix * iy else 0.0
        }
    }

    /** Every TEXT entity in the rendered DXF, with the box its glyphs occupy at the height it prints at. */
    private fun texts(dxf: String): List<Placed> {
        val out = mutableListOf<Placed>()
        val lines = dxf.split("\n")
        var i = 0
        var pending = false
        var x = 0.0
        var y = 0.0
        var h = 0.0
        var value: String? = null
        while (i < lines.size - 1) {
            val code = lines[i].trim()
            val arg = lines[i + 1]
            if (code == "0") {
                if (pending && value != null && h > 0.0) {
                    // The exporter draws a string at 0.62 of its height per character, the same measure it places by.
                    val w = value.length.coerceAtLeast(1) * 0.62 * h
                    out.add(Placed(value, x, y, x + w, y + h))
                }
                pending = arg.trim() == "TEXT"
                x = 0.0; y = 0.0; h = 0.0; value = null
            } else if (pending) {
                when (code) {
                    "10" -> x = arg.trim().toDoubleOrNull() ?: x
                    "20" -> y = arg.trim().toDoubleOrNull() ?: y
                    "40" -> h = arg.trim().toDoubleOrNull() ?: h
                    "1" -> value = arg
                }
            }
            i += 2
        }
        if (pending && value != null && h > 0.0) {
            val w = value.length.coerceAtLeast(1) * 0.62 * h
            out.add(Placed(value, x, y, x + w, y + h))
        }
        return out
    }

    private fun scheduleDxf(widthMm: Double): String {
        val rows = listOf(
            ElementDxfDrawings.BarShape(
                mark = "1",
                path = listOf(0.0 to 0.0, 4109.9 to 0.0),
                diameterMm = 18.0, spacingMm = 111.0, count = 111, cutMm = 4109.9, weightKg = 156.0
            ),
            ElementDxfDrawings.BarShape(
                mark = "2",
                path = listOf(0.0 to 0.0, 4109.9 to 0.0),
                diameterMm = 18.0, spacingMm = 111.0, count = 19, cutMm = 4109.9, weightKg = 168.3
            )
        )
        val drawing = DxfDrawable { ex ->
            ElementDxfDrawings.barShapesPanel(
                ex, left = 100.0, top = 2400.0, width = widthMm, height = 1800.0,
                shapes = rows, heading = "BAR SCHEDULE", includeTable = true
            )
        }
        return DxfExporter().renderToString(drawing)
    }

    @Test
    fun `no two strings in the schedule share a coordinate`() {
        for (width in listOf(1500.0, 2600.0, 4000.0)) {
            val placed = texts(scheduleDxf(width))
            assertTrue("the schedule drew no strings at width $width", placed.size >= 8)
            val clashes = mutableListOf<String>()
            for (a in placed.indices) {
                for (b in a + 1 until placed.size) {
                    val shared = placed[a].sharedWith(placed[b])
                    if (shared > 0.0) {
                        clashes.add(
                            "'${placed[a].text}' at (${placed[a].x0}, ${placed[a].y0}) shares $shared mm2 with " +
                                "'${placed[b].text}' at (${placed[b].x0}, ${placed[b].y0}) at width $width"
                        )
                    }
                }
            }
            assertTrue("strings share a box: " + clashes.joinToString("; "), clashes.isEmpty())
        }
    }
}
