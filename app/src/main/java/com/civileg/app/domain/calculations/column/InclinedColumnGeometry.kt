// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometry and statics of an inclined (slanted) column in its plane of lean.
 *
 * Plane axes: x horizontal (positive in the direction of the applied horizontal force H), y up.
 * The base B is at the origin. The top T is at (ex, h): the column leans towards +x when [LeanDirection.WITH_H]
 * and towards -x when [LeanDirection.AGAINST_H]. theta is measured from the VERTICAL.
 *
 * Units: mm for lengths of the section, m for the axis, kN, kN.m, kN/m. No unit conversion happens here.
 *
 * Sign convention (every moment is counter-clockwise positive, acting ON the column):
 *  - Top node applies force F = (H, -Nv) and moment Mt on the column. Nv > 0 is a compressive vertical load.
 *  - The base applies the reaction and a moment Mb on the column.
 *  - Self weight q (kN per metre of AXIS) acts vertically downward, uniformly along the axis.
 *
 * The page's inputs (Nv, H, Mt, Mb) are global. [sectionAt] resolves them to axial, shear and bending moment on a
 * section perpendicular to the axis by statics of the lower free body. That is the only place where the
 * horizontal component of the load is turned into section shear. Frame results are already in member-local axes and
 * must NOT be passed through this resolution again.
 *
 * This file contains no code clause. It is statics.
 */
enum class LeanDirection { WITH_H, AGAINST_H }

data class InclinedGeometry(
    val heightM: Double,
    val offsetM: Double,
    val lean: LeanDirection
) {
    init {
        require(heightM > 0.0 && heightM.isFinite()) { "height must be positive" }
        require(offsetM >= 0.0 && offsetM.isFinite()) { "offset must be zero or positive" }
    }

    /** +1 when the top is displaced towards +x, -1 otherwise. */
    val s: Double get() = if (lean == LeanDirection.WITH_H) 1.0 else -1.0
    /** Signed horizontal offset of the top relative to the base. */
    val ex: Double get() = s * offsetM
    val axisLengthM: Double get() = sqrt(heightM * heightM + offsetM * offsetM)
    /** Angle of the axis from the vertical, radians. */
    val thetaRad: Double get() = atan2(offsetM, heightM)
    val thetaDeg: Double get() = Math.toDegrees(thetaRad)
    val sinTheta: Double get() = sin(thetaRad)
    val cosTheta: Double get() = cos(thetaRad)
    val isVertical: Boolean get() = offsetM < 1e-9
}

data class InclinedActions(
    /** Vertical compressive load at the top, kN (positive = compression, excludes self weight). */
    val nvKn: Double,
    /** Horizontal force at the top, kN, positive towards +x. */
    val hKn: Double,
    /** Moment applied by the top node on the column, kN.m, counter-clockwise positive. */
    val mtKnM: Double,
    /** Moment applied by the base on the column, kN.m, counter-clockwise positive. */
    val mbKnM: Double,
    /** Self weight per metre of axis, kN/m (0 when ignored). */
    val selfWeightKnPerM: Double = 0.0
)

data class SectionActions(
    /** Distance along the axis from the base, m. */
    val xM: Double,
    /** Compression along the axis, kN (negative = tension). */
    val axialKn: Double,
    /** Shear on the section, perpendicular to the axis, kN (signed). */
    val shearKn: Double,
    /** Bending moment on the section, kN.m (signed, same sense as Mt at x = L). */
    val momentKnM: Double
)

data class ResolutionReport(
    val geometry: InclinedGeometry,
    val base: SectionActions,
    val top: SectionActions,
    /** Largest |V| over the length, kN. */
    val maxShearKn: Double,
    /** Largest |N| compression over the length, kN. */
    val maxCompressionKn: Double,
    /** Largest |M| over the length, kN.m. */
    val maxMomentKnM: Double,
    /** Mi(L) - Mt, kN.m. Zero when the input moments agree with statics. */
    val staticsResidualKnM: Double,
    val staticsConsistent: Boolean,
    /** Lines for the calculation sheet, so a reader can check each step by hand. */
    val lines: List<String>
)

