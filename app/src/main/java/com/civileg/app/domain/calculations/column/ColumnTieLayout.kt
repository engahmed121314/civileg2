package com.civileg.app.domain.calculations.column

import kotlin.math.abs

/**
 * How many inner ties a rectilinear column section needs, from the clause rather than from a bar count.
 *
 * ACI 318M-14 25.7.2.3 arranges rectilinear ties by two rules:
 *  - (a) every corner and alternate longitudinal bar shall have lateral support provided by the corner of a tie with an
 *    included angle of not more than 135 degrees;
 *  - (b) no unsupported bar shall be farther than 150 mm clear on each side along the tie from such a laterally
 *    supported bar.
 *
 * The corner bars are supported by the closed tie's own corners. Every other bar on a face is supported only if a tie
 * corner reaches it, so a face whose interior bars are more than 150 mm clear from a supported bar needs an inner tie -
 * a crosstie engaging that bar, or a diamond whose corners land on the mid-face bars. This computes how many such ties
 * are needed and which bars they are for.
 *
 * It exists because the two drawings disagreed: the DXF section added a diamond when the clear gap between bars passed
 * 150 mm, and the Compose section added L-shaped crossties when the bar count passed 8. Two triggers for one clause, so
 * the same design could show an inner tie on the sheet and none on the screen. The count of bars is not the clause's
 * test; the clear distance is.
 */
object ColumnTieLayout {

    /** The clear distance limit of 25.7.2.3(b), mm. */
    const val CLEAR_LIMIT_MM = 150.0

    /** One bar that a tie corner has to reach, given as its position along the face and its plan point. */
    data class UnsupportedBar(val face: String, val alongMm: Double, val x: Double, val y: Double)

    data class Result(
        /**
         * The number of BARS no tie corner reaches - not the number of tie elements. The two differ, and a reader who
         * takes this for a tie count will order twice as many as the section needs: one crosstie drawn across the
         * section supports one bar on each of two opposite faces, so six unsupported bars on a pair of opposite faces
         * are three crossties. The drawing code counts the elements it draws; this counts the bars that need one.
         */
        val unsupportedBars: Int,
        /** The bars no tie corner reaches without an inner tie. */
        val unsupported: List<UnsupportedBar>,
        val clause: String = "ACI 318 25.7.2.3(b)"
    ) {
        val needsInnerTie: Boolean get() = unsupportedBars > 0
    }

    /**
     * @param points the placed bar centres from [ColumnBarPlacement.rectangular], in its order (corners first).
     * @param barDiaMm the longitudinal bar diameter, so a clear distance is measured edge to edge, not centre to centre.
     */
    fun of(points: List<Pair<Double, Double>>, barDiaMm: Double): Result {
        if (points.size < 4) return Result(0, emptyList())
        val eps = 1e-6
        val xs = points.map { it.first }
        val ys = points.map { it.second }
        val minX = xs.min(); val maxX = xs.max()
        val minY = ys.min(); val maxY = ys.max()

        // The four faces, each with its bars ordered along it. A bar on two faces (a corner) is on both lists; it is
        // supported by the tie corner in either case, so it never appears as unsupported.
        data class Face(val name: String, val bars: List<Pair<Double, Double>>, val along: (Pair<Double, Double>) -> Double)
        val faces = listOf(
            Face("top", points.filter { abs(it.second - maxY) < eps }, { it.first }),
            Face("bottom", points.filter { abs(it.second - minY) < eps }, { it.first }),
            Face("left", points.filter { abs(it.first - minX) < eps }, { it.second }),
            Face("right", points.filter { abs(it.first - maxX) < eps }, { it.second })
        )

        val unsupported = mutableListOf<UnsupportedBar>()
        for (face in faces) {
            val ordered = face.bars.sortedBy { face.along(it) }
            if (ordered.size < 3) continue // two bars are the corners: both supported by the tie corner
            // The ends of the face are the tie corners. Walk inward and keep the last supported position.
            var lastSupported = face.along(ordered.first())
            for (i in 1 until ordered.size - 1) {
                val p = ordered[i]
                val a = face.along(p)
                // Clear distance edge to edge: centre distance less one bar diameter.
                if (a - lastSupported - barDiaMm > CLEAR_LIMIT_MM + eps) {
                    unsupported += UnsupportedBar(face.name, a, p.first, p.second)
                    lastSupported = a // the inner tie that reaches this bar becomes the next supported point
                }
            }
        }
        return Result(unsupported.size, unsupported)
    }
}
