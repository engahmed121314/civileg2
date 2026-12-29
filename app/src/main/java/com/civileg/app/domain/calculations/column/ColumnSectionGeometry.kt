package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A section's boundary as an ordered polygon: counter-clockwise, in the section's own axes.
 *
 * The area, the centroid and the perimeter are the shoelace integrals of the vertices, so a polygon that is not the
 * section shows up as a disagreement with [ColumnSectionGeometry]'s own numbers rather than as a second set of numbers
 * that happens to be plausible.
 */
data class Outline(val pointsMm: List<Pair<Double, Double>>) {
    init {
        require(pointsMm.size >= 3) { "an outline needs at least three vertices, got " + pointsMm.size }
    }

    /** Twice the signed area; positive for the counter-clockwise order the sections are written in. */
    private val crossSum: Double
        get() {
            var sum = 0.0
            for (i in pointsMm.indices) {
                val (x0, y0) = pointsMm[i]
                val (x1, y1) = pointsMm[(i + 1) % pointsMm.size]
                sum += x0 * y1 - x1 * y0
            }
            return sum
        }

    val areaMm2: Double get() = kotlin.math.abs(crossSum) / 2.0

    /** The centroid, measured from the same origin the vertices are: (x, y) in mm. */
    val centroidMm: Pair<Double, Double>
        get() {
            var cx = 0.0
            var cy = 0.0
            for (i in pointsMm.indices) {
                val (x0, y0) = pointsMm[i]
                val (x1, y1) = pointsMm[(i + 1) % pointsMm.size]
                val cross = x0 * y1 - x1 * y0
                cx += (x0 + x1) * cross
                cy += (y0 + y1) * cross
            }
            val a6 = crossSum * 3.0
            return (cx / a6) to (cy / a6)
        }

    /**
     * The signed turn at each vertex: positive at a convex corner of a counter-clockwise outline, negative at a
     * re-entrant one. It is the cross product of the two edges meeting there, so it is also twice the area of the
     * triangle they form, which is what makes the sign meaningful rather than a tolerance.
     */
    private fun turnAt(index: Int): Double {
        val n = pointsMm.size
        val (x0, y0) = pointsMm[(index - 1 + n) % n]
        val (x1, y1) = pointsMm[index]
        val (x2, y2) = pointsMm[(index + 1) % n]
        return (x1 - x0) * (y2 - y1) - (y1 - y0) * (x2 - x1)
    }

    /** The vertices where the outline turns outward: the ones a bar can sit on. */
    val convexCornerIndices: List<Int> get() = pointsMm.indices.filter { turnAt(it) > 0.0 }

    /**
     * The vertices where the outline turns inward. A bar cannot sit on one of these - the concrete is on the wrong side
     * of it - so the placement has to leave them clear and space the bars either side of them.
     */
    val reEntrantCornerIndices: List<Int> get() = pointsMm.indices.filter { turnAt(it) < 0.0 }

    /** The length of the boundary, mm. */
    val perimeterMm: Double
        get() = pointsMm.indices.sumOf { i ->
            val (x0, y0) = pointsMm[i]
            val (x1, y1) = pointsMm[(i + 1) % pointsMm.size]
            kotlin.math.hypot(x1 - x0, y1 - y0)
        }
}