object InclinedColumnStatics {

    private fun cross(ax: Double, ay: Double, bx: Double, by: Double) = ax * by - ay * bx

    /** Actions on the section at distance [x] (m) from the base, from the lower free body. */
    fun sectionAt(g: InclinedGeometry, a: InclinedActions, x: Double): SectionActions {
        val l = g.axisLengthM
        val axX = g.s * g.sinTheta
        val axY = g.cosTheta                       // unit vector along the axis, base to top
        val nX = g.cosTheta
        val nY = -g.s * g.sinTheta                  // unit vector across the axis (a rotated by -90 degrees)
        val q = a.selfWeightKnPerM
        val wTotal = q * l
        // Base reaction on the column: balances the top force and the whole self weight.
        val rbX = -a.hKn
        val rbY = a.nvKn + wTotal
        // Force that the part above the cut applies on the lower part.
        val fiX = a.hKn
        val fiY = -a.nvKn - q * (l - x)
        val axial = -(fiX * axX + fiY * axY)
        val shear = fiX * nX + fiY * nY
        // Moment equilibrium of the lower part about the cut point P = B + x a.
        // Mb + Mi + (B-P) x Rb + (G-P) x W = 0, with G the centre of the lower part (x/2 along the axis).
        val bpX = -x * axX
        val bpY = -x * axY
        val gpX = -(x / 2.0) * axX
        val gpY = -(x / 2.0) * axY
        val wx = -q * x
        val mi = -a.mbKnM - cross(bpX, bpY, rbX, rbY) - cross(gpX, gpY, 0.0, wx)
        return SectionActions(x, axial, shear, mi)
    }

    fun resolve(g: InclinedGeometry, a: InclinedActions, steps: Int = 200): ResolutionReport {
        val l = g.axisLengthM
        val base = sectionAt(g, a, 0.0)
        val top = sectionAt(g, a, l)
        var vMax = 0.0
        var nMax = 0.0
        var mMax = 0.0
        for (i in 0..steps) {
            val sa = sectionAt(g, a, l * i / steps)
            vMax = maxOf(vMax, abs(sa.shearKn))
            nMax = maxOf(nMax, sa.axialKn)
            mMax = maxOf(mMax, abs(sa.momentKnM))
        }
        val residual = top.momentKnM - a.mtKnM
        val scale = maxOf(1.0, abs(a.mtKnM), abs(a.mbKnM))
        val ok = abs(residual) <= 1e-6 * scale + 1e-6
        val f = { v: Double -> String.format(java.util.Locale.ROOT, "%.3f", v) }
        val lines = buildList {
            add("theta = atan(e/h) = atan(${f(g.offsetM)}/${f(g.heightM)}) = ${f(g.thetaDeg)} deg from vertical; L = sqrt(h^2+e^2) = ${f(l)} m")
            add("Lean: " + if (g.lean == LeanDirection.WITH_H) "towards the direction of H" else "against the direction of H")
            add("Axial (compression) = Nv cos(theta) - s H sin(theta) [+ self weight q L cos(theta) at the base]; s = ${f(g.s)}")
            add("Shear across the axis = H cos(theta) + s Nv sin(theta) [self weight adds q sin(theta) per metre of axis]")
            add("Base: N = ${f(base.axialKn)} kN, V = ${f(base.shearKn)} kN, M = ${f(base.momentKnM)} kN.m")
            add("Top : N = ${f(top.axialKn)} kN, V = ${f(top.shearKn)} kN, M = ${f(top.momentKnM)} kN.m (input Mt = ${f(a.mtKnM)})")
            add("Statics check: moment at the top from the base side minus input Mt = ${f(residual)} kN.m" + if (ok) " (consistent)" else " (INCONSISTENT: Mt, Mb, H and Nv do not satisfy equilibrium)")
        }
        return ResolutionReport(g, base, top, vMax, nMax, mMax, residual, ok, lines)
    }
}
