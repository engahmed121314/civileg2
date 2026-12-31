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
        val perVerticalFace: Int = 0,
        /**
         * The boundary the bars sit on, when the section is a polygon: the outline offset inward by the same edge
         * distance [points] uses, which is where the tie is drawn and what its cut length is measured along. Null for a
         * placement that was refused, and for the rectangular and circular rules, whose boundary is not a polygon here.
         */
        val insetPoints: List<Pair<Double, Double>>? = null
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

    /**
     * Plan positions of the longitudinal bars of a circular column: [count] bars equally spaced on the bar-centre circle
     * of radius D/2 - cover - tie diameter - bar diameter/2, which is the edge distance the bar-fit check uses and the
     * radius the DXF circular section draws at. The angle starts at pi/2 - the top of the circle - and steps 2 pi / count,
     * which is the start the sheet has always used; the screen used to start at 0, so its ring was rotated a quarter turn
     * from the sheet's as well as wider.
     *
     * This exists because the circular section had two placements: the DXF sheet used the radius above and the screen's
     * own layout used D/2 - cover, one tie diameter and half a bar larger, so the same design drew a wider ring of bars
     * on screen than on the sheet. Both now call this.
     */
    /**
     * Plan positions of the longitudinal bars of a section whose boundary is a polygon - a rectangle, a T, an L.
     *
     * [outlineMm] runs counter-clockwise in the section's own axes (x from the left fibre, y from the bottom one). The
     * bars sit on the boundary offset inward by cover + tie diameter + bar diameter / 2, the same edge distance the
     * rectangular and circular rules use, and they are placed the way a column's own drawing places them: one bar on
     * every convex corner, and none on a re-entrant corner, where the concrete is on the wrong side of the vertex and
     * the bars either side of it stay clear by that same offset.
     *
     * The count is the design's, so the remaining bars after the corners are shared between the runs of boundary
     * between consecutive corners in proportion to their lengths, equally spaced within each run. When the count cannot
     * hold a bar on every convex corner, or the offset boundary does not fit inside the section, [points] is null and
     * [reason] says which - nothing is guessed and no bar is moved onto a corner the section does not have.
     */
    /**
     * [outlineMm] moved inward by [insetMm]: each edge shifted by the inset along its inward normal, consecutive edges
     * joined where their offset lines meet.
     *
     * This is the boundary a tie and the bars inside it follow, and the two use different insets - the bars sit at cover
     * plus the tie plus half a bar, the tie's own centreline at cover plus half a tie - so the offset is one function
     * rather than arithmetic repeated at each caller. [outlineMm] must run counter-clockwise in the section's own axes,
     * which is the convention [ColumnSectionGeometry] keeps; for such an outline the inward normal of an edge is its
     * left normal.
     */
    fun offsetPolygon(outlineMm: List<Pair<Double, Double>>, insetMm: Double): List<Pair<Double, Double>> {
        val n = outlineMm.size
        if (n < 3) return outlineMm
        fun edgeNormal(i: Int): Pair<Double, Double> {
            val (x0, y0) = outlineMm[i]
            val (x1, y1) = outlineMm[(i + 1) % n]
            val len = kotlin.math.hypot(x1 - x0, y1 - y0)
            return if (len <= 0.0) 0.0 to 0.0 else (-(y1 - y0) / len) to ((x1 - x0) / len)
        }
        fun offsetEdge(i: Int): Pair<Pair<Double, Double>, Pair<Double, Double>> {
            val (x0, y0) = outlineMm[i]
            val (x1, y1) = outlineMm[(i + 1) % n]
            val (nx, ny) = edgeNormal(i)
            return ((x0 + insetMm * nx) to (y0 + insetMm * ny)) to ((x1 + insetMm * nx) to (y1 + insetMm * ny))
        }
        fun intersection(
            a: Pair<Pair<Double, Double>, Pair<Double, Double>>,
            b: Pair<Pair<Double, Double>, Pair<Double, Double>>
        ): Pair<Double, Double>? {
            val (p1, p2) = a
            val (p3, p4) = b
            val d1x = p2.first - p1.first; val d1y = p2.second - p1.second
            val d2x = p4.first - p3.first; val d2y = p4.second - p3.second
            val den = d1x * d2y - d1y * d2x
            if (kotlin.math.abs(den) < 1e-9) return null
            val t = ((p3.first - p1.first) * d2y - (p3.second - p1.second) * d2x) / den
            return (p1.first + t * d1x) to (p1.second + t * d1y)
        }
        val out = ArrayList<Pair<Double, Double>>(n)
        for (i in 0 until n) {
            val prev = offsetEdge((i - 1 + n) % n)
            val here = offsetEdge(i)
            out += intersection(prev, here) ?: here.first
        }
        return out
    }

    /**
     * How many convex corners [outlineMm] has: the fewest bars the section can hold, one on each.
     *
     * A T has six and an L five, so a T cannot be placed with the four bars a rectangular column's minimum names - and a
     * count that fails on a T says nothing about the section, only about the count. The design path asks this before it
     * calls a section unformable.
     */
    fun convexCornerCount(outlineMm: List<Pair<Double, Double>>): Int {
        if (outlineMm.size < 3) return 0
        val n = outlineMm.size
        return (0 until n).count { i ->
            val (x0, y0) = outlineMm[(i - 1 + n) % n]
            val (x1, y1) = outlineMm[i]
            val (x2, y2) = outlineMm[(i + 1) % n]
            (x1 - x0) * (y2 - y1) - (y1 - y0) * (x2 - x1) > 0.0
        }
    }

    fun polygon(
        outlineMm: List<Pair<Double, Double>>,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        count: Int
    ): Placement {
        if (outlineMm.size < 3) return Placement(null, "an outline of ${outlineMm.size} vertices is not a section")
        val inset = coverMm + tieDiaMm + barDiaMm / 2.0
        val n = outlineMm.size
        val insetPoints = offsetPolygon(outlineMm, inset)
        // Distance from a point to the outline, and whether it is inside it: the two tests that decide whether the
        // offset boundary is a section at all. A cover that does not fit produces an offset boundary that folds
        // outside the section, which this catches rather than placing bars in the concrete or outside the member.
        fun inside(p: Pair<Double, Double>): Boolean {
            var hit = false
            for (i in 0 until n) {
                val (x0, y0) = outlineMm[i]
                val (x1, y1) = outlineMm[(i + 1) % n]
                if ((y0 > p.second) != (y1 > p.second) &&
                    p.first < (x1 - x0) * (p.second - y0) / (y1 - y0) + x0
                ) hit = !hit
            }
            return hit
        }
        fun distanceToBoundary(p: Pair<Double, Double>): Double {
            var best = Double.MAX_VALUE
            for (i in 0 until n) {
                val (x0, y0) = outlineMm[i]
                val (x1, y1) = outlineMm[(i + 1) % n]
                val dx = x1 - x0; val dy = y1 - y0
                val len2 = dx * dx + dy * dy
                val t = if (len2 <= 0.0) 0.0 else (((p.first - x0) * dx + (p.second - y0) * dy) / len2).coerceIn(0.0, 1.0)
                val d = kotlin.math.hypot(p.first - (x0 + t * dx), p.second - (y0 + t * dy))
                if (d < best) best = d
            }
            return best
        }
        val tolerance = 1e-6
        // Two different failures look alike here and the page should not call them the same thing. A vertex of the
        // offset boundary outside the outline means the boundary folded out through a re-entrant corner. A vertex
        // inside the outline but closer than the edge distance to a face means the section is thinner than twice the
        // edge distance somewhere and the offset boundary has collapsed onto itself.
        val outside = insetPoints.filter { !inside(it) }
        if (outside.isNotEmpty()) {
            return Placement(null, "bar centres at ${"%.0f".format(inset)} mm from the faces do not fit inside this section: the offset boundary leaves it at " + outside.size + " vertex or vertices")
        }
        val collapsed = insetPoints.filter { distanceToBoundary(it) < inset - 1e-6 }
        if (collapsed.isNotEmpty()) {
            return Placement(null, "a ${"%.0f".format(inset)} mm edge distance does not fit this section: it is thinner than twice that at " + collapsed.size + " of its corners, so the boundary the bars would sit on has collapsed")
        }
        // The corners a bar can sit on: a convex turn of the outline, carried onto the offset boundary.
        fun turnAt(i: Int): Double {
            val (x0, y0) = outlineMm[(i - 1 + n) % n]
            val (x1, y1) = outlineMm[i]
            val (x2, y2) = outlineMm[(i + 1) % n]
            return (x1 - x0) * (y2 - y1) - (y1 - y0) * (x2 - x1)
        }
        val corners = (0 until n).filter { turnAt(it) > 0.0 }
        if (count < corners.size) {
            return Placement(null, "$count bars: this section has ${corners.size} corners that each take a bar, so at least that many are needed")
        }
        // One bar per convex corner, then the rest shared between the runs of offset boundary between consecutive
        // corners, in proportion to their lengths and equally spaced within each run.
        data class Run(val from: Int, val to: Int, val length: Double, val bars: MutableList<Pair<Double, Double>>)
        val runs = corners.mapIndexed { k, c ->
            val nextCorner = corners[(k + 1) % corners.size]
            var length = 0.0
            var i = c
            while (true) {
                val a = insetPoints[i]
                val b = insetPoints[(i + 1) % n]
                length += kotlin.math.hypot(b.first - a.first, b.second - a.second)
                if ((i + 1) % n == nextCorner) break
                i = (i + 1) % n
            }
            Run(c, nextCorner, length, mutableListOf(insetPoints[c]))
        }
        val remaining = count - corners.size
        val totalLength = runs.sumOf { it.length }
        if (totalLength <= 0.0) return Placement(null, "the offset boundary has no length, so no spacing can be measured on it")
        // The least centre-to-centre distance the design allows: the bar's own diameter plus the least clear spacing
        // between bars in a column, max(1.5 db, 40 mm). Sharing bars out by length alone puts two of them on top of
        // each other whenever a run of the boundary is shorter than that, so a run's share is capped by what it can
        // hold and the rest goes to runs that can take it.
        val minCentre = barDiaMm + maxOf(1.5 * barDiaMm, 40.0)
        val capacity = runs.map { kotlin.math.max(0, kotlin.math.floor(it.length / minCentre + tolerance).toInt() - 1) }
        if (capacity.sum() < remaining) {
            return Placement(null, "$count bars at ${"%.0f".format(minCentre)} mm centre spacing do not fit on this boundary: its runs hold ${capacity.sum()} between the ${corners.size} corner bars")
        }
        // Share the bars out by largest remainder, so the shares sum to what the design provides.
        val exact = runs.map { remaining * it.length / totalLength }
        val shares = exact.map { kotlin.math.floor(it).toInt() }.toMutableList()
        for (k in shares.indices) shares[k] = kotlin.math.min(shares[k], capacity[k])
        var left = remaining - shares.sum()
        val order = exact.indices.sortedByDescending { exact[it] - shares[it] }
        for (k in order) { if (left <= 0) break; if (shares[k] >= capacity[k]) continue; shares[k]++; left-- }
        while (left > 0) {
            val k = shares.indices.filter { shares[it] < capacity[it] }.maxByOrNull { capacity[it] - shares[it] } ?: break
            shares[k]++; left--
        }
        for ((k, run) in runs.withIndex()) {
            val extra = shares[k]
            if (extra <= 0) continue
            // Walk the run's boundary and put the extra bars at equal spacing between its two corner bars.
            val steps = extra + 1
            var travelled = 0.0
            var target = run.length / steps
            var i = run.from
            while (true) {
                val a = insetPoints[i]
                val b = insetPoints[(i + 1) % n]
                val segLen = kotlin.math.hypot(b.first - a.first, b.second - a.second)
                while (target <= travelled + segLen + tolerance && run.bars.size <= extra) {
                    val t = if (segLen <= 0.0) 0.0 else (target - travelled) / segLen
                    run.bars += (a.first + t * (b.first - a.first)) to (a.second + t * (b.second - a.second))
                    target += run.length / steps
                }
                travelled += segLen
                if ((i + 1) % n == run.to) break
                i = (i + 1) % n
            }
        }
        val points = runs.flatMap { it.bars }
        if (points.size != count) return Placement(null, "the layout rule placed ${points.size} of $count bars")
        // The last word on the layout: no two bars closer than the design's least centre spacing. Every step above
        // is supposed to guarantee it; this is what says so, and it refuses rather than draw bars on top of each other.
        for (i in points.indices) for (j in i + 1 until points.size) {
            val d = kotlin.math.hypot(points[i].first - points[j].first, points[i].second - points[j].second)
            if (d < minCentre - tolerance) {
                return Placement(null, "two bars land ${"%.1f".format(d)} mm apart, under the ${"%.0f".format(minCentre)} mm least centre spacing for ${"%.0f".format(barDiaMm)} mm bars")
            }
        }
        return Placement(points, null, insetPoints = insetPoints)
    }

    fun circular(diameterMm: Double, coverMm: Double, tieDiaMm: Double, barDiaMm: Double, count: Int): Placement {
        if (count < 4) return Placement(null, "$count bars: a circular layout places at least four bars")
        val radius = diameterMm / 2.0 - coverMm - tieDiaMm - barDiaMm / 2.0
        if (radius <= 0.0) return Placement(null, "the bar centre radius is ${"%.1f".format(radius)} mm on a ${"%.0f".format(diameterMm)} mm diameter with ${"%.0f".format(coverMm)} mm cover")
        val cx = diameterMm / 2.0
        val cy = diameterMm / 2.0
        val pts = (0 until count).map { i ->
            val angle = Math.PI / 2.0 + 2.0 * Math.PI * i / count
            (cx + radius * Math.cos(angle)) to (cy + radius * Math.sin(angle))
        }
        return Placement(pts, null, perHorizontalFace = 0, perVerticalFace = 0)
    }

    /**
     * The placement of a column's bars, from the section and the steel the design produced.
     *
     * One rule for both column pages: the layout the capacity is computed from is the layout the note beside it
     * describes. A circle's bars are not placed on a rectangle's perimeter - the compression zone of a circular
     * section is taken as the equivalent square, and that is said here rather than guessed at a call site - and a
     * provided area that is not the bar count times the bar area is not placed either.
     */
    fun forSection(
        circular: Boolean, widthMm: Double, depthMm: Double, coverMm: Double,
        tieDiaMm: Double, barDiaMm: Double, count: Int, steelAreaMm2: Double
    ): Placement {
        val barAreaMm2 = Math.PI * barDiaMm * barDiaMm / 4.0
        val tie = if (tieDiaMm > 0.0) tieDiaMm else 10.0
        return when {
            circular -> Placement(null,
                "circular section: the layout rule places bars on the rectangle perimeter, and the compression zone of a circular section is taken as the equivalent square")
            Math.abs(count * barAreaMm2 - steelAreaMm2) > 0.005 * steelAreaMm2 + 1.0 ->
                Placement(null,
                    "provided steel ${"%.0f".format(steelAreaMm2)} mm2 is not $count bars x ${"%.0f".format(barAreaMm2)} mm2")
            else -> rectangular(widthMm, depthMm, coverMm, tie, barDiaMm, count)
        }
    }

    /** Bars grouped into rows by their coordinate along the bending direction: (distance from the face, total area of the row). */
    fun rows(coordinates: List<Double>, barAreaMm2: Double): List<Pair<Double, Double>> =
        coordinates.groupBy { Math.round(it * 100.0) / 100.0 }
            .map { (c, l) -> c to l.size * barAreaMm2 }
            .sortedBy { it.first }
}
