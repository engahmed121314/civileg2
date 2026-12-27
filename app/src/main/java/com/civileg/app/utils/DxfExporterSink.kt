// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.drawing.DxfPrimitiveSink

/**
 * Adapts the DXF writer to [DxfPrimitiveSink], so a DrawingScene reaches the file through
 * [com.civileg.app.domain.drawing.DrawingSceneSink] instead of being re-derived for the export.
 *
 * Every method is one forward to the writer's own call, with no arithmetic and no defaults of its own: whatever the
 * writer does with a line is what the scene's line becomes. These six bodies are the only part of the DXF path that
 * cannot be checked in the column slice, because the writer brings the element drawing packages with it.
 */
class DxfExporterSink(private val exporter: DxfExporter) : DxfPrimitiveSink {

    override fun line(x1: Double, y1: Double, x2: Double, y2: Double, layer: String) =
        exporter.addLine2D(x1, y1, x2, y2, layer)

    override fun polyline(points: List<Pair<Double, Double>>, layer: String, closed: Boolean) =
        exporter.addPolyline(points, layer, closed)

    override fun circle(centerX: Double, centerY: Double, radius: Double, layer: String) =
        exporter.addCircle(centerX, centerY, radius, layer)

    override fun arc(
        centerX: Double, centerY: Double, radius: Double,
        startAngleDeg: Double, endAngleDeg: Double, layer: String
    ) = exporter.addArc(centerX, centerY, radius, startAngleDeg, endAngleDeg, layer)

    override fun text(x: Double, y: Double, text: String, heightMm: Double, layer: String, rotationDeg: Double) =
        exporter.addText(x, y, text, heightMm, layer, rotationDeg)

    override fun rebarDot(centerX: Double, centerY: Double, diameterMm: Double, layer: String) =
        exporter.addRebarDot(centerX, centerY, diameterMm, layer)
}
