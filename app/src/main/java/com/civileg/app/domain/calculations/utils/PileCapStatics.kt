// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Pile positions and statics for a pile cap, shared by the ECP, ACI and SBC cap designs.
 *
 * Coordinates are in mm from the pile-group centroid, x along the cap width, y along the cap length.
 * Reactions are signed (kN, compression positive) from R = P/n + Mx*y/Sum(y^2) + My*x/Sum(x^2),
 * where Mx is the moment ABOUT the x axis (it loads piles by their y) and My about the y axis.
 * Section moment: bars along x resist the moment of the piles lying outside a section across the cap
 * at x = +/-face; the section shear uses the pile-fraction rule of ACI 318-14 13.4.2.5, which
 * SBC 304-CR-18 13.4.2.5 prints identically.
 */
object PileCapStatics {
    data class Pile(val x: Double, val y: Double)

    class Layout(val piles: List<Pile>, val note: String?) {
        val extentX: Double get() = (piles.maxOf { it.x } - piles.minOf { it.x })
        val extentY: Double get() = (piles.maxOf { it.y } - piles.minOf { it.y })
    }

    enum class Axis { X, Y }

    /**
     * Pile layout for [n] piles at spacing [s] (mm). A "CxR" [pattern] (C piles along x, R along y)
     * is used when C*R == n; otherwise the standard layout for n is used and the note says so.
     */
    fun layout(n: Int, s: Double, pattern: String?): Layout {
        require(n >= 1) { "numberOfPiles must be at least 1" }
        var note: String? = null
        val parts = pattern?.lowercase()?.split("x")?.map { it.trim().toIntOrNull() }
        if (parts != null && parts.size == 2 && parts[0] != null && parts[1] != null) {
            val c = parts[0]!!
            val r = parts[1]!!
            if (c >= 1 && r >= 1 && c * r == n) return Layout(grid(c, r, s), null)
            note = "Pile group pattern $pattern does not give $n piles; the standard layout for $n piles is used"
        }
        val piles: List<Pile> = when (n) {
            1 -> listOf(Pile(0.0, 0.0))
            2 -> grid(2, 1, s)
            3 -> {
                val h = s * sqrt(3.0) / 2.0
                listOf(Pile(-s / 2, -h / 3), Pile(s / 2, -h / 3), Pile(0.0, 2 * h / 3))
            }
            4 -> grid(2, 2, s)
            5 -> {
                val a = s / sqrt(2.0)
                listOf(Pile(-a, -a), Pile(a, -a), Pile(-a, a), Pile(a, a), Pile(0.0, 0.0))
            }
            6 -> grid(3, 2, s)
            7 -> {
                val h = s * sqrt(3.0) / 2.0
                listOf(Pile(0.0, 0.0), Pile(s, 0.0), Pile(-s, 0.0),
                    Pile(s / 2, h), Pile(-s / 2, h), Pile(s / 2, -h), Pile(-s / 2, -h))
            }
            8 -> grid(3, 3, s).filterNot { it.x == 0.0 && it.y == 0.0 }
            9 -> grid(3, 3, s)
            else -> {
                val rows = ceil(sqrt(n.toDouble())).toInt()
                val cols = ceil(n.toDouble() / rows).toInt()
                val out = mutableListOf<Pile>()
                var left = n
                for (r in 0 until rows) {
                    val inRow = minOf(cols, left)
                    left -= inRow
                    for (c in 0 until inRow) {
                        out.add(Pile((c - (inRow - 1) / 2.0) * s, (r - (rows - 1) / 2.0) * s))
                    }
                }
                val cy = out.sumOf { it.y } / out.size
                out.map { Pile(it.x, it.y - cy) }
            }
        }
        return Layout(piles, note)
    }

    private fun grid(cols: Int, rows: Int, s: Double): List<Pile> {
        val out = mutableListOf<Pile>()
        for (r in 0 until rows) for (c in 0 until cols) {
            out.add(Pile((c - (cols - 1) / 2.0) * s, (r - (rows - 1) / 2.0) * s))
        }
        return out
    }

    /** Signed pile reactions in kN for total load [p] (kN) and moments [mx], [my] (kN.m). */
    fun reactions(l: Layout, p: Double, mx: Double, my: Double): List<Double> {
        val n = l.piles.size
        val sumX2 = l.piles.sumOf { (it.x / 1000.0) * (it.x / 1000.0) }
        val sumY2 = l.piles.sumOf { (it.y / 1000.0) * (it.y / 1000.0) }
        return l.piles.map {
            p / n +
                (if (sumY2 > 1e-9) mx * (it.y / 1000.0) / sumY2 else 0.0) +
                (if (sumX2 > 1e-9) my * (it.x / 1000.0) / sumX2 else 0.0)
        }
    }

