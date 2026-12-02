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

    fun hasUplift(r: List<Double>) = r.any { it < -1e-9 }
}
