// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.drawing

/**
 * The six drawing primitives a [DrawingScene] can be written to a DXF as, named for the primitives and not for any one
 * exporter, so any writer that can draw these can receive a scene.
 *
 * The scene has eight primitive types. Two of them are compositions rather than new geometry: a Dimension is a line plus
 * its text, and a Leader is a polyline plus its text. [DrawingSceneSink] composes them here, once, so every writer draws
 * a dimension the same way.
 */
interface DxfPrimitiveSink {

    fun line(x1: Double, y1: Double, x2: Double, y2: Double, layer: String)

    fun polyline(points: List<Pair<Double, Double>>, layer: String, closed: Boolean)

    fun circle(centerX: Double, centerY: Double, radius: Double, layer: String)

    fun arc(
        centerX: Double, centerY: Double, radius: Double,
        startAngleDeg: Double, endAngleDeg: Double, layer: String
    )

    fun text(x: Double, y: Double, text: String, heightMm: Double, layer: String, rotationDeg: Double)

    fun rebarDot(centerX: Double, centerY: Double, diameterMm: Double, layer: String)
}

/**
 * Writes a [DrawingScene] into any [DxfPrimitiveSink], one primitive at a time, on the layer the primitive carries.
 *
 * This is what makes the screen, the DXF and the PDF draw the same drawing: the scene is built once from the design's
 * numbers and every output renders that scene instead of re-deriving the geometry.
 */
object DrawingSceneSink {

    /** Height of a dimension's or a leader's text, mm: sheet annotation size, the same on every element. */
    const val ANNOTATION_TEXT_MM = 2.5

    fun emit(scene: DrawingScene, sink: DxfPrimitiveSink) {
        scene.primitives.forEach { p ->
            val layer = p.layer.name
            when (p) {
                is Primitive.Line -> sink.line(p.p1.x, p.p1.y, p.p2.x, p.p2.y, layer)
                is Primitive.Polyline -> sink.polyline(p.points.map { it.x to it.y }, layer, p.isClosed)
                is Primitive.Circle -> sink.circle(p.center.x, p.center.y, p.radius, layer)
                is Primitive.Arc ->
                    sink.arc(p.center.x, p.center.y, p.radius, p.startAngleDeg, p.endAngleDeg, layer)
                is Primitive.Text -> sink.text(p.position.x, p.position.y, p.text, p.heightMm, layer, p.rotationDeg)
                is Primitive.RebarDot -> sink.rebarDot(p.center.x, p.center.y, p.diameterMm, layer)
                // A dimension is its line plus its text, and the text sits at the dimension's own text position, not at
                // either end: that position is what keeps the number clear of the geometry it measures.
                is Primitive.Dimension -> {
                    sink.line(p.p1.x, p.p1.y, p.p2.x, p.p2.y, layer)
                    sink.text(p.textPosition.x, p.textPosition.y, p.text, ANNOTATION_TEXT_MM, layer, 0.0)
                }
                // A leader is its polyline plus its text, and the text sits at the leader's last point.
                is Primitive.Leader -> {
                    sink.polyline(p.points.map { it.x to it.y }, layer, false)
                    p.points.lastOrNull()?.let { sink.text(it.x, it.y, p.text, ANNOTATION_TEXT_MM, layer, 0.0) }
                }
            }
        }
    }
}