    private fun coord(p: Pile, axis: Axis) = if (axis == Axis.X) p.x else p.y

    /**
     * Section moment in kN.m about a section across the cap at [face] mm from the centroid along [axis]:
     * the reactions of the piles whose centres lie beyond the face, times their lever arms. The larger of the
     * two sides is returned. Uplift (negative) reactions are not counted.
     */
    fun faceMoment(l: Layout, r: List<Double>, axis: Axis, face: Double): Double =
        listOf(1.0, -1.0).maxOf { side ->
            l.piles.indices.sumOf { i ->
                val c = side * coord(l.piles[i], axis)
                if (c > face) maxOf(r[i], 0.0) * (c - face) / 1000.0 else 0.0
            }
        }

    /**
     * Section shear in kN at a section [section] mm from the centroid along [axis] (face + d): a pile whose
     * centre is dPile/2 or more outside carries its full reaction, dPile/2 or more inside none, linear between
     * (ACI 318-14 13.4.2.5). The larger of the two sides is returned.
     */
    fun sectionShear(l: Layout, r: List<Double>, axis: Axis, section: Double, dPile: Double): Double =
        listOf(1.0, -1.0).maxOf { side ->
            l.piles.indices.sumOf { i ->
                val out = side * coord(l.piles[i], axis) - section
                val f = when {
                    out >= dPile / 2.0 -> 1.0
                    out <= -dPile / 2.0 -> 0.0
                    else -> (out + dPile / 2.0) / dPile
                }
                maxOf(r[i], 0.0) * f
            }
        }

    /** Sum of the reactions of the piles whose centres lie inside |x| < [halfX] and |y| < [halfY]. */
    fun reactionInside(l: Layout, r: List<Double>, halfX: Double, halfY: Double): Double =
        l.piles.indices.sumOf { i ->
            if (abs(l.piles[i].x) < halfX && abs(l.piles[i].y) < halfY) maxOf(r[i], 0.0) else 0.0
        }

    /**
     * Sum of the reactions inside the rectangle |x| < [halfX], |y| < [halfY] with the half-diameter fringe
     * rule applied per axis (the linear rule of sectionShear): a pile centre dPile/2 or more inside the
     * perimeter counts in full, dPile/2 or more outside not at all, linear between, and the per-axis factors
     * multiply. Used where the code extends the one-way pile-fraction rule to the punching deduction.
     */
    fun reactionInsideFringed(l: Layout, r: List<Double>, halfX: Double, halfY: Double, dPile: Double): Double =
        l.piles.indices.sumOf { i ->
            fun fringe(half: Double, c: Double): Double {
                val m = half - abs(c)  // > 0 inside the perimeter
                return when {
                    m >= dPile / 2.0 -> 1.0
                    m <= -dPile / 2.0 -> 0.0
                    else -> (m + dPile / 2.0) / dPile
                }
            }
            maxOf(r[i], 0.0) * fringe(halfX, l.piles[i].x) * fringe(halfY, l.piles[i].y)
        }

    fun hasUplift(r: List<Double>) = r.any { it < -1e-9 }

    /**
     * MS-1: the elastic per-pile load distribution at SERVICE loads, R = P/n + Mx.y/Sum(y^2) +
     * My.x/Sum(x^2) (the same expression the cap uses at factored loads), with the governing
     * compression pile and the most-tension pile named by index into the layout order.
     */
    data class PileLoads(val loads: List<Double>, val maxIndex: Int, val minIndex: Int) {
        val maxLoad: Double get() = loads[maxIndex]
        val minLoad: Double get() = loads[minIndex]
    }

    fun pileLoads(l: Layout, p: Double, mx: Double, my: Double): PileLoads {
        val r = reactions(l, p, mx, my)
        return PileLoads(
            r,
            r.indices.maxByOrNull { r[it] } ?: 0,
            r.indices.minByOrNull { r[it] } ?: 0
        )
    }

    /** Governing punching check of a pile through the cap (the pile pushes up through the cap, reaction = Vu). */
    data class PilePunch(
        val pileIndex: Int, val sidesCut: Int, val perimeterMm: Double,
        val vuKn: Double, val stressMpa: Double, val capacityMpa: Double,
        /** Why the pile's punching was not assessed. Set instead of a stress and a capacity, never beside them: the critical
         *  section has no closed perimeter inside the cap, so there is no number to report and nothing to pass or fail. */
        val refusal: String? = null
    ) {
        val assessed: Boolean get() = refusal == null
        val ok: Boolean get() = assessed && stressMpa <= capacityMpa
        val ratio: Double get() = if (!assessed) 0.0 else if (capacityMpa > 0) stressMpa / capacityMpa else Double.POSITIVE_INFINITY
    }

