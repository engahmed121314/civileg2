package com.civileg.app.domain.calculations.column

/**
 * Plan positions of the longitudinal bars of a rectangular column, by the same perimeter rule the column drawing
 * (ElementDxfDrawings.columnSheet) uses: four corner bars, then the remaining bars in symmetric pairs on the faces,
 * each pair going to the horizontal faces when (x1 - x0)/(a + 1) >= (y1 - y0)/(b + 1) and to the vertical faces otherwise;
 * one extra bar on the bottom face when the count is odd. Bar centres lie at cover + tie diameter + bar diameter / 2 from the faces.
 * x runs across the width, y across the depth, both from the section corner (y = 0 is the bottom face).
 * When the rule cannot place the bars, [points] is null and [reason] says why: nothing is guessed.
 */
object ColumnBarPlacement {
    data class Placement(
        val points: List<Pair<Double, Double>>?,
        val reason: String?,
        val perHorizontalFace: Int = 0,
        val perVerticalFace: Int = 0
    ) { val placed: Boolean get() = points != null }

    fun rectangular(widthMm: Double, depthMm: Double, coverMm: Double, tieDiaMm: Double, barDiaMm: Double, count: Int): Placement {
        if (count < 4) return Placement(null, "$count bars: the layout rule places at least four corner bars")
        val inset = coverMm + tieDiaMm + barDiaMm / 2.0
        val x0 = inset; val x1 = widthMm - inset
        val y0 = inset; val y1 = depthMm - inset
        if (!(x1 > x0) || !(y1 > y0)) return Placement(null, "bar centres at ${"%.0f".format(inset)} mm from the faces do not fit inside ${"%.0f".format(widthMm)} x ${"%.0f".format(depthMm)} mm")
        var a = 0 // extra bars on each horizontal face
        var b = 0 // extra bars on each vertical face
        var rem = count - 4
        while (rem >= 2) { if ((x1 - x0) / (a + 1) >= (y1 - y0) / (b + 1)) a++ else b++; rem -= 2 }
        val pts = ArrayList<Pair<Double, Double>>()
        pts += x0 to y0; pts += x1 to y0; pts += x0 to y1; pts += x1 to y1
        for (k in 1..a) pts += (x0 + k * (x1 - x0) / (a + 1)) to y1
        val nBottom = a + (if (rem == 1) 1 else 0)
        for (k in 1..nBottom) pts += (x0 + k * (x1 - x0) / (nBottom + 1)) to y0
        for (k in 1..b) { val yy = y0 + k * (y1 - y0) / (b + 1); pts += x0 to yy; pts += x1 to yy }
        if (pts.size != count) return Placement(null, "the layout rule placed ${pts.size} of $count bars")
        return Placement(pts, null, a, b)
    }

    /** Bars grouped into rows by their coordinate along the bending direction: (distance from the face, total area of the row). */
    fun rows(coordinates: List<Double>, barAreaMm2: Double): List<Pair<Double, Double>> =
        coordinates.groupBy { Math.round(it * 100.0) / 100.0 }
            .map { (c, l) -> c to l.size * barAreaMm2 }
            .sortedBy { it.first }
}
