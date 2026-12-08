package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bent bar is drawn with its bend arc, at the radius the bend table gives, and a straight bar is not.
 *
 * The cut lengths are not asserted here because drawing cannot reach them: every one of them is computed from the
 * bar's path by [ElementDxfDrawings.Detailing.cutLength], and the path is what these drawings pass in, not what they
 * draw. The sheets' own tests hold the printed numbers; this one holds the geometry.
 */
class BarBendArcTest {

    private fun stair() = DxfExporter().renderToString(
        ElementDxfDrawings.stairSection(
            "STAIR", 3900.0, 150.0, 14, 160.0, 25.0, 12.0, 150.0, treadCount = 13,
            distBarDiaMm = 10.0, distBarSpacingMm = 200.0, stairWidthMm = 1200.0
        )
    )

    /** Radius and layer of every ARC in the file, read from its own group codes. */
    private fun arcs(dxf: String): List<Pair<String, Double>> {
        val lines = dxf.split("\n")
        val out = ArrayList<Pair<String, Double>>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "0" && lines[i + 1].trim() == "ARC") {
                var layer = ""
                var radius = 0.0
                var j = i + 2
                while (j + 1 < lines.size && lines[j].trim() != "0") {
                    when (lines[j].trim()) {
                        "8" -> layer = lines[j + 1].trim()
                        "40" -> radius = lines[j + 1].trim().toDoubleOrNull() ?: 0.0
                    }
                    j += 2
                }
                out.add(layer to radius)
                i = j
            } else {
                i += 2
            }
        }
        return out
    }

    @Test
    fun aBentBarIsDrawnWithItsBendArcAtTheBendDiameter() {
        val found = arcs(stair())
        assertTrue("the stair sheet must carry ARC entities for the bar bends: $found", found.isNotEmpty())
        // The flight's main bar is 12 mm, so the inside radius is 6 db / 2 = 36 mm on a drawing at model size.
        val expected = ElementDxfDrawings.Detailing.mainBendDia(12.0) / 2.0
        assertTrue("expected an arc of radius $expected among $found", found.any { kotlin.math.abs(it.second - expected) < 1e-6 })
        assertTrue("the arc must sit on a reinforcement layer: $found", found.any { it.first.contains("REBAR", ignoreCase = true) || it.first.contains("DOWEL", ignoreCase = true) })
    }

    /** A sheet whose bars are straight must not grow arcs: the bend is drawn where there is a bend, and nowhere else. */
    @Test
    fun aStraightBarDrawsNoArc() {
        val raft = DxfExporter().renderToString(
            ElementDxfDrawings.raftSheet(
                "RAFT", 6000.0, 3000.0, 600.0, 50.0,
                listOf(Triple(1000.0, 1500.0, Pair(400.0, 400.0))),
                listOf(
                    ElementDxfDrawings.RaftBand("X1", true, 0.0, 3000.0,
                        ElementDxfDrawings.SheetBar(16.0, 21, 150.0), ElementDxfDrawings.SheetBar(12.0, 16, 200.0))
                ),
                listOf("note one")
            )
        )
        val found = arcs(raft)
        assertTrue("a straight bar must not be given a bend arc: $found", found.isEmpty())
    }
}
