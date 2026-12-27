// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.drawing

import com.civileg.app.domain.calculations.column.InclinedColumnDetailing
import com.civileg.app.domain.calculations.column.InclinedColumnElevation
import com.civileg.app.domain.calculations.column.InclinedColumnElevationInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.tan

/**
 * The scene reaches a DXF sink primitive by primitive, on the primitive's own layer, with its own numbers.
 *
 * The failure this guards against is not a missing call: it is a bar that lands on the right kind of primitive at the
 * wrong coordinate, or a dimension whose text sits at an end instead of at its text position. Both would pass a call
 * count, so every assertion here checks a layer name and a number.
 */
class DrawingSceneSinkTest {

    private data class Call(val kind: String, val layer: String, val numbers: List<Double>, val text: String = "")

    private class Recorder : DxfPrimitiveSink {
        val calls = mutableListOf<Call>()
        override fun line(x1: Double, y1: Double, x2: Double, y2: Double, layer: String) {
            calls += Call("line", layer, listOf(x1, y1, x2, y2))
        }
        override fun polyline(points: List<Pair<Double, Double>>, layer: String, closed: Boolean) {
            calls += Call("polyline", layer, points.flatMap { listOf(it.first, it.second) } + if (closed) 1.0 else 0.0)
        }
        override fun circle(centerX: Double, centerY: Double, radius: Double, layer: String) {
            calls += Call("circle", layer, listOf(centerX, centerY, radius))
        }
        override fun arc(centerX: Double, centerY: Double, radius: Double, startAngleDeg: Double, endAngleDeg: Double, layer: String) {
            calls += Call("arc", layer, listOf(centerX, centerY, radius, startAngleDeg, endAngleDeg))
        }
        override fun text(x: Double, y: Double, text: String, heightMm: Double, layer: String, rotationDeg: Double) {
            calls += Call("text", layer, listOf(x, y, heightMm, rotationDeg), text)
        }
        override fun rebarDot(centerX: Double, centerY: Double, diameterMm: Double, layer: String) {
            calls += Call("rebarDot", layer, listOf(centerX, centerY, diameterMm))
        }
    }

    private val theta = Math.toRadians(10.0)

    private fun scene(): DrawingScene = InclinedColumnElevation.buildScene(
        InclinedColumnElevationInput(
            widthMm = 300.0, depthMm = 600.0, coverMm = 40.0,
            heightM = 3.0, offsetM = 3.0 * tan(theta), thetaDeg = 10.0, s = 1.0,
            axisLengthMm = 3000.0 / cos(theta),
            barDiaMm = 16.0,
            barsNote = "As = 4 D16 (804 mm2), TIES 10 mm",
            detailing = InclinedColumnDetailing.design(
                clearHeightAlongAxisMm = 3000.0 / cos(theta),
                largerSectionMm = 600.0, smallerSectionMm = 300.0,
                smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
            ),
            designAxialKn = 1500.0, designMomentKnM = 120.0, shearDemandKn = 260.0
        )
    )

    private fun emit(): Pair<DrawingScene, Recorder> {
        val s = scene()
        val r = Recorder()
        DrawingSceneSink.emit(s, r)
        return s to r
    }

    @Test
    fun everyPrimitiveReachesTheSinkAndCompositionsAddTheirOwnParts() {
        val (s, r) = emit()
        val lines = s.primitives.count { it is Primitive.Line }
        val dimensions = s.primitives.count { it is Primitive.Dimension }
        val polylines = s.primitives.count { it is Primitive.Polyline }
        val leaders = s.primitives.count { it is Primitive.Leader }
        val texts = s.primitives.count { it is Primitive.Text }

        assertEquals("a dimension is a line plus its text", lines + dimensions, r.calls.count { it.kind == "line" })
        assertEquals("a leader is a polyline plus its text", polylines + leaders, r.calls.count { it.kind == "polyline" })
        assertEquals("every text, plus one per dimension and one per leader", texts + dimensions + leaders, r.calls.count { it.kind == "text" })
        assertEquals(s.primitives.count { it is Primitive.RebarDot }, r.calls.count { it.kind == "rebarDot" })
        assertEquals(s.primitives.count { it is Primitive.Circle }, r.calls.count { it.kind == "circle" })
        assertEquals(s.primitives.count { it is Primitive.Arc }, r.calls.count { it.kind == "arc" })
    }

    @Test
    fun everyCallCarriesTheLayerOfThePrimitiveItCameFrom() {
        val (s, r) = emit()
        assertEquals(s.layerNames(), r.calls.map { it.layer }.toSet())
        // The L0 dimension and its text are on the DIMENSIONS layer, not on the text layer: a dimension drawn in the wrong
        // colour is a drawing a checker cannot read.
        val l0 = r.calls.filter { it.kind == "text" && it.text == "L0 = 600" }
        assertEquals(2, l0.size)
        assertTrue("the L0 text is a dimension, not a note", l0.all { it.layer == "DIMENSIONS" })
    }

    @Test
    fun aDimensionTextSitsAtItsTextPositionAndALeaderTextAtItsLastPoint() {
        val (s, r) = emit()
        val dim = s.primitives.filterIsInstance<Primitive.Dimension>().first { it.text == "L0 = 600" }
        val dimText = r.calls.first { it.kind == "text" && it.text == "L0 = 600" }
        assertEquals(listOf(dim.textPosition.x, dim.textPosition.y), dimText.numbers.take(2))
        assertTrue("the text is not at either end of the dimension line", dimText.numbers[0] != dim.p1.x || dimText.numbers[1] != dim.p1.y)

        val leader = s.primitives.filterIsInstance<Primitive.Leader>().first { it.text.contains("NO LAP SPLICE") }
        val leaderText = r.calls.first { it.kind == "text" && it.text == leader.text }
        val last = leader.points.last()
        assertEquals(listOf(last.x, last.y), leaderText.numbers.take(2))
    }

    @Test
    fun aBarReachesTheSinkAtItsOwnCoordinates() {
        val (s, r) = emit()
        val bar = s.primitives.filterIsInstance<Primitive.Line>().first { it.layer.name == "0_REBAR_BOTTOM" }
        val call = r.calls.first { it.kind == "line" && it.layer == "0_REBAR_BOTTOM" }
        assertEquals(listOf(bar.p1.x, bar.p1.y, bar.p2.x, bar.p2.y), call.numbers)
        // And the bar is the slanted one, not a horizontal line at the base.
        assertTrue("the bar follows the axis, so its two ends differ in both coordinates", call.numbers[0] != call.numbers[2] && call.numbers[1] != call.numbers[3])
    }
}
