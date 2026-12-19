package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The box the writer reserves for a string is the box the ink occupies.
 *
 * Tonight's defects were all one shape: a record that described something other than what was drawn. The queue reserved the
 * +x side of a rotation-90 string while the ink is on the -x side, so the box it guarded was empty paper and the real string
 * was free to be overprinted - and nothing in the file could see it until a lint written afterwards compared boxes.
 *
 * These compare the writer's own record against DxfLayoutLint.textBox, which is the tree's existing definition of where a
 * string's ink is. Comparing against that formula rather than re-deriving it here is deliberate: a second derivation would be
 * a second opinion dressed as a check.
 */
class ReservedBoxMatchesInkTest {

    private data class TextRecord(
        val x: Double,
        val y: Double,
        val height: Double,
        val rotation: Double,
        val text: String
    )

    private fun dxfTextsWithRotation(dxf: String): List<TextRecord> {
        // x, y, height, rotation and the string itself for every TEXT entity, in file order.
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<TextRecord>()
        var entity = ""
        var x = 0.0; var y = 0.0; var h = 0.0; var rot = 0.0; var text = ""
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim(); val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    if (entity == "TEXT") out.add(TextRecord(x, y, h, rot, text))
                    entity = value; x = 0.0; y = 0.0; h = 0.0; rot = 0.0; text = ""
                }
                "10" -> x = value.toDoubleOrNull() ?: 0.0
                "20" -> y = value.toDoubleOrNull() ?: 0.0
                "40" -> h = value.toDoubleOrNull() ?: 0.0
                "50" -> rot = value.toDoubleOrNull() ?: 0.0
                "1" -> text = value
            }
        }
        if (entity == "TEXT") out.add(TextRecord(x, y, h, rot, text))
        return out
    }

    private fun assertEveryReservedBoxIsInk(name: String, dxf: String, reserved: List<DoubleArray>) {
        val texts = dxfTextsWithRotation(dxf)
        assertTrue("$name reserved boxes to compare", reserved.isNotEmpty())
        val rotations = texts.map { it.rotation }.toSet()
        assertTrue("$name must carry both a rotation-90 string and a rotation-0 one, or the test proves nothing: $rotations",
            rotations.any { kotlin.math.abs(it - 90.0) < 1.0 } && rotations.any { kotlin.math.abs(it) < 1.0 })
        reserved.forEach { box ->
            val matched = texts.any { t ->
                // The lint's own formula, given the string the writer actually wrote. It has to be the parsed string and
                // not "x".repeat(length): glyphCount collapses "%%c" and "\U+XXXX" to one glyph (DxfLayoutLint.kt:80-82),
                // and fabricated x's count the escape's characters instead - 15 glyphs where the drawn ink is 13. That is
                // how a correct box read as a defect on this test's first run.
                val b = DxfLayoutLint.textBox(t.x, t.y, t.text, t.height, t.rotation)
                kotlin.math.abs(b.x0 - box[0]) < 0.5 && kotlin.math.abs(b.y0 - box[1]) < 0.5 &&
                    kotlin.math.abs(b.x1 - box[2]) < 0.5 && kotlin.math.abs(b.y1 - box[3]) < 0.5
            }
            // The message carries the nearest entities, because "no text entity occupies it" alone does not say whether
            // the box is a stale record, a rounding difference or a text that never reached the file.
            val cx = (box[0] + box[2]) / 2.0
            val cy = (box[1] + box[3]) / 2.0
            val nearest = texts.sortedBy { t ->
                val tx = t.x + 0.31 * t.height * kotlin.math.max(1, t.text.length) * kotlin.math.cos(Math.toRadians(t.rotation))
                val ty = t.y + 0.31 * t.height * kotlin.math.max(1, t.text.length) * kotlin.math.sin(Math.toRadians(t.rotation))
                kotlin.math.hypot(tx - cx, ty - cy)
            }.take(3).joinToString(" | ") { t ->
                "x=${t.x} y=${t.y} h=${t.height} rot=${t.rotation} txt=[${t.text.take(40)}]"
            }
            assertTrue(
                "$name reserved a box that is not the ink: ${box.toList()} - no text entity occupies it; " +
                    "${texts.size} TEXT entities in the file, nearest: $nearest",
                matched
            )
        }
    }

    @Test
    fun `the column sheet reserves the ink, not the mirror of it`() {
        val exporter = DxfExporter()
        val dxf = exporter.renderToString(
            ElementDxfDrawings.columnSheet(
                title = "COLUMN RECTANGULAR",
                widthMm = 300.0, depthMm = 300.0, heightMm = 3000.0,
                coverMm = 40.0, barDiaMm = 12.0, barCount = 8,
                tieDiaMm = 10.0, tieSpacingMm = 180.0, fyMpa = 420.0,
                reviewNotes = listOf("REVIEW ONLY - NOT A FABRICATION DETAIL")
            )
        )
        assertEveryReservedBoxIsInk("column sheet", dxf, exporter.reservedTextBoxes())
    }
}