    /**
     * Pile punching: the pile is taken as the square of equal area (side D*sqrt(pi)/2, an app simplification), the critical
     * section lies d/2 outside its faces (ACI 318M-14 22.6.4.1: perimeter at d/2 from the edges of reaction areas), clipped by the
     * cap outline of [capW] x [capL] centred on the pile layout's bounding box. Vu = the pile reaction. [capacity] gives the
     * shear stress capacity in MPa for a perimeter and the number of cut sides (0 interior, 1 edge, 2 or more corner), and [cite]
     * names the clause the section shapes come from. Three or more cut sides, or no perimeter left, are refused with a reason and
     * with no stress, no capacity and no ratio: what is left of the section is not a closed perimeter, so there is nothing to
     * check and nothing to report as a number. Returns the refused pile first if there is one, otherwise the governing pile
     * (largest stress/capacity), null when no pile is in compression.
     */
    fun pilePunching(
        l: Layout, r: List<Double>, dPileMm: Double, d: Double, capW: Double, capL: Double,
        cite: String = "ECP 203 4-2-4-3",
        loadedSideMm: Double = dPileMm * sqrt(Math.PI) / 2.0,
        capacity: (perimeter: Double, sides: Int) -> Double
    ): PilePunch? {
        val cx = (l.piles.maxOf { it.x } + l.piles.minOf { it.x }) / 2.0
        val cy = (l.piles.maxOf { it.y } + l.piles.minOf { it.y }) / 2.0
        val half = loadedSideMm / 2.0 + d / 2.0
        var best: PilePunch? = null
        for (i in l.piles.indices) {
            val vu = r[i]
            if (vu <= 0.0) continue
            val px = l.piles[i].x - cx
            val py = l.piles[i].y - cy
            val x0 = px - half; val x1 = px + half; val y0 = py - half; val y1 = py + half
            val hx = capW / 2.0
            val hy = capL / 2.0
            val sides = listOf(x0 < -hx, x1 > hx, y0 < -hy, y1 > hy).count { it }
            // The perimeter comes from the pile's position, not from what happens to lie inside the cap outline. ECP 203
            // Figure 4-13 draws the section at d/2 from the pile faces and stops it at the free edge: interior is the full
            // rectangle, one cut face loses one side and shortens the two perpendicular sides to a + d/2, two cut faces
            // leave one side and one perpendicular side. Taking the part of the d/2 offset that lies inside the concrete
            // instead makes the perimeter longer than the printed expression - by the set-back plus d/2 a side - which
            // lowers the demand and reads green where the figure says red. A code expression is the code's; more concrete
            // being there does not license a longer section.
            val aSide = loadedSideMm
            val bo = when {
                sides == 0 -> 2.0 * (aSide + d) + 2.0 * (aSide + d)
                sides == 1 -> (aSide + d) + 2.0 * (aSide + d / 2.0)
                else -> (aSide + d / 2.0) + (aSide + d / 2.0)
            }
            // Three or four cut sides, or nothing of the section inside the cap: no closed perimeter exists, so the check is
            // refused with the geometry that is missing and with no stress, no capacity and no ratio behind it. An invented
            // number here would be printed as a check result, and a pass would be a green on a check that never ran.
            if (sides > 2) {
                // The section at d/2 reaches past the cap outline on the sides it leaves, and that overhang is measured here, so the
                // refusal states a distance the app computed rather than what a code's figure is drawn to show. It holds in any
                // code, and no capacity can be stated without a closed perimeter in any of them.
                val overhang = maxOf(-(x0 + hx), x1 - hx, -(y0 + hy), y1 - hy)
                return PilePunch(
                    i, sides, 0.0, vu, 0.0, 0.0,
                    refusal = ("Pile punching at pile %d is not assessed: the critical section at d/2 from its faces is %.0f mm square "
                        + "(loaded-area side %.0f mm + d %.0f mm) in a cap %.0f x %.0f mm, and it leaves the cap on %s, reaching "
                        + "%.0f mm past the cap outline on its widest side, so what is left is not a closed perimeter. No capacity "
                        + "can be stated for this pile under %s: widen the cap, reduce the pile diameter, or move the pile inboard.")
                        .format(i + 1, 2 * half, 2 * half - d, d, capW, capL,
                            "$sides of its four sides", overhang, cite)
                )
            }
            val pp = PilePunch(i, sides, bo, vu, vu * 1000.0 / (bo * d), capacity(bo, sides))
            if (best == null || pp.ratio > best.ratio) best = pp
        }
        return best
    }
}
