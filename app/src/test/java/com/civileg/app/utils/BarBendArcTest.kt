// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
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

    /** Layer of every LINE in the file: the bar legs the arcs sit between. */
    private fun lineLayers(dxf: String): Set<String> {
        val lines = dxf.split("\n")
        val out = LinkedHashSet<String>()
        var i = 0
        while (i + 1 < lines.size) {
            if (lines[i].trim() == "0" && lines[i + 1].trim() == "LINE") {
                var j = i + 2
                while (j + 1 < lines.size && lines[j].trim() != "0") {
                    if (lines[j].trim() == "8") out.add(lines[j + 1].trim())
                    j += 2
                }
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
        // The file carries the office's layer names, not the app's keys: the stair's main bar is drawn on
        // "0_REBAR_BOTTOM", which OfficeLayers maps to SD-Lower RFT. So the arc is held to the layer its bar is
        // actually drawn on, because that is what a plot set or a frozen layer acts on, not the key's spelling.
        val barLayer = OfficeLayers.nameOf("0_REBAR_BOTTOM")
        assertEquals("bottom bars belong on the office's lower reinforcement layer", OfficeLayers.lowerRft.name, barLayer)
        assertTrue("the arc must sit on the layer its bar is drawn on ($barLayer): $found", found.any { it.first == barLayer })
        // And the bend and the bar it belongs to are on one layer in the file, so a reader cannot keep one and drop
        // the other: the arcs' layer is one of the layers the bar legs are drawn on.
        val legs = lineLayers(stair())
        assertTrue(
            "the arc's layer must also carry the bar legs, else a layer freeze separates a bend from its bar: " +
                "arcs $found, legs $legs",
            found.any { it.first == barLayer } && legs.contains(barLayer)
        )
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