/**
 * The geometry of one column section, measured in the section's own axes.
 *
 * Why this exists. Every engine behind the column page has had to invent a rectangular stand-in for a section that is
 * not a rectangle: a T and an L arrive as a square of side sqrt(Ag), and a circle arrives as 0.8D by D for one number
 * and as D*sqrt(PI/4) for another. A stand-in is not the section. The gross area survives that substitution and
 * nothing else does: a T's centroid is not the square's, its second moment about either axis is not the square's (the
 * equal-area square understates a 700 x 250 T's Iy by 68 per cent), and the fibre that governs its bending sits
 * further out than the square's does. This file is the section, once, so the engines, the drawing and the quantities
 * read one geometry instead of each carrying its own approximation.
 *
 * What a caller gets: the area, the centroid measured from the left and bottom extreme fibres, the second moments
 * about the two centroidal axes, the distance from the centroid to each of the four extreme fibres, and the surface
 * perimeter (the length of the outline, which is what formwork and a weight check measure).
 *
 * Conventions. x runs across the width from the left extreme fibre and y across the depth from the bottom one, both in
 * millimetres, so y = 0 is the bottom face and x = 0 the left face. [ixMm4] is the second moment about the centroidal
 * axis parallel to x: the one a moment Mx is resisted by, with the depth as the lever. [iyMm4] is its partner.
 *
 * A section whose dimensions do not describe a section is refused with a sentence rather than answered with a number,
 * the way [ColumnBarPlacement] refuses a layout it cannot place. Nothing here is defaulted, clamped or squared into
 * shape.
 */
