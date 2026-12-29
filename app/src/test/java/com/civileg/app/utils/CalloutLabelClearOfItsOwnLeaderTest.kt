package com.civileg.app.utils

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No callout label on the flat slab sheet is crossed by the leader that points at it.
 *
 * The failure this pins was measured on the exported sheet of 29 Dec (artifact 18139012941, DXF sha256
 * c59f1f6e...23d2): SECTION A-A's "BOT: 30 T10-100 (COLUMN STRIP 3000)" had its own leader drawn through its last
 * 346 mm - the diagonal from (16000, 10025) to its elbow at (20075, 8950) entered the label's box on the top edge at
 * x 19270 and left it through the right edge at y 9071, crossing the upper 91 mm of the 170 mm string. It read as a
 * strike-through over "STRIP 3000" on the raster.
 *
 * The cause is the placement rule, not that one call site: a label set to the left of its elbow keeps a baseline
 * 0.25h ABOVE the elbow, which is clear only while the leader climbs to the elbow from below. The four TOP labels
 * climb; this BOTTOM one descends, so its body sat under its own line.
 *
 * The boxes are built from the emitted file with the 0.62 advance the exporter books and with each string's rotation
 * read from group 50, and every LINE in the file is tested against every callout box - so a leader that crosses a
 * label anywhere, and any other line that does, is reported rather than assumed absent.
 */
class CalloutLabelClearOfItsOwnLeaderTest {

    private fun sheetDxf(): String {
        val input = FlatSlabInput(
            panelType = PanelType.INTERIOR, designMethod = DesignMethod.DDM,
            lx = 6000.0, ly = 7500.0, slabThickness = 250.0,
            dropThickness = 0.0, dropSizeX = 0.0, dropSizeY = 0.0,
            columnWidth = 400.0, columnDepth = 400.0, fcu = 30.0, fy = 400.0,
            liveLoad = 3.0, floorFinish = 2.0, numberOfFloors = 10, clearCover = 25.0, storyHeight = 3.0
        )
        val res = CalculationFactory.getFlatSlabDesign(DesignCode.ECP).design(input)
        return DxfExporter().renderToString(
            FlatSlabDxfSheet.typicalPanelSheet(input, res, "ECP 203-2025", "fcu = 30.0 MPa (cube)")
        )
    }

    private class Text(val x: Double, val y: Double, val height: Double, val rotation: Double, val body: String) {
        /** The box the string's ink occupies: width from the exporter's own advance, height from group 40. */
        fun box(): DoubleArray {
            val w = body.length * 0.62 * height
            return if (rotation == 0.0) doubleArrayOf(x, y, x + w, y + height)
            else doubleArrayOf(x - height, y, x, y + w)
        }
    }

    private fun texts(dxf: String): List<Text> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<Text>()
        var entity = ""
        var x = 0.0; var y = 0.0; var h = 0.0; var rot = 0.0; var body = ""
        fun flush() {
            if (entity == "TEXT" && body.isNotEmpty()) out.add(Text(x, y, h, rot, body))
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    flush(); entity = value
                    x = 0.0; y = 0.0; h = 0.0; rot = 0.0; body = ""
                }
                "10" -> x = value.toDoubleOrNull() ?: 0.0
                "20" -> y = value.toDoubleOrNull() ?: 0.0
                "40" -> h = value.toDoubleOrNull() ?: 0.0
                "50" -> rot = value.toDoubleOrNull() ?: 0.0
                "1" -> body = value
            }
        }
        flush()
        return out
    }

    private fun segments(dxf: String): List<DoubleArray> {
        val lines = dxf.replace("\r\n", "\n").split('\n')
        val out = ArrayList<DoubleArray>()
        var entity = ""
        var x1 = 0.0; var y1 = 0.0; var x2 = 0.0; var y2 = 0.0
        fun flush() {
            if (entity == "LINE") out.add(doubleArrayOf(x1, y1, x2, y2))
        }
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1].trim()
            i += 2
            when (code) {
                "0" -> {
                    flush(); entity = value
                    x1 = 0.0; y1 = 0.0; x2 = 0.0; y2 = 0.0
                }
                "10" -> x1 = value.toDoubleOrNull() ?: 0.0
                "20" -> y1 = value.toDoubleOrNull() ?: 0.0
                "11" -> x2 = value.toDoubleOrNull() ?: 0.0
                "21" -> y2 = value.toDoubleOrNull() ?: 0.0
            }
        }
        flush()
        return out
    }

    private fun crosses(seg: DoubleArray, box: DoubleArray): Boolean {
        val steps = 800
        for (k in 0..steps) {
            val u = k.toDouble() / steps
            val px = seg[0] + (seg[2] - seg[0]) * u
            val py = seg[1] + (seg[3] - seg[1]) * u
            if (px >= box[0] && px <= box[2] && py >= box[1] && py <= box[3]) return true
        }
        return false
    }

    @Test
    fun noLineIsDrawnThroughACalloutLabel() {
        val dxf = sheetDxf()
        val labels = texts(dxf).filter { it.body.startsWith("TOP:") || it.body.startsWith("BOT:") }
        assertTrue(
            "the sheet must carry the section callouts this test measures; it carried ${labels.map { it.body }}",
            labels.size >= 6
        )
        val segs = segments(dxf)
        assertTrue("the sheet must carry the leader lines this test measures; it carried ${segs.size}", segs.isNotEmpty())
        val struck = ArrayList<String>()
        labels.forEach { t ->
            val b = t.box()
            segs.forEach { s ->
                if (crosses(s, b)) {
                    struck.add(
                        "label '${t.body}' box x %.1f..%.1f y %.1f..%.1f struck by line (%.1f,%.1f)-(%.1f,%.1f)"
                            .format(b[0], b[2], b[1], b[3], s[0], s[1], s[2], s[3])
                    )
                }
            }
        }
        assertTrue("callout labels struck by a line: $struck", struck.isEmpty())
    }
    @Test
    fun noCalloutLabelOverlapsAnotherStringOnTheSheet() {
        // A box-versus-box check, not only box-versus-line: the label that moved to clear its leader moved DOWN, and
        // what is most likely to be where it landed is the sheet's own text - the B-B heading, the notes band, a
        // dimension string. Measured on the 29 Dec artifact with rotation respected: the sheet carries 0 overlapping
        // text pairs, and the moved A-A bottom label overlaps 0 of the 140 strings.
        val all = texts(sheetDxf())
        val labels = all.filter { it.body.startsWith("TOP:") || it.body.startsWith("BOT:") }
        assertTrue(
            "the sheet must carry the callouts this test measures; it carried ${labels.map { it.body }}",
            labels.size >= 6
        )
        val hits = ArrayList<String>()
        labels.forEach { t ->
            val b = t.box()
            all.forEach { o ->
                if (o !== t) {
                    val ob = o.box()
                    val ox = minOf(b[2], ob[2]) - maxOf(b[0], ob[0])
                    val oy = minOf(b[3], ob[3]) - maxOf(b[1], ob[1])
                    if (ox > 0.0 && oy > 0.0) {
                        hits.add("'${t.body}' overlaps '${o.body}' by %.1f x %.1f mm".format(ox, oy))
                    }
                }
            }
        }
        assertTrue("callout labels overlapping another string on the sheet: $hits", hits.isEmpty())
    }
}
