package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The P-M interaction of a column whose section is a polygon - a T, an L, a rectangle - built from the section itself.
 *
 * Why this exists. [ColumnPmCurve] asks an engine for a diagram by handing it a width and a depth. A T has neither: the
 * square of side sqrt(Ag) that the engines have been given is a different section (its centroid is not the T's, and its
 * compression zone at the same neutral axis is not the T's), so the capacity a T is reported against today is the
 * capacity of a section nobody designed. This file forms the diagram from the outline instead: the compression zone is
 * the actual polygon cut by the stress block, and every bar is where [ColumnBarPlacement.polygon] put it.
 *
 * The clauses it is built on, ECP 203-2025 chapter 4:
 *
 * - 4-2-1-1-1 items 1 and 2: plane sections remain plane, so the strain is linear in the distance from the neutral axis,
 *   and equilibrium of the forces and of their moments. Item 5: concrete in tension is neglected at the ultimate limit.
 * - 4-2-1-1-1 item 7: the extreme concrete compression strain is 0.003 for a section under bending or under bending with
 *   axial force.
 * - 4-2-1-1-1 item 9: the compression zone may be taken as an equivalent rectangle of depth a = 0.8 c measured from the
 *   extreme compression fibre, at a uniform stress of 0.67 fcu / gamma_c. The clause names the T section and any other
 *   non-rectangular section, and it defines the zone as the part of the section between the compression edge and a line
 *   parallel to the neutral axis at that distance - which is exactly the polygon cut this file makes.
 * - 4-2-1-1-1 item 10: for a section the rectangle does not cover, the equivalence is equal area and the same centroid.
 *   The circle's own engine is that sentence; this file needs only item 9, because a polygon is covered by it.
 * - 4-2-1-4-3 item (a): a section under bending with axial compression is designed by strain compatibility and
 *   equilibrium - the diagram below, not a closed-form formula.
 *
 * What it is not. It is one axis at a time, and it keeps the sign of the moment: a T bent with its flange in compression
 * and the same T bent with its web in compression are two different capacities, so collapsing them to |M| the way the
 * rectangular engine does would print one number for two sections. Both branches are swept and both are returned.
 *
 * Moments are taken about the section's own geometric centroid, the point the applied moment is referred to on this
 * page. For a section that is not symmetric about the bending axis that point is not the plastic centroid, and the
 * curve's pure-compression end therefore sits at a moment of P0 times the distance between them rather than at zero;
 * [Curve.plasticCentroidOffsetMm] is that distance, so the page can say it instead of a reader wondering why the top of
 * the curve has moved.
 */
object ColumnSectionPm {

    /** One point of the diagram: moment kN.m (sagging positive), axial load kN (compression positive). */
    data class Point(val momentKnM: Double, val axialKn: Double)

    /**
     * Why a diagram could not be formed, as the fact a refusal sentence is worded from.
     *
     * The `basis` string on an empty [Curve] already says why in English, but a sentence cannot be rebuilt from it: it is
     * prose, and splitting it back into parts would be guessing at a string that is free to change. The refusal names
     * the shape, its dimensions and this kind, and the Arabic is worded from those three, so neither language is a
     * translation of the other's punctuation.
     */
    enum class NotFormedKind {
        /** The geometry has no polygon boundary, so there is nothing to form a diagram over. */
        NO_OUTLINE,
        /** fcu, fy or the bar diameter is not positive, so there is no material to form one from. */
        NO_MATERIAL,
        /** The bars cannot be placed on the outline at the requested count, so the steel is not where it is assumed. */
        BARS_NOT_PLACED
    }

    /**
     * A diagram, the distance from the geometric centroid to the plastic one along the bending axis (mm, positive when
     * the plastic centroid is above the geometric one), and the sentence that says where the curve came from.
     *
     * Two branches, not one list. A section that is not symmetric about the bending axis has a different capacity
     * sagging and hogging, so its diagram is not single-valued in the axial load: sorting both branches into one list by
     * axial load puts a sagging point and a hogging point side by side and any interpolation between them is a number
     * the section does not have. Each branch is single-valued on its own and is interpolated on its own.
     */
    data class Curve(
        val sagging: List<Point>,
        val hogging: List<Point>,
        val plasticCentroidOffsetMm: Double,
        val basis: String,
        /** Set on a curve that has no points, so a refusal can be worded from the fact rather than from [basis]. */
        val notFormed: NotFormedKind? = null
    ) {
        /** Every point, for a chart that plots the whole diagram. */
        val points: List<Point> get() = sagging + hogging
    }

    /**
     * The diagram of [geometry] about the axis a moment Mx bends it about, with [barCount] bars of [barDiaMm] placed by
     * [ColumnBarPlacement.polygon] at cover + tie + bar/2 from the boundary.
     *
     * [fcu] and [fy] are the entered values; the steel's yield stress is formed by [EcpColumnRules.columnFy], the one
     * definition of a column's fy in the app, so this diagram cannot be built at a grade the code refuses.
     */
    fun ecp(
        geometry: ColumnSectionGeometry,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        barCount: Int,
        fcu: Double,
        fy: Double,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15,
        numPoints: Int = 48,
        /**
         * TRUE forms the diagram about the section's y axis - the one a moment My bends it about - instead of x.
         *
         * A T's and an L's two axes carry different capacities, so the engines need both, not one reused twice. The
         * section is not rotated: the same outline and the same bar positions are read with x and y exchanged, which is
         * the section as that axis sees it, and the bars stay where ColumnBarPlacement put them on the real outline.
         */
        aboutY: Boolean = false
    ): Curve {
        val outline = geometry.outline
            ?: return Curve(
                emptyList(), emptyList(), 0.0,
                "this section has no polygon boundary, so no diagram is formed from it",
                notFormed = NotFormedKind.NO_OUTLINE
            )
        if (fcu <= 0.0 || fy <= 0.0 || barDiaMm <= 0.0) {
            return Curve(
                emptyList(), emptyList(), 0.0,
                "no material or bar size, so there is no diagram to form",
                notFormed = NotFormedKind.NO_MATERIAL
            )
        }
        val placement = ColumnBarPlacement.polygon(outline.pointsMm, coverMm, tieDiaMm, barDiaMm, barCount)
        val barPoints = placement.points
            ?: return Curve(
                emptyList(), emptyList(), 0.0,
                "the bars could not be placed on this outline: " + (placement.reason ?: "no reason given"),
                notFormed = NotFormedKind.BARS_NOT_PLACED
            )

        val rawVertices = outline.pointsMm
        val vertices = if (aboutY) rawVertices.map { (x, y) -> y to x } else rawVertices
        val bars = if (aboutY) barPoints.map { (x, y) -> y to x } else barPoints
        val topY = vertices.maxOf { it.second }
        val bottomY = vertices.minOf { it.second }
        val depth = topY - bottomY
        val cy = if (aboutY) outline.centroidMm.first else outline.centroidMm.second
        val fc = 0.67 * fcu / gammaC                       // N/mm2, item 9's uniform block stress
        val fyDesign = EcpColumnRules.columnFy(fy) / gammaS // N/mm2, the same fy the axial capacity is formed at
        val barArea = Math.PI * barDiaMm * barDiaMm / 4.0
        val epsilonCu = 0.003

        // The part of the polygon inside the stress block is the section cut by the line parallel to the neutral axis at
        // distance a from the compression edge; [compressionZone] is that cut, and it is public because the number it
        // returns is the one a test can check by hand against the composite arithmetic.
        // One neutral-axis depth, one branch. Forces are positive in compression and the moment is sagging-positive,
        // which is a force times (height - centroid height): a compressive force above the centroid and a tensile one
        // below it both add. That is the sign the rectangular engine's own diagram carries, so the two agree.
        fun pointAt(c: Double, compressionAtTop: Boolean): Point? {
            val a = min(0.8 * c, depth)
            val block = zoneOf(vertices, a, compressionAtTop)
            val cc = fc * block.areaMm2                  // N
            var p = cc
            var m = cc * (block.centroidYMm - cy)        // N.mm, sagging positive
            for (bar in bars) {
                val dist = if (compressionAtTop) topY - bar.second else bar.second - bottomY
                val strain = epsilonCu * (c - dist) / c  // compression positive
                val stress = if (strain >= 0.0) min(strain * 200000.0, fyDesign) else max(strain * 200000.0, -fyDesign)
                // A bar inside the block displaces concrete the block has already been counted over, so its force is
                // net of that stress - the same deduction the rectangular engine makes for its compression face.
                val net = stress - (if (dist <= a) fc else 0.0)
                val force = barArea * net                // N, compression positive
                p += force
                m += force * (bar.second - cy)
            }
            val pu = p / 1000.0
            val mu = m / 1e6
            return if (pu.isFinite() && mu.isFinite()) Point(mu, pu) else null
        }

        val totalSteel = barArea * barPoints.size
        // Pure compression: the whole section in the block, every bar at its design yield. Its moment is not zero on a
        // section that is not symmetric about the bending axis - that moment is P0 times the offset reported below.
        var pureCompressionP = fc * geometry.areaMm2
        var pureCompressionM = 0.0
        for (bar in bars) {
            val force = barArea * (fyDesign - fc)
            pureCompressionP += force
            pureCompressionM += force * (bar.second - cy)
        }
        val plasticOffset = if (pureCompressionP > 0.0) pureCompressionM / pureCompressionP else 0.0

        fun branch(compressionAtTop: Boolean): List<Point> {
            val out = ArrayList<Point>()
            out.add(Point(0.0, -totalSteel * fyDesign / 1000.0))   // pure tension, no concrete
            for (i in 1..numPoints) pointAt((i.toDouble() / numPoints) * depth * 1.2, compressionAtTop)?.let { out.add(it) }
            for (j in 1..8) pointAt(depth * (1.2 + 0.1 * j), compressionAtTop)?.let { out.add(it) }
            out.add(Point(pureCompressionM / 1e6, pureCompressionP / 1000.0))
            return out.sortedBy { it.axialKn }
        }
        // Compression at the top of the section is the sagging branch: a compressive force above the centroid and the
        // tension below it both add in that direction. The mirrored sweep is the hogging one.
        val sagging = branch(true)
        val hogging = branch(false)
        // The pure-compression point of an asymmetric section is not at zero moment, and a reader who sees a number there
        // and no sentence will take it for an error. The note is built from the numbers just formed, so it cannot go
        // stale: it states the point the moments are taken about, where the plastic centroid actually is, and the
        // moment the top of the curve therefore carries.
        val centroidNote = if (abs(plasticOffset) <= 0.05) {
            " The moments are about the geometric centroid, which is also this section's plastic centroid, so the curve's " +
                "pure-compression point is at zero moment."
        } else {
            " The moments are about the geometric centroid, not the plastic centroid: this section's plastic centroid is " +
                "%.2f".format(abs(plasticOffset)) + " mm " + (if (plasticOffset < 0.0) "below" else "above") +
                " the geometric one, so the curve's pure-compression point sits at " +
                "%.2f".format(pureCompressionM / 1e6) + " kN.m and not at zero."
        }
        val basis = "ECP 203 4-2-1-1-1 items 1, 2, 5, 7, 9: strain compatibility at 0.003, concrete neglected in tension, " +
            "compression zone as the polygon inside a = 0.8 c at 0.67 fcu / gamma_c, each bar at the strain its distance " +
            "gives; moments about the section's geometric centroid. Both bending directions are swept, so a section that " +
            "is not symmetric about the axis has two capacities rather than one." + centroidNote
        return Curve(sagging, hogging, plasticOffset, basis)
    }

    /** The part of a section inside the stress block: its area and the height of its centroid above the bottom face. */
    data class Zone(val areaMm2: Double, val centroidYMm: Double)

    /**
     * The section's compression zone at block depth [blockDepthMm] from the compression edge - the polygon cut by a line
     * parallel to the neutral axis, which is ECP 203-2025 4-2-1-1-1 item 9's definition of the zone.
     *
     * Sutherland-Hodgman against one half-plane, so a re-entrant corner (a T's, an L's) is cut correctly: the clipper
     * keeps a list of vertices rather than assuming convexity. An empty or degenerate cut is reported as zero area, not
     * as a negative one.
     */
    fun compressionZone(geometry: ColumnSectionGeometry, blockDepthMm: Double, compressionAtTop: Boolean): Zone {
        val vertices = geometry.outline?.pointsMm ?: return Zone(0.0, 0.0)
        if (vertices.size < 3 || blockDepthMm <= 0.0) return Zone(0.0, 0.0)
        val topY = vertices.maxOf { it.second }
        val bottomY = vertices.minOf { it.second }
        val keep = if (compressionAtTop) topY - blockDepthMm else bottomY + blockDepthMm
        val inside = { p: Pair<Double, Double> -> if (compressionAtTop) p.second >= keep - 1e-9 else p.second <= keep + 1e-9 }
        val cut = ArrayList<Pair<Double, Double>>()
        for (i in vertices.indices) {
            val current = vertices[i]
            val next = vertices[(i + 1) % vertices.size]
            val inCurrent = inside(current)
            if (inCurrent) cut.add(current)
            if (inCurrent != inside(next)) {
                val dy = next.second - current.second
                val t = if (abs(dy) < 1e-12) 0.0 else (keep - current.second) / dy
                cut.add((current.first + t * (next.first - current.first)) to keep)
            }
        }
        if (cut.size < 3) return Zone(0.0, 0.0)
        var cross = 0.0
        var cy6 = 0.0
        for (i in cut.indices) {
            val (x0, y0) = cut[i]
            val (x1, y1) = cut[(i + 1) % cut.size]
            val c = x0 * y1 - x1 * y0
            cross += c
            cy6 += (y0 + y1) * c
        }
        val area = abs(cross) / 2.0
        if (area < 1e-12 || abs(cross) < 1e-12) return Zone(0.0, 0.0)
        return Zone(area, cy6 / (cross * 3.0))
    }

    /** The same cut as [compressionZone], over vertices the caller has already expressed in the axis it is reading. */
    private fun zoneOf(vertices: List<Pair<Double, Double>>, blockDepthMm: Double, compressionAtTop: Boolean): Zone {
        if (vertices.size < 3 || blockDepthMm <= 0.0) return Zone(0.0, 0.0)
        val topY = vertices.maxOf { it.second }
        val bottomY = vertices.minOf { it.second }
        val keep = if (compressionAtTop) topY - blockDepthMm else bottomY + blockDepthMm
        val inside = { p: Pair<Double, Double> -> if (compressionAtTop) p.second >= keep - 1e-9 else p.second <= keep + 1e-9 }
        val cut = ArrayList<Pair<Double, Double>>()
        for (i in vertices.indices) {
            val current = vertices[i]
            val next = vertices[(i + 1) % vertices.size]
            val inCurrent = inside(current)
            if (inCurrent) cut.add(current)
            if (inCurrent != inside(next)) {
                val dy = next.second - current.second
                val t = if (abs(dy) < 1e-12) 0.0 else (keep - current.second) / dy
                cut.add((current.first + t * (next.first - current.first)) to keep)
            }
        }
        if (cut.size < 3) return Zone(0.0, 0.0)
        var cross = 0.0
        var cy6 = 0.0
        for (i in cut.indices) {
            val (x0, y0) = cut[i]
            val (x1, y1) = cut[(i + 1) % cut.size]
            val c = x0 * y1 - x1 * y0
            cross += c
            cy6 += (y0 + y1) * c
        }
        val area = abs(cross) / 2.0
        if (area < 1e-12 || abs(cross) < 1e-12) return Zone(0.0, 0.0)
        return Zone(area, cy6 / (cross * 3.0))
    }

    /**
     * The largest moment the curve carries at [axialKn], in the direction asked for: [positiveMoment] true for sagging.
     *
     * Zero when the load is above the curve's own pure-compression end, which is what a caller reads as "no capacity at
     * this load" - the same answer the rectangular engine gives above its top point.
     */
    fun momentCapacityAt(curve: Curve, axialKn: Double, positiveMoment: Boolean = true): Double {
        val branch = if (positiveMoment) curve.sagging else curve.hogging
        if (branch.isEmpty()) return 0.0
        if (axialKn > branch.maxOf { it.axialKn } + 1e-9) return 0.0
        var best = 0.0
        for (i in 0 until branch.size - 1) {
            val p1 = branch[i]
            val p2 = branch[i + 1]
            val lo = min(p1.axialKn, p2.axialKn)
            val hi = max(p1.axialKn, p2.axialKn)
            if (axialKn < lo - 1e-9 || axialKn > hi + 1e-9) continue
            val m = if (hi - lo < 1e-9) max(p1.momentKnM, p2.momentKnM)
            else p1.momentKnM + (axialKn - p1.axialKn) / (p2.axialKn - p1.axialKn) * (p2.momentKnM - p1.momentKnM)
            val usable = if (positiveMoment) m else -m
            if (usable > best) best = usable
        }
        return best
    }
}