data class ColumnSectionGeometry(
    /** The shape this geometry is of, in the words a sheet prints. */
    val shapeName: String,
    val areaMm2: Double,
    /** Distance from the left extreme fibre to the centroid, mm. */
    val centroidXMm: Double,
    /** Distance from the bottom extreme fibre to the centroid, mm. */
    val centroidYMm: Double,
    /** Second moment about the centroidal axis parallel to x, mm4: the axis a moment Mx bends the section about. */
    val ixMm4: Double,
    /** Second moment about the centroidal axis parallel to y, mm4. */
    val iyMm4: Double,
    /** Distance from the centroid to the top fibre, mm. */
    val topFibreMm: Double,
    /** Distance from the centroid to the bottom fibre, mm. */
    val bottomFibreMm: Double,
    val leftFibreMm: Double,
    val rightFibreMm: Double,
    /** The length of the outline, mm: the surface a formwork or a fire check measures, not the bar perimeter. */
    val perimeterMm: Double,
    /**
     * The section's boundary as an ordered polygon, for a shape whose boundary is straight lines - a rectangle, a T, an
     * L. Null for a circle and for a rounded rectangle: their boundaries are curves, and a polygon of them would be an
     * approximation that the placement and the capacity would then have to agree with. A caller that needs a boundary
     * for those two gets the model that owns them, not a polygon of them.
     *
     * The vertices run counter-clockwise in the section's own axes, x from the left fibre and y from the bottom one, and
     * the polygon is the same section as the numbers beside it: [Outline.areaMm2] equals [areaMm2],
     * [Outline.centroidMm] equals the two centroid distances and [Outline.perimeterMm] equals [perimeterMm], which the
     * geometry's test asserts for every shape that has one.
     */
    val outline: Outline? = null
) {
    /** sqrt(Ix/A): the radius of gyration a slenderness about x is formed on. */
    val rxMm: Double get() = sqrt(ixMm4 / areaMm2)

    /** sqrt(Iy/A). */
    val ryMm: Double get() = sqrt(iyMm4 / areaMm2)

    /** Ix over the distance to the top fibre: the modulus a moment about x is compared against at that face. */
    val sxTopMm3: Double get() = ixMm4 / topFibreMm

    /** Ix over the distance to the bottom fibre. */
    val sxBottomMm3: Double get() = ixMm4 / bottomFibreMm

    /** Iy over the distance to the left fibre. */
    val syLeftMm3: Double get() = iyMm4 / leftFibreMm

    /** Iy over the distance to the right fibre. */
    val syRightMm3: Double get() = iyMm4 / rightFibreMm

    /** The smaller modulus about x: the face a moment about x reaches first. */
    val sxMinMm3: Double get() = minOf(sxTopMm3, sxBottomMm3)

    /** The smaller modulus about y. */
    val syMinMm3: Double get() = minOf(syLeftMm3, syRightMm3)

    /** The overall width, mm: left fibre plus right fibre. */
    val widthMm: Double get() = leftFibreMm + rightFibreMm

    /** The overall depth, mm. */
    val depthMm: Double get() = topFibreMm + bottomFibreMm

    companion object {

        /**
         * A rectangle [widthMm] by [depthMm]. Symmetric about both axes, so the centroid is at the middle of each.
         */
        fun rectangle(widthMm: Double, depthMm: Double): ColumnSectionGeometry {
            positive("width", widthMm)
            positive("depth", depthMm)
            return ColumnSectionGeometry(
                shapeName = "rectangular section",
                areaMm2 = widthMm * depthMm,
                centroidXMm = widthMm / 2.0,
                centroidYMm = depthMm / 2.0,
                ixMm4 = widthMm * depthMm.pow(3) / 12.0,
                iyMm4 = depthMm * widthMm.pow(3) / 12.0,
                topFibreMm = depthMm / 2.0,
                bottomFibreMm = depthMm / 2.0,
                leftFibreMm = widthMm / 2.0,
                rightFibreMm = widthMm / 2.0,
                perimeterMm = 2.0 * (widthMm + depthMm),
                outline = Outline(
                    listOf(
                        0.0 to 0.0, widthMm to 0.0, widthMm to depthMm, 0.0 to depthMm
                    )
                )
            )
        }

        /**
         * A circle of diameter [diameterMm]. Every axis through the centre is a principal axis, so the two second
         * moments are equal and the radius of gyration is D/4, which is the value a circular column's slenderness is
         * formed on.
         */
        fun circle(diameterMm: Double): ColumnSectionGeometry {
            positive("diameter", diameterMm)
            val secondMoment = PI * diameterMm.pow(4) / 64.0
            return ColumnSectionGeometry(
                shapeName = "circular section",
                areaMm2 = PI * diameterMm * diameterMm / 4.0,
                centroidXMm = diameterMm / 2.0,
                centroidYMm = diameterMm / 2.0,
                ixMm4 = secondMoment,
                iyMm4 = secondMoment,
                topFibreMm = diameterMm / 2.0,
                bottomFibreMm = diameterMm / 2.0,
                leftFibreMm = diameterMm / 2.0,
                rightFibreMm = diameterMm / 2.0,
                perimeterMm = PI * diameterMm
            )
        }

        /**
         * A T section: a flange [flangeWidthMm] wide and [flangeThicknessMm] thick on top, with a web
         * [webWidthMm] wide and [webDepthMm] deep below it, the web centred on the flange.
         *
         * [webDepthMm] is the web's own depth below the flange, not the overall depth: the area of a T is the flange
         * plus the web and nothing twice, so the overall depth is the flange thickness plus the web depth. The centroid
         * sits on the web's centre line, and the second moment about y is the flange's plus the web's because neither
         * moves off that line.
         */
        fun tee(
            flangeWidthMm: Double,
            flangeThicknessMm: Double,
            webWidthMm: Double,
            webDepthMm: Double
        ): ColumnSectionGeometry {
            positive("flange width", flangeWidthMm)
            positive("flange thickness", flangeThicknessMm)
            positive("web width", webWidthMm)
            positive("web depth", webDepthMm)
            require(webWidthMm <= flangeWidthMm) {
                "a T section's web is " + fmt(webWidthMm) + " mm wide and its flange " + fmt(flangeWidthMm) +
                    " mm: the web is wider than the flange it hangs from, which is not a T section"
            }
            val totalDepth = flangeThicknessMm + webDepthMm
            val webLeft = (flangeWidthMm - webWidthMm) / 2.0
            val webRight = webLeft + webWidthMm
            return of(
                shapeName = "T section",
                parts = listOf(
                    Part(webLeft, 0.0, webRight, webDepthMm),
                    Part(0.0, webDepthMm, flangeWidthMm, totalDepth)
                ),
                perimeterMm = 2.0 * flangeWidthMm + 2.0 * flangeThicknessMm + 2.0 * webDepthMm,
                // Counter-clockwise from the web's bottom-left corner. The two vertices at the flange/web junction,
                // (webRight, webDepth) and (webLeft, webDepth), are the re-entrant corners: a bar cannot sit on an inside
                // corner, which the placement has to know about.
                outline = Outline(
                    listOf(
                        webLeft to 0.0,
                        webRight to 0.0,
                        webRight to webDepthMm,
                        flangeWidthMm to webDepthMm,
                        flangeWidthMm to totalDepth,
                        0.0 to totalDepth,
                        0.0 to webDepthMm,
                        webLeft to webDepthMm
                    )
                )
            )
        }

        /**
         * An L section: a horizontal leg [legWidthMm] wide and [thicknessMm] thick at the bottom, with a vertical leg
         * [thicknessMm] thick and [legDepthMm] deep overall, flush at the left edge. The area is the horizontal leg plus
         * the vertical leg above it, which is the same expression the entity's gross area carries.
         *
         * The centroid is not at the middle of either dimension: on a 250 x 500 L 100 mm thick it sits 78.8 mm from
         * the left face and 203.8 mm from the bottom one, which is why the four extreme-fibre distances are reported
         * separately rather than halved.
         */
        fun ell(legWidthMm: Double, legDepthMm: Double, thicknessMm: Double): ColumnSectionGeometry {
            positive("leg width", legWidthMm)
            positive("leg depth", legDepthMm)
            positive("thickness", thicknessMm)
            require(thicknessMm < legWidthMm && thicknessMm < legDepthMm) {
                "an L section " + fmt(legWidthMm) + " x " + fmt(legDepthMm) + " mm with a " + fmt(thicknessMm) +
                    " mm thickness has no leg longer than its own thickness, which is not an L section"
            }
            return of(
                shapeName = "L section",
                parts = listOf(
                    Part(0.0, 0.0, legWidthMm, thicknessMm),
                    Part(0.0, thicknessMm, thicknessMm, legDepthMm)
                ),
                // The boundary of an L is its two outer sides plus the notch, and the notch's two runs exactly replace
                // the thickness that the outer corner loses: 250 + 100 + 150 + 400 + 100 + 500 = 1500 on a 250 x 500 L.
                // The formula here used to subtract the thickness once, which understated the perimeter by t - the
                // outline test below is what found it, by disagreeing with the composite arithmetic.
                perimeterMm = 2.0 * (legWidthMm + legDepthMm),
                // Counter-clockwise from the bottom-left. (thickness, thickness) is the single re-entrant corner.
                outline = Outline(
                    listOf(
                        0.0 to 0.0,
                        legWidthMm to 0.0,
                        legWidthMm to thicknessMm,
                        thicknessMm to thicknessMm,
                        thicknessMm to legDepthMm,
                        0.0 to legDepthMm
                    )
                )
            )
        }

        /**
         * A rectangle [widthMm] by [depthMm] with its four corners rounded to [radiusMm].
         *
         * The rounding is a corner treatment, not a different section: the flexural model of every code this page
         * offers is written for a rectangular section, and the rounding does not move the extreme fibre at mid-face, so
         * the code's b and h are the overall width and depth. The gross area, however, is the real one, because a
         * weight, a volume or a minimum-steel percentage formed on b x h would report concrete the section does not
         * have. That difference is the app's own simplification and is stated on the sheet where the other bases are.
         *
         * The corner piece taken off is an r x r square less a quarter disc, the disc sitting at the far corner of that
         * square. Its centroid is 0.2234 r from the two edges it touches - (5/6 - PI/4)/(1 - PI/4) of the radius, which
         * is 1 - 0.7766 and not 0.7766, the number measured from the far corner - and its second moment about that
         * centroid is (1 - 5 PI/16) r^4 less the area times the centroid's own offset squared. Both are used below, once
         * per corner, about the section's centroidal axes.
         */
        fun roundedRectangle(widthMm: Double, depthMm: Double, radiusMm: Double): ColumnSectionGeometry {
            positive("width", widthMm)
            positive("depth", depthMm)
            positive("corner radius", radiusMm)
            val smaller = minOf(widthMm, depthMm)
            require(radiusMm <= smaller / 2.0) {
                "a corner radius of " + fmt(radiusMm) + " mm does not fit a " + fmt(widthMm) + " x " + fmt(depthMm) +
                    " mm section: the largest radius it can take is half its smaller side, " + fmt(smaller / 2.0) + " mm"
            }
            val removedArea = radiusMm * radiusMm * (1.0 - PI / 4.0)
            val removedCentroid = radiusMm * (5.0 / 6.0 - PI / 4.0) / (1.0 - PI / 4.0)
            val removedAboutCorner = radiusMm.pow(4) * (1.0 - 5.0 * PI / 16.0)
            val removedSecondMoment = removedAboutCorner - removedArea * removedCentroid.pow(2)
            val aboutX = 4.0 * (removedSecondMoment + removedArea * (depthMm / 2.0 - removedCentroid).pow(2))
            val aboutY = 4.0 * (removedSecondMoment + removedArea * (widthMm / 2.0 - removedCentroid).pow(2))
            return ColumnSectionGeometry(
                shapeName = "rounded rectangular section",
                areaMm2 = widthMm * depthMm - 4.0 * removedArea,
                centroidXMm = widthMm / 2.0,
                centroidYMm = depthMm / 2.0,
                ixMm4 = widthMm * depthMm.pow(3) / 12.0 - aboutX,
                iyMm4 = depthMm * widthMm.pow(3) / 12.0 - aboutY,
                topFibreMm = depthMm / 2.0,
                bottomFibreMm = depthMm / 2.0,
                leftFibreMm = widthMm / 2.0,
                rightFibreMm = widthMm / 2.0,
                perimeterMm = 2.0 * (widthMm + depthMm) - 8.0 * radiusMm + 2.0 * PI * radiusMm
            )
        }

        /** One rectangle of a composite section, in the section's own axes. */
        private class Part(val x0: Double, val y0: Double, val x1: Double, val y1: Double) {
            val area: Double get() = (x1 - x0) * (y1 - y0)
            val centroidX: Double get() = (x0 + x1) / 2.0
            val centroidY: Double get() = (y0 + y1) / 2.0
            val ixOwn: Double get() = (x1 - x0) * (y1 - y0).pow(3) / 12.0
            val iyOwn: Double get() = (y1 - y0) * (x1 - x0).pow(3) / 12.0
        }

        /**
         * The composite of [parts]: area, centroid and the two second moments about the composite's own centroidal
         * axes, by the parallel-axis theorem. The parts do not overlap, which the two callers above guarantee.
         */
        private fun of(
            shapeName: String,
            parts: List<Part>,
            perimeterMm: Double,
            outline: Outline? = null
        ): ColumnSectionGeometry {
            val area = parts.sumOf { it.area }
            val centroidX = parts.sumOf { it.area * it.centroidX } / area
            val centroidY = parts.sumOf { it.area * it.centroidY } / area
            val ix = parts.sumOf { it.ixOwn + it.area * (it.centroidY - centroidY).pow(2) }
            val iy = parts.sumOf { it.iyOwn + it.area * (it.centroidX - centroidX).pow(2) }
            val top = parts.maxOf { it.y1 } - centroidY
            val bottom = centroidY - parts.minOf { it.y0 }
            val left = centroidX - parts.minOf { it.x0 }
            val right = parts.maxOf { it.x1 } - centroidX
            return ColumnSectionGeometry(
                shapeName = shapeName,
                areaMm2 = area,
                centroidXMm = centroidX,
                centroidYMm = centroidY,
                ixMm4 = ix,
                iyMm4 = iy,
                topFibreMm = top,
                bottomFibreMm = bottom,
                leftFibreMm = left,
                rightFibreMm = right,
                perimeterMm = perimeterMm,
                outline = outline
            )
        }

        private fun positive(what: String, value: Double) {
            require(value > 0.0 && value.isFinite()) { "a section's " + what + " must be a positive length, got " + value + " mm" }
        }

        private fun fmt(value: Double): String = "%.1f".format(value)
    }
}
