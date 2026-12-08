package com.civileg.app.domain.calculations

import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.FlatSlabDesign
import com.civileg.app.domain.calculations.base.FlatSlabDesign.PunchingShearResult
import com.civileg.app.domain.calculations.base.FlatSlabDesign.ReinforcementDesign
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import com.civileg.app.domain.entities.CheckDirection

/**
 * Flat slab design on the ACI 318-14 clause set, shared by SBCFlatSlab and ACIFlatSlab.
 *
 * Source: SBC 304-CR-2018 (the supplied PDF, file-4c09ba8e), which reproduces ACI 318-14 in SI with the same clause
 * numbers. Clauses used:
 *  8.2.4 drop panel, 8.3.1.1 + Table 8.3.1.1 minimum thickness, 8.3.3.1 eps_t >= 0.004,
 *  8.4.1.5 column strip, 8.4.2.3.2 gamma_f, 8.4.4.2.2 gamma_v, 8.5.2.2 drop thickness in Mn,
 *  Table 8.6.1.1 minimum steel, 8.7.2.2 maximum spacing, Table 8.7.7.1.2 stud layout,
 *  8.10.2 DDM limits, 8.10.3.2 Mo, 8.10.4.1 / Table 8.10.4.2 distribution,
 *  Tables 8.10.5.1 / 8.10.5.2 / 8.10.5.5 column strip shares, 8.10.7.2 / 8.10.7.3 moment to column,
 *  19.2.2.1.b, 19.2.3.1 (Ec, fr), 21.2.1 (phi), 22.2.2.4.3 (beta1), 22.6 (punching), 24.2 (deflection).
 * Strength: the input field carries the cylinder strength f'c directly for SBC and ACI (no 0.8 x fcu conversion).
 */
internal class FlatSlab318Core(
    private val code: String,
    private val designCode: DesignCode,
    private val codeRef: String,
    private val unitWeight: Double,
    private val gammaDead: Double,
    private val gammaLive: Double,
    private val loadNote: String
) {
    companion object {
        const val PHI_FLEX = 0.9          // Table 21.2.1 / 21.2.2 (tension-controlled)
        const val PHI_SHEAR = 0.75        // Table 21.2.1 (b)
        const val ES = 200000.0
        const val STEEL_UNIT_WEIGHT = 7850.0
        const val ASSUMED_BAR_DIA = 12.0  // d = h - cover - 6 assumes phi12
        // 420 MPa: Table 20.2.2.4a, Shear usage, the stirrups, ties, hoops row for a deformed bar.
        // This was 550.0 with the comment "Table 20.2.2.4a, other row", and the table has no such row for this
        // steel. It prints three 550s and none of them is other shear reinforcement: the Flexure, axial force,
        // shrinkage and temperature row under application "Other"; the lateral support and confinement row under
        // "Other"; and the welded plain wire and welded deformed wire row inside the Shear usage, where deformed
        // bars are printed as not permitted. The headed studs this file sizes (20.5.1 requires
        // ASTM A1044) have no row in the table at all, and 22.6.3.2 sends the fyt used to calculate
        // vs to the limits in 20.2.2.4, so the punching path lands on the same table. What the print supports for
        // deformed shear reinforcement is 420 and nothing above it. The honest gap: it does not print a stud row,
        // so this is "550 has no basis in this table", not "the table forbids 550 for studs". Anyone who wants 550
        // back needs the clause that grants it, and it is not in 20.2.2.4, 20.5 or 22.6.3. The cap is inert at
        // fy 420, so the common grade is untouched; at fy 500 the stud vs was credited 19 per cent high and the
        // 22.6.8.3 minimum was relaxed by the same factor.
        const val FYT_MAX = 420.0
        const val MAX_STUD_LINES = 12
    }

    /** SBC / ACI take the cylinder strength f'c directly: the input field carries f'c (no cube conversion). */
    fun fcPrime(fcu: Double) = fcu
    fun factoredLoad(dead: Double, live: Double) = gammaDead * dead + gammaLive * live

    // ══════════════════════════════════════════════════════════════
    // Section geometry for two-way shear (22.6.4, 8.4.4.2.3)
    // ══════════════════════════════════════════════════════════════

    private class Wall(val x1: Double, val y1: Double, val x2: Double, val y2: Double)

    /** Critical section: vertical walls of depth d on a perimeter. Column centre is the origin. */
    private class Sect(val walls: List<Wall>, val d: Double) {
        var bo = 0.0; var xc = 0.0; var yc = 0.0
        var sx = 0.0; var sy = 0.0; var sxy = 0.0
        var extX = 0.0; var extY = 0.0
        var area = 0.0
        val pts: List<Pair<Double, Double>>

        init {
            var sumL = 0.0; var sumLx = 0.0; var sumLy = 0.0
            for (w in walls) {
                val l = sqrt((w.x2 - w.x1).pow(2) + (w.y2 - w.y1).pow(2))
                sumL += l; sumLx += l * (w.x1 + w.x2) / 2.0; sumLy += l * (w.y1 + w.y2) / 2.0
            }
            bo = sumL; area = sumL * d
            xc = sumLx / sumL; yc = sumLy / sumL
            var ix = 0.0; var iy = 0.0; var ixy = 0.0
            val p = mutableListOf<Pair<Double, Double>>()
            var minX = Double.MAX_VALUE; var maxX = -Double.MAX_VALUE
            var minY = Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
            for (w in walls) {
                val l = sqrt((w.x2 - w.x1).pow(2) + (w.y2 - w.y1).pow(2))
                val ax = w.x1 - xc; val bx = w.x2 - xc
                val ay = w.y1 - yc; val byy = w.y2 - yc
                ix += l * (ax * ax + ax * bx + bx * bx) / 3.0
                iy += l * (ay * ay + ay * byy + byy * byy) / 3.0
                ixy += l * (2.0 * ax * ay + ax * byy + bx * ay + 2.0 * bx * byy) / 6.0
                p.add(Pair(w.x1, w.y1)); p.add(Pair(w.x2, w.y2))
                minX = min(minX, min(w.x1, w.x2)); maxX = max(maxX, max(w.x1, w.x2))
                minY = min(minY, min(w.y1, w.y2)); maxY = max(maxY, max(w.y1, w.y2))
            }
            sx = ix * d; sy = iy * d; sxy = ixy * d
            // own-thickness terms: integral of x^2 over a wall parallel to y of length L and plan width d is L d^3 / 12
            for (w in walls) {
                val l = sqrt((w.x2 - w.x1).pow(2) + (w.y2 - w.y1).pow(2))
                if (abs(w.x2 - w.x1) < 1e-9) sx += l * d * d * d / 12.0
                if (abs(w.y2 - w.y1) < 1e-9) sy += l * d * d * d / 12.0
            }
            extX = maxX - minX; extY = maxY - minY
            pts = p
        }

        /** Largest shear stress (MPa) at the section corners. Vu in N; mx/my are the moments (N.mm) in the X and Y spans. */
        fun maxStress(vuN: Double, mxSpan: Double, mySpan: Double): Double {
            val gvx = 1.0 - 1.0 / (1.0 + (2.0 / 3.0) * sqrt(extX / extY))   // span X: b1 = extent along X
            val gvy = 1.0 - 1.0 / (1.0 + (2.0 / 3.0) * sqrt(extY / extX))
            val det = sx * sy - sxy * sxy
            var best = 0.0
            for (pt in pts) {
                val dx = pt.first - xc; val dy = pt.second - yc
                val fx = (sy * dx - sxy * dy) / det       // moment about the Y axis (span X)
                val fy = (sx * dy - sxy * dx) / det       // moment about the X axis (span Y)
                val v = vuN / area + abs(gvx * mxSpan * fx) + abs(gvy * mySpan * fy)
                best = max(best, v)
            }
            return best
        }
    }

    private fun section(c1: Double, c2: Double, off: Double, type: PanelType, edgeAxis: Int, d: Double): Sect {
        val w = mutableListOf<Wall>()
        if (type == PanelType.EDGE && edgeAxis == 1) {
            // build with axes swapped, then swap the coordinates back
            val s = section(c2, c1, off, PanelType.EDGE, 0, d)
            return Sect(s.walls.map { Wall(it.y1, it.x1, it.y2, it.x2) }, d)
        }
        val hx = c1 / 2.0 + off; val hy = c2 / 2.0 + off
        when (type) {
            PanelType.INTERIOR -> {
                w.add(Wall(-hx, hy, hx, hy)); w.add(Wall(hx, hy, hx, -hy))
                w.add(Wall(hx, -hy, -hx, -hy)); w.add(Wall(-hx, -hy, -hx, hy))
            }
            PanelType.EDGE -> {      // slab edge flush with the column face at x = -c1/2
                w.add(Wall(-c1 / 2.0, hy, hx, hy)); w.add(Wall(hx, hy, hx, -hy)); w.add(Wall(hx, -hy, -c1 / 2.0, -hy))
            }
            PanelType.CORNER -> {    // slab edges flush with the column faces at x = -c1/2 and y = -c2/2
                w.add(Wall(-c1 / 2.0, hy, hx, hy)); w.add(Wall(hx, hy, hx, -c2 / 2.0))
            }
        }
        return Sect(w, d)
    }

    private fun alphaS(type: PanelType) = when (type) { PanelType.INTERIOR -> 40.0; PanelType.EDGE -> 30.0; PanelType.CORNER -> 20.0 } // 22.6.5.3

    /** Table 22.6.5.2: vc in MPa. */
    private fun vcTable(fc: Double, c1: Double, c2: Double, bo: Double, d: Double, type: PanelType): Double {
        val rf = min(sqrt(fc), 8.3)                                 // 22.6.3.1
        val beta = max(c1, c2) / min(c1, c2)
        return minOf(0.33 * rf, 0.17 * (1.0 + 2.0 / beta) * rf, 0.083 * (2.0 + alphaS(type) * d / bo) * rf)
    }

    // ══════════════════════════════════════════════════════════════
    // Punching shear
    // ══════════════════════════════════════════════════════════════

    class PunchDetail(val result: PunchingShearResult, val stressMpa: Double, val phiVcMpa: Double, val axis: Int, val notes: List<String>)

    /**
     * Two-way shear at a column (or drop panel edge) with moment transfer. vuKN is the column shear (kN), mscX/mscY the
     * slab moments resisted by the column in the X and Y spans (kN.m). All stress combinations use absolute values at the
     * section corners, so the result is an upper bound (the sign of the transferred moment is not fixed by the clause text).
     * [studsAllowed] false = concrete only (the outer drop section).
     */
    fun punch(
        vuKN: Double, mscX: Double, mscY: Double, c1: Double, c2: Double, d: Double, fcu: Double, fy: Double,
        type: PanelType, studsAllowed: Boolean, edgeAxisFixed: Int = -1
    ): PunchDetail {
        val fc = fcPrime(fcu)
        val axes = if (type == PanelType.EDGE) (if (edgeAxisFixed >= 0) listOf(edgeAxisFixed) else listOf(0, 1)) else listOf(0)
        var bestAxis = axes[0]; var bestStress = -1.0
        for (ax in axes) {
            val s = section(c1, c2, d / 2.0, type, ax, d)
            // Edge column: the exterior span carries 0.3 Mo (8.10.7.3), the span parallel to the edge the interior value; callers pass
            // mscX / mscY for axis 0, so swap for axis 1.
            val mx = if (type == PanelType.EDGE && ax == 1) mscY else mscX
            val my = if (type == PanelType.EDGE && ax == 1) mscX else mscY
            val g = abs(s.xc); val gy = abs(s.yc)
            val st = s.maxStress(vuKN * 1e3, (mx + vuKN * g / 1000.0) * 1e6, (my + vuKN * gy / 1000.0) * 1e6)
            if (st > bestStress) { bestStress = st; bestAxis = ax }
        }
        val s1 = section(c1, c2, d / 2.0, type, bestAxis, d)
        val vc = vcTable(fc, c1, c2, s1.bo, d, type)
        val phiVc = PHI_SHEAR * vc
        val bod = s1.bo * d / 1000.0
        val veq = bestStress * bod
        val util = if (phiVc > 0) bestStress / phiVc else 2.0
        // phiVc = 0 means no concrete capacity was formed for this section, so the 2.0 above is a placeholder, not a
        // ratio. InputGuard.positive("fcu") keeps fc > 0, so this is a guard rather than a live case; it is marked
        // anyway, because a guard that prints 200% is the thing this row exists to remove.
        val vcNotFormed = phiVc <= 0.0
        val vcNotFormedCheck = if (vcNotFormed) fsT(
            "قص الثقب: تعذّر تكوين مقاومة الخرسانة vc لهذا المقطع، فلا توجد نسبة (ACI 318 Table 22.6.5.2)",
            "punching shear: the concrete capacity vc could not be formed for this section, so there is no ratio (ACI 318 Table 22.6.5.2)"
        ) else null
        val notes = mutableListOf<String>()
        if (bestStress <= phiVc + 1e-9) {
            return PunchDetail(PunchingShearResult(veq, phiVc * bod, s1.bo, d, true, util, false, 0.0, 0.0, 0, 0.0,
                utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck), bestStress, phiVc, bestAxis, notes)
        }
        val rf = min(sqrt(fc), 8.3)
        val fail = PunchDetail(PunchingShearResult(veq, phiVc * bod, s1.bo, d, false, util, true, 0.0, 0.0, 0, 0.0,
            utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck), bestStress, phiVc, bestAxis, notes)
        if (!studsAllowed) return fail
        // Headed studs: Table 22.6.6.1 (c) vc <= 0.25 sqrt(f'c) at the 22.6.4.1 section; Table 22.6.6.2 vu <= 0.66 sqrt(f'c)
        // (applied here to both sections: the table as printed names the 22.6.4.2 section only, this reading is conservative).
        if (bestStress > 0.66 * rf) { notes.add(fsT("vu أكبر من 0.66 sqrt(f'c) (Table 22.6.6.2): لا يمكن استخدام مسامير القص، زِد سماكة البلاطة أو أبعاد العمود", "vu exceeds 0.66 sqrt(f'c) (Table 22.6.6.2): studs cannot be used, increase slab thickness or column size")); return fail }
        val vcStud = min(vc, 0.25 * rf)
        val s = floor((if (bestStress <= PHI_SHEAR * 0.5 * rf) 0.75 * d else 0.5 * d) / 5.0) * 5.0   // Table 8.7.7.1.2
        val vsReq = max(bestStress / PHI_SHEAR - vcStud, 0.0)
        val fyt = min(fy, FYT_MAX)                                                                 // 22.6.3.2
        val nLine = ceil(s1.bo / (2.0 * d)).toInt()                                                // Table 8.7.7.1.2: <= 2d along the line
        var dia = 0.0; var vsProv = 0.0
        for (cand in listOf(10.0, 12.0, 14.0, 16.0, 19.0, 22.0)) {
            val av = nLine * PI * cand * cand / 4.0
            val vs = av * fyt / (s1.bo * s)                                                        // 22.6.8.2
            val minOk = av / s >= 0.17 * rf * s1.bo / fyt                                          // 22.6.8.3
            if (vs >= vsReq && minOk) { dia = cand; vsProv = vs; break }
        }
        if (dia == 0.0) { notes.add(fsT("لا يوجد قطر مسمار بين 10 و22 مم يحقق 22.6.8.2 / 22.6.8.3", "no stud size 10-22 mm satisfies 22.6.8.2 / 22.6.8.3")); return fail }
        // Outer section d/2 beyond the outermost line (22.6.4.2): concrete only, vc <= 0.17 sqrt(f'c) (Table 22.6.6.1 d)
        var lines = 0
        for (k in 1..MAX_STUD_LINES) {
            val off = d / 2.0 + (k - 1) * s + d / 2.0
            val so = section(c1, c2, off, type, bestAxis, d)
            val mx = if (type == PanelType.EDGE && bestAxis == 1) mscY else mscX
            val my = if (type == PanelType.EDGE && bestAxis == 1) mscX else mscY
            val st = so.maxStress(vuKN * 1e3, (mx + vuKN * abs(so.xc) / 1000.0) * 1e6, (my + vuKN * abs(so.yc) / 1000.0) * 1e6)
            val vcOut = min(vcTable(fc, c1, c2, so.bo, d, type), 0.17 * rf)
            if (st <= PHI_SHEAR * vcOut && st <= 0.66 * rf) { lines = k; break }
        }
        if (lines == 0) { notes.add(fsT("المقطع الخارجي (22.6.4.2) غير محقق ضمن $MAX_STUD_LINES خطوط من المسامير", "outer section (22.6.4.2) not satisfied within $MAX_STUD_LINES stud lines")); return fail }
        val phiVn = min(PHI_SHEAR * (vcStud + vsProv), PHI_SHEAR * 0.66 * rf)
        val cap = phiVn * bod
        val ok = bestStress <= phiVn + 1e-9
        notes.add(fsT("مسامير phi${dia.toInt()} × $nLine في الخط @ ${s.toInt()} mm، $lines خطوط؛ vs = ${"%.3f".format(vsProv)} MPa, vc(studs) = ${"%.3f".format(vcStud)} MPa", "studs phi${dia.toInt()} x $nLine per line @ ${s.toInt()} mm, $lines lines; vs = ${"%.3f".format(vsProv)} MPa, vc(studs) = ${"%.3f".format(vcStud)} MPa"))
        return PunchDetail(PunchingShearResult(veq, phiVc * bod, s1.bo, d, ok, util, true, dia, s, lines, cap,
            utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck), bestStress, phiVc, bestAxis, notes)
    }

    // ══════════════════════════════════════════════════════════════
    // Moments (DDM) and strip shares
    // ══════════════════════════════════════════════════════════════

    class Shares(
        val colNegExt: Double, val colPos: Double, val colNegInt: Double,
        val midNegExt: Double, val midPos: Double, val midNegInt: Double
    )

    /** Fractions of Mo: 8.10.4.1 (interior span 0.65 / 0.35), Table 8.10.4.2 "no edge beam" (0.26 / 0.52 / 0.70), column strip shares
     *  Tables 8.10.5.1 (0.75), 8.10.5.2 (1.0 for beta_t = 0), 8.10.5.5 (0.60) with alpha_f1 = 0 (no beams). EDGE = envelope of both spans. */
    fun shares(panelType: PanelType): Shares {
        val intr = Shares(0.65 * 0.75, 0.35 * 0.60, 0.65 * 0.75, 0.65 * 0.25, 0.35 * 0.40, 0.65 * 0.25)
        val end = Shares(0.26 * 1.0, 0.52 * 0.60, 0.70 * 0.75, 0.0, 0.52 * 0.40, 0.70 * 0.25)
        return when (panelType) {
            PanelType.INTERIOR -> intr
            PanelType.CORNER -> end
            PanelType.EDGE -> Shares(
                max(intr.colNegExt, end.colNegExt), max(intr.colPos, end.colPos), max(intr.colNegInt, end.colNegInt),
                max(intr.midNegExt, end.midNegExt), max(intr.midPos, end.midPos), max(intr.midNegInt, end.midNegInt)
            )
        }
    }

    /** 8.10.3.2: Mo = qu l2 ln^2 / 8 with ln >= 0.65 l1 (8.10.3.2.1). Spans in m. */
    fun staticMoment(wu: Double, ln: Double, l2: Double) = wu * l2 * ln * ln / 8.0

    fun clearSpan(l1: Double, c: Double) = max(l1 - c, 0.65 * l1)

    private fun tributaryShare(t: PanelType) = when (t) { PanelType.INTERIOR -> 1.0; PanelType.EDGE -> 0.5; PanelType.CORNER -> 0.25 }

    // ══════════════════════════════════════════════════════════════
    // Minimum thickness: 8.3.1.1 and Table 8.3.1.1 (linear in fy, 8.3.1.1 note 2)
    // ══════════════════════════════════════════════════════════════

    fun minThicknessDivisor(fy: Double, exterior: Boolean, drop: Boolean): Double {
        // columns: fy 280 / 420 / 520
        val row = if (drop) { if (exterior) doubleArrayOf(36.0, 33.0, 31.0) else doubleArrayOf(40.0, 36.0, 34.0) }
                  else { if (exterior) doubleArrayOf(33.0, 30.0, 28.0) else doubleArrayOf(36.0, 33.0, 31.0) }
        return when {
            fy <= 280.0 -> row[0]
            fy >= 520.0 -> row[2]
            fy <= 420.0 -> row[0] + (row[1] - row[0]) * (fy - 280.0) / 140.0
            else -> row[1] + (row[2] - row[1]) * (fy - 420.0) / 100.0
        }
    }

    /** Longer clear span / divisor, not below 125 mm (no drop) or 100 mm (drop), 8.3.1.1 (a)/(b). Interpolation is on the divisor
     *  (the table gives ln/x; interpolating thickness would differ by under 1 %). */
    fun minThickness(lnLong: Double, drop: Boolean, fy: Double, exterior: Boolean): Double =
        max(lnLong / minThicknessDivisor(fy, exterior, drop), if (drop) 100.0 else 125.0)

    // ══════════════════════════════════════════════════════════════
    // Flexure: 22.2 (rectangular block), Table 22.2.2.4.3, 8.3.3.1, Table 8.6.1.1, 8.7.2.2
    // ══════════════════════════════════════════════════════════════

    fun beta1(fc: Double) = when { fc <= 28.0 -> 0.85; fc >= 55.0 -> 0.65; else -> 0.85 - 0.05 * (fc - 28.0) / 7.0 }

    /** Table 8.6.1.1 (As,min / Ag). */
    fun minSteelRatio(fy: Double) = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)

    class Flex(val design: ReinforcementDesign, val epsT: Double, val ok: Boolean)

    fun flexure(moment: Double, fcu: Double, fy: Double, d: Double, b: Double, h: Double): Flex {
        val fc = fcPrime(fcu)
        val mu = max(moment, 0.0) * 1e6
        val minAs = minSteelRatio(fy) * b * h
        var asReq = 0.0; var eps = 1.0; var ok = true
        if (mu > 0.0) {
            val rn = mu / (PHI_FLEX * b * d * d)
            val disc = 1.0 - 2.0 * rn / (0.85 * fc)
            if (disc <= 0.0) { ok = false; asReq = 0.0 } else {
                val rho = 0.85 * fc / fy * (1.0 - sqrt(disc))
                asReq = rho * b * d
                val a = asReq * fy / (0.85 * fc * b)
                val c = a / beta1(fc)
                eps = if (c > 0) 0.003 * (d - c) / c else 1.0
                ok = eps >= 0.004 - 1e-9                                  // 8.3.3.1
            }
        }
        val smax = min(2.0 * h, 450.0)                                    // 8.7.2.2 at critical sections
        var chosen = 8.0; var spacing = smax; var asDes = max(asReq, minAs)
        for (dia in listOf(8.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0)) {
            val area = PI * dia * dia / 4.0
            val s = min(area * b / asDes, smax)
            chosen = dia; spacing = floor(s / 5.0) * 5.0
            if (s >= 100.0) break
        }
        spacing = spacing.coerceAtLeast(50.0)
        val provided = PI * chosen * chosen / 4.0 * b / spacing
        val isMin = asReq < minAs
        return Flex(ReinforcementDesign(
            asRequired = if (isMin) minAs else asReq, asProvided = provided, barDia = chosen, barSpacing = spacing,
            barsCount = max(1, floor(b / spacing).toInt()), isMinSteel = isMin
        ), eps, ok)
    }

    private fun rebarFrom(f: Flex, label: String, notes: MutableList<String>, bad: MutableList<String>, warnList: MutableList<Warn>): RebarResult {
        val des = f.design
        if (!f.ok) {
            bad.add(label)
            warnFmt(warnList, "%s: انفعال الشد %.4f < 0.004 (8.3.3.1) أو المقطع صغير على العزم: زِد السماكة", "%s: tension strain %.4f < 0.004 (8.3.3.1) or section too small for the moment: increase thickness", label, f.epsT)
        }
        if (des.isMinSteel) notes.add(String.format(fsT("%s: الحد الأدنى للتسليح هو الحاكم (Table 8.6.1.1, As,min=%.0f mm2)، phi%d@%d mm", "%s: min. steel governs (Table 8.6.1.1, As,min=%.0f mm2), phi%d@%d mm"), label, des.asProvided, des.barDia.toInt(), des.barSpacing.toInt()))
        else notes.add(String.format("%s: As_req=%.0f, As_prov=%.0f mm2, phi%d@%d mm", label, des.asRequired, des.asProvided, des.barDia.toInt(), des.barSpacing.toInt()))
        val req = max(des.asRequired, 0.0)
        return RebarResult(des.barsCount, des.barDia.toInt(), des.barSpacing.toInt(), des.asProvided, req, if (req > 0) des.asProvided / req else 1.0)
    }

    // ══════════════════════════════════════════════════════════════
    // Deflection estimate: 24.2.3 (Ie, Mcr), 24.2.4 (lambda_delta), Table 24.2.2
    // ══════════════════════════════════════════════════════════════

    private class Dir(
        val cNE: Double, val cP: Double, val cNI: Double, val mNE: Double, val mP: Double, val mNI: Double,
        val colTop: RebarResult, val colBot: RebarResult, val midTop: RebarResult, val midBot: RebarResult
    )

    private class Defl(val dir: String, val dD: Double, val dDL: Double, val live: Double, val limit: Double, val lambda: Double, val total: Double)

    private fun icr(b: Double, d: Double, asT: Double, n: Double): Double {
        if (asT <= 0.0) return Double.MAX_VALUE
        val a = b / 2.0; val bb = n * asT; val c = -n * asT * d
        val x = (-bb + sqrt(bb * bb - 4.0 * a * c)) / (2.0 * a)
        return b * x * x * x / 3.0 + n * asT * (d - x) * (d - x)
    }

    private fun ie(mcr: Double, ma: Double, ig: Double, icrV: Double): Double {
        if (ma <= mcr || ma <= 0.0) return ig
        val r = (mcr / ma).pow(3)
        return min(r * ig + (1.0 - r) * icrV, ig)                         // Eq 24.2.3.5a, not above Ig
    }

    private fun deflection(
        dir: String, span: Double, l2: Double, lnM: Double, h: Double, fcu: Double, wD: Double, wL: Double,
        sh: Shares, r: Dir, dPos: Double, dTop: Double
    ): Defl {
        val fc = fcPrime(fcu)
        val ec = 4700.0 * sqrt(fc)                                         // 19.2.2.1.b
        val n = ES / ec
        val fr = 0.62 * sqrt(fc)                                           // 19.2.3.1, lambda = 1
        val width = l2
        val ig = width * h * h * h / 12.0
        val mcr = fr * ig / (h / 2.0) / 1e6                                // Eq 24.2.3.5b, kN.m
        val icrPos = icr(width, dPos, r.colBot.providedArea + r.midBot.providedArea, n)
        val icrNeg = icr(width, dTop, r.colTop.providedArea + r.midTop.providedArea, n)
        val posF = sh.colPos + sh.midPos
        val extF = sh.colNegExt + sh.midNegExt
        val intF = sh.colNegInt + sh.midNegInt
        fun delta(w: Double): Double {
            val mo = w * (l2 / 1000.0) * lnM * lnM / 8.0
            val mp = mo * posF; val m1 = mo * extF; val m2 = mo * intF
            // 24.2.3.6: average of the Ie at the critical positive and negative sections
            val iEff = 0.5 * ie(mcr, mp, ig, icrPos) + 0.25 * (ie(mcr, m1, ig, icrNeg) + ie(mcr, m2, ig, icrNeg))
            val msimple = mp + (m1 + m2) / 2.0
            return (5.0 * msimple / 48.0 - (m1 + m2) / 16.0) * 1e6 * span * span / (ec * iEff)
        }
        val dD = delta(wD); val dDL = delta(wD + wL)
        val lam = 2.0 / (1.0 + 50.0 * 0.0)                                 // 24.2.4.1.1, xi = 2.0 (Table 24.2.4.1.3, >= 60 months), rho' = 0
        val live = dDL - dD
        return Defl(dir, dD, dDL, live, span / 360.0, lam, dDL + lam * dD)   // Table 24.2.2: floors, immediate deflection due to L <= l/360
    }

    // ══════════════════════════════════════════════════════════════
    // Entry point
    // ══════════════════════════════════════════════════════════════

    fun design(input: FlatSlabInput): FlatSlabResult {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("slabThickness", input.slabThickness)
        InputGuard.nonNegative("floorFinish", input.floorFinish)
        InputGuard.nonNegative("liveLoad", input.liveLoad)
        InputGuard.notNull("designMethod", input.designMethod)

        val warnList = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()
        codeNotes.add(codeRef)
        codeNotes.add(fsT("الطريقة: ${input.designMethod.displayName}", "Method: ${input.designMethod.displayName}"))
        codeNotes.add(loadNote)
        codeNotes.add(fsT("f'c = ${"%.1f".format(fcPrime(input.fcu))} MPa (مقاومة الأسطوانة تُدخَل مباشرة)؛ phi للانحناء = $PHI_FLEX (Table 21.2.1)، phi للقص = $PHI_SHEAR (Table 21.2.1 b)", "f'c = ${"%.1f".format(fcPrime(input.fcu))} MPa (cylinder strength entered directly); phi flexure = $PHI_FLEX (Table 21.2.1), phi shear = $PHI_SHEAR (Table 21.2.1 b)"))

        if (input.lx <= input.columnWidth || input.ly <= input.columnDepth) {
            return FlatSlabResult(
                isSafe = false, utilizationRatio = 2.0, totalDeadLoad = 0.0, totalFactoredLoad = 0.0,
                // The geometry gate: nothing was compared to a limit, so the 2.0 is not a calculation. The check name
                // repeats the words the warning below already prints on this page, and the basis says what the ratio
                // stands for, so the n/a on the card cannot read as a comparison that was made.
                utilizationIsFailureMarker = true,
                utilizationMarkerCheck = fsT("بحور غير صالحة: عرض العمود أكبر من البحر", "Invalid spans: column wider than span"),
                utilizationBasis = fsT(
                    "لم يُجرَ أي حساب: بوابة هندسية (عرض العمود ≥ البحر) رفضت المدخلات",
                    "nothing was computed: the panel geometry gate (column as wide as the span) rejected the input"),
                panelMomentX = 0.0, panelMomentY = 0.0, columnStripMomentPos = 0.0, columnStripMomentNeg = 0.0,
                middleStripMomentPos = 0.0, middleStripMomentNeg = 0.0, columnStripWidthX = 0.0, columnStripWidthY = 0.0,
                columnStripTopRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0), columnStripBotRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                middleStripTopRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0), middleStripBotRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                punchingShearOk = false, punchingShearVu = 0.0, punchingShearVc = 0.0, punchingPerimeter = 0.0,
                punchingReinforcement = null, dropRequired = false, dropThickness = 0.0,
                deflectionOk = false, deflection = 0.0, allowableDeflection = 0.0,
                concreteVolumePerPanel = 0.0, steelWeightPerPanel = 0.0,
                warnings = listOf(fsT("بحور غير صالحة: عرض العمود أكبر من البحر", "Invalid spans: column wider than span")), warningsEn = listOf("Invalid spans: column wider than span"), codeNotes = emptyList(), safetyChecks = emptyList()
            )
        }
        val h = input.slabThickness
        val fc = fcPrime(input.fcu)
        if (input.fy < 240 || input.fy > 550) warn(warnList, "يجب أن تكون fy بين 240 و550 MPa (Table 20.2.2.4a)", "fy should be within 240-550 MPa (Table 20.2.2.4a)")

        // ── loads ─────────────────────────────────────────────
        val dead = unitWeight * h / 1000.0 + input.floorFinish
        val wu = factoredLoad(dead, input.liveLoad)
        codeNotes.add(String.format("DL = %.2f x %.3f + %.2f = %.2f kN/m2; wu = %.1f x %.2f + %.1f x %.2f = %.2f kN/m2",
            unitWeight, h / 1000.0, input.floorFinish, dead, gammaDead, dead, gammaLive, input.liveLoad, wu))

        // ── spans, DDM limits (8.10.2) ───────────────────────────
        val lxM = input.lx / 1000.0; val lyM = input.ly / 1000.0
        val lnX = clearSpan(input.lx, input.columnWidth); val lnY = clearSpan(input.ly, input.columnDepth)
        val lMin = min(input.lx, input.ly); val lMax = max(input.lx, input.ly)
        codeNotes.add(String.format(fsT("البحور الصافية (8.10.3.2.1, >= 0.65 l1): lnX = %.0f mm, lnY = %.0f mm", "Clear spans (8.10.3.2.1, >= 0.65 l1): lnX = %.0f mm, lnY = %.0f mm"), lnX, lnY))
        var applicable = true
        val reasons = mutableListOf<String>()
        if (lMax / lMin > 2.0) { applicable = false; reasons.add(fsT("نسبة أبعاد اللوح > 2", "panel ratio > 2")); warnFmt(warnList, "طريقة التصميم المباشر (DDM) غير قابلة للتطبيق: نسبة أبعاد اللوح %.2f > 2 (8.10.2.3)", "DDM not applicable: panel ratio %.2f > 2 (8.10.2.3)", lMax / lMin) }
        if (input.liveLoad > 2.0 * dead) { applicable = false; reasons.add(fsT("الحمل الحي > 2 × الحمل الميت", "live load > 2 x dead load")); warn(warnList, "DDM غير قابلة للتطبيق: الحمل الحي غير المعامَل > 2 × الحمل الميت (8.10.2.6)", "DDM not applicable: unfactored live load > 2 x dead load (8.10.2.6)") }
        codeNotes.add(fsT("تتطلب DDM أيضًا ٣ بحور متصلة على الأقل في كل اتجاه، وبحورًا متتالية لا تزيد عن 1/3 الأطول، وإزاحة أعمدة <= 10 % (8.10.2.1, 8.10.2.2, 8.10.2.4): ليست مدخلات، وتُفترض محققة", "DDM also needs >= 3 continuous spans per direction, successive spans within 1/3 of the longer, column offset <= 10 % (8.10.2.1, 8.10.2.2, 8.10.2.4): not inputs, assumed"))
        if (input.designMethod == DesignMethod.EFM) warn(warnList, "طريقة الإطار المكافئ (8.11) غير مُنفَّذة: النتائج بطريقة التصميم المباشر (8.10).", "Equivalent frame method (8.11) is not implemented: results use the direct design method (8.10).")
        if (input.panelType == PanelType.EDGE) codeNotes.add(fsT("لوح طرفي: اتجاه اللوح ليس مدخلًا، لذلك تؤخذ الحصة الأكبر بين البحر الطرفي والبحر الداخلي عند كل موضع (غلاف)؛ بلا كمرة حافة (Table 8.10.4.2 العمود 'بدون كمرة حافة')", "Edge panel: orientation is not an input, so the larger of end-span and interior-span shares is used per location (envelope); no edge beam (Table 8.10.4.2 column 'without edge beam')"))
        if (input.panelType != PanelType.INTERIOR) codeNotes.add(fsT("لوح خارجي: تستخدم Mo العرض العرضي الكامل l2 (متحفظ؛ البند 8.10.3.2.3 يسمح بالمسافة من الحافة إلى محور اللوح للبحر الموازي للحافة)", "Exterior panel: Mo uses the full transverse width l2 (conservative; 8.10.3.2.3 allows the edge-to-centerline distance for the span parallel to the edge)"))

        // ── drop panel, depths ───────────────────────────────
        val dropOk = input.dropThickness > 0 && input.dropSizeX >= input.lx / 3.0 && input.dropSizeY >= input.ly / 3.0 &&
            input.dropThickness >= h / 4.0
        if (input.dropThickness > 0 && !dropOk) warn(warnList, "لوحة السقوط لا تحقق 8.2.4: البروز >= h/4 والامتداد >= L/6 على كل جانب من محور الركيزة (أو الامتداد غير مُدخَل). تُهمَل لوحة السقوط.", "Drop panel does not meet 8.2.4: projection >= h/4 and extent >= L/6 each side of the support centerline (or extent not given). The drop is ignored.")
        val dSlab = h - input.clearCover - ASSUMED_BAR_DIA / 2.0
        // 8.5.2.2: drop thickness counted in Mn is limited to 1/4 of the distance from the drop edge to the column face
        val dropEffX = if (dropOk) min(input.dropThickness, (input.dropSizeX - input.columnWidth) / 2.0 / 4.0) else 0.0
        val dropEffY = if (dropOk) min(input.dropThickness, (input.dropSizeY - input.columnDepth) / 2.0 / 4.0) else 0.0
        val dNegX = dSlab + max(dropEffX, 0.0)
        val dNegY = dSlab + max(dropEffY, 0.0) - ASSUMED_BAR_DIA
        val dPosX = dSlab; val dPosY = dSlab - ASSUMED_BAR_DIA
        codeNotes.add(String.format(fsT("d (الموجب في X) = %.0f mm، d (السالب لشريط العمود في X) = %.0f mm (تُحسب لوحة السقوط حتى 1/4 مسافة الحافة، 8.5.2.2)؛ حديد Y بطبقة أعمق", "d (positive X) = %.0f mm, d (negative column strip X) = %.0f mm (drop counted <= 1/4 edge distance, 8.5.2.2); Y bars one layer deeper"), dPosX, dNegX))

        // ── DDM moments ───────────────────────────────────────
        val sh = shares(input.panelType)
        val m0X = staticMoment(wu, lnX / 1000.0, lyM)
        val m0Y = staticMoment(wu, lnY / 1000.0, lxM)
        codeNotes.add(String.format("M0X = %.2f x %.2f x %.3f^2 / 8 = %.1f kN.m; M0Y = %.1f kN.m (8.10.3.2)", wu, lyM, lnX / 1000.0, m0X, m0Y))
        codeNotes.add(String.format(fsT("حصص M0: شريط العمود سالب خارجي %.3f، موجب %.3f، سالب داخلي %.3f؛ الشريط الأوسط سالب خارجي %.3f، موجب %.3f، سالب داخلي %.3f (8.10.4.1, Table 8.10.4.2, Tables 8.10.5.1/2/5)", "Shares of M0: col strip -ext %.3f, +%.3f, -int %.3f; mid strip -ext %.3f, +%.3f, -int %.3f (8.10.4.1, Table 8.10.4.2, Tables 8.10.5.1/2/5)"),
            sh.colNegExt, sh.colPos, sh.colNegInt, sh.midNegExt, sh.midPos, sh.midNegInt))
        val colW = lMin / 2.0                                              // 8.4.1.5: 0.25 min(l1,l2) each side
        val midWX = input.ly - colW; val midWY = input.lx - colW
        codeNotes.add(String.format(fsT("شريط العمود = %.0f mm (8.4.1.5)؛ الشريط الأوسط في اتجاه X = %.0f mm، في اتجاه Y = %.0f mm", "Column strip = %.0f mm (8.4.1.5); middle strip X-span = %.0f mm, Y-span = %.0f mm"), colW, midWX, midWY))
        if (dropOk) codeNotes.add(fsT("عرض شريط العمود لا يتغير بوجود لوحة السقوط", "Column strip width is not changed by the drop panel"))

        val overReinf = mutableListOf<String>()
        fun strips(m0: Double, dp: Double, dn: Double, midW: Double, tag: String): Dir {
            val cNE = m0 * sh.colNegExt; val cP = m0 * sh.colPos; val cNI = m0 * sh.colNegInt
            val mNE = m0 * sh.midNegExt; val mP = m0 * sh.midPos; val mNI = m0 * sh.midNegInt
            codeNotes.add(String.format(fsT("%s شريط العمود: سالب خارجي=%.1f، موجب=%.1f، سالب داخلي=%.1f؛ الشريط الأوسط: سالب خارجي=%.1f، موجب=%.1f، سالب داخلي=%.1f kN.m", "%s Col strip: -ext=%.1f, +=%.1f, -int=%.1f; Mid strip: -ext=%.1f, +=%.1f, -int=%.1f kN.m"), tag, cNE, cP, cNI, mNE, mP, mNI))
            val dm = dp
            return Dir(cNE, cP, cNI, mNE, mP, mNI,
                rebarFrom(flexure(max(cNE, cNI), input.fcu, input.fy, dn, colW, h), "Col-Top-$tag", codeNotes, overReinf, warnList),
                rebarFrom(flexure(cP, input.fcu, input.fy, dp, colW, h), "Col-Bot-$tag", codeNotes, overReinf, warnList),
                rebarFrom(flexure(max(mNE, mNI), input.fcu, input.fy, dm, midW, h), "Mid-Top-$tag", codeNotes, overReinf, warnList),
                rebarFrom(flexure(mP, input.fcu, input.fy, dm, midW, h), "Mid-Bot-$tag", codeNotes, overReinf, warnList))
        }
        val dirX = strips(m0X, dPosX, dNegX, midWX, "X")
        val dirY = strips(m0Y, dPosY, dNegY, midWY, "Y")

        // ── punching shear ───────────────────────────────────
        // 22.6.2.1: d for two-way shear is the average of the two orthogonal effective depths. The two directions
        // sit in two layers, so with the bars the design chose the average is h - cover - (dbX + dbY)/2. The
        // literal 12 mm this used to take belonged to a bar the design had not chosen.
        val punchBarX = dirX.colTop.diameter
        val punchBarY = dirY.colTop.diameter
        val punchBarsKnown = punchBarX > 0 && punchBarY > 0
        val dPunchSlab = punchingDepth(
            h, input.clearCover,
            if (punchBarsKnown) punchBarX.toDouble() else ASSUMED_BAR_DIA,
            if (punchBarsKnown) punchBarY.toDouble() else ASSUMED_BAR_DIA
        )
        codeNotes.add(
            if (punchBarsKnown) String.format(
                fsT(
                    "الثقب: d = h - الغطاء - (%.0f + %.0f)/2 = %.0f مم، متوسط العمقين الفعالين في الاتجاهين (22.6.2.1)، بسيخ X %.0f مم وسيخ Y %.0f مم اللذين اختارهما التصميم",
                    "Punching d = h - cover - (%.0f + %.0f)/2 = %.0f mm: the average of the two orthogonal effective depths (22.6.2.1), with the X bar %.0f mm and the Y bar %.0f mm the design chose"
                ),
                punchBarX.toDouble(), punchBarY.toDouble(), dPunchSlab, punchBarX.toDouble(), punchBarY.toDouble()
            ) else String.format(
                fsT(
                    "الثقب: d = h - الغطاء - (%.0f + %.0f)/2 = %.0f مم، متوسط العمقين الفعالين في الاتجاهين (22.6.2.1)؛ الاتجاهان مأخوذان بسيخ %.0f مم مفترض لأن التصميم لم يصدر سيخاً في أحدهما: افتراض تطبيقي وليس اشتراطاً من الكود",
                    "Punching d = h - cover - (%.0f + %.0f)/2 = %.0f mm: the average of the two orthogonal effective depths (22.6.2.1); both directions are taken as an assumed %.0f mm bar because the design issued no bar in one of them: افتراض تطبيقي وليس اشتراطاً من الكود"
                ),
                ASSUMED_BAR_DIA, ASSUMED_BAR_DIA, dPunchSlab, ASSUMED_BAR_DIA
            )
        )
        val dPunch = dPunchSlab + (if (dropOk) input.dropThickness else 0.0)
        val share = tributaryShare(input.panelType)
        val q = wu * lxM * lyM * share
        val qLu = gammaLive * input.liveLoad
        // Slab moment resisted by the column: interior-type support Eq 8.10.7.2 with equal adjacent spans = 0.035 qLu l2 ln^2;
        // exterior span at an edge or corner column >= 0.3 Mo (8.10.7.3).
        val intMx = 0.07 * 0.5 * qLu * lyM * (lnX / 1000.0).pow(2)
        val intMy = 0.07 * 0.5 * qLu * lxM * (lnY / 1000.0).pow(2)
        val (mscX, mscY) = when (input.panelType) {
            PanelType.INTERIOR -> Pair(intMx, intMy)
            PanelType.EDGE -> Pair(0.3 * m0X, intMy)                      // axis 0: edge perpendicular to the X span
            PanelType.CORNER -> Pair(0.3 * m0X, 0.3 * m0Y)
        }
        codeNotes.add(String.format(fsT("حمل العمود Q = %.2f x %.2f x %.2f x %.2f = %.1f kN؛ Msc X = %.1f, Y = %.1f kN.m (8.10.7.2 / 8.10.7.3)؛ gamma_v = 1 - gamma_f (8.4.2.3.2, 8.4.4.2.2)", "Column load Q = %.2f x %.2f x %.2f x %.2f = %.1f kN; Msc X = %.1f, Y = %.1f kN.m (8.10.7.2 / 8.10.7.3); gamma_v = 1 - gamma_f (8.4.2.3.2, 8.4.4.2.2)"), wu, lxM, lyM, share, q, mscX, mscY))
        codeNotes.add(fsT("إجهاد الثقب قيمة عليا: تُجمع حدود نقل العزم بالقيمة المطلقة عند أركان المقطع، مع اللامركزية Vu x g لمركز المقطع. رد الفعل = المساحة المحمّلة × wu (قد يتحمل أول عمود داخلي في إطار من ٣ بحور أكثر من ذلك؛ غير وارد في النص المتاح)", "Punching stress is an upper bound: moment-transfer terms are added in absolute value at the section corners, with the eccentricity Vu x g of the section centroid. Reaction = tributary area x wu (a first interior column in a 3-span frame may carry more; not in the supplied text)"))
        val pd = punch(q, mscX, mscY, input.columnWidth, input.columnDepth, dPunch, input.fcu, input.fy, input.panelType, true)
        val punchRes = pd.result
        val punchAssessed = input.panelType == PanelType.INTERIOR
        val studsDesigned = punchAssessed && punchRes.needsReinforcement && punchRes.vsProvided > 0.0
        val punchUtil = if (studsDesigned) punchRes.vu / punchRes.vsProvided else punchRes.utilizationRatio
        // Edge/corner: the moment-transfer sign convention is not fixed in the supplied text, so the result is information only.
        // A gravity-only stress above the stud ceiling 0.66 sqrt(f'c) (Table 22.6.6.2) is still a certain failure: moment terms only add.
        val gravityStress = q * 1e3 / (punchRes.bo * punchRes.d)
        val punchCertainFail = !punchAssessed && gravityStress > 0.66 * min(sqrt(fc), 8.3)
        if (punchAssessed) {
            if (studsDesigned) {
                // Concrete alone fails (Vu > phi Vc, Table 22.6.5.2) and the studs below are designed to rescue it, so the comparison is an informational row, never a verdict: the with-studs row is the verdict.
                safetyChecks.add(SafetyCheckItem("Punching, concrete only (Table 22.6.5.2): studs required", punchRes.vu, punchRes.vc, "kN", passed = false, informational = true))
                safetyChecks.add(SafetyCheckItem("Punching shear with studs (22.6.6, 22.6.8)", punchRes.vu, punchRes.vsProvided, "kN", punchRes.isSafe))
            } else {
                safetyChecks.add(SafetyCheckItem("Punching Shear", punchRes.vu, punchRes.vc, "kN", punchRes.isSafe))
            }
            pd.notes.forEach { codeNotes.add(fsT("الثقب: $it", "Punching: $it")) }
        } else {
            codeNotes.add(String.format(fsT("الثقب عند عمود طرفي/ركني: NOT ASSESSED (غير مُقيَّم). اصطلاح إشارة نقل العزم غير محدد في نص SBC 304 المتاح (0.3 Mo بالقيمة المطلقة، مع Vu x g). للمعلومة فقط: Vu (المكافئ)=%.1f kN مقابل phi Vc (للخرسانة فقط)=%.1f kN، bo=%.0f mm، d=%.0f mm. إجهاد الأحمال الثقالية فقط %.2f MPa مقابل 0.66 sqrt(f'c) = %.2f MPa.", "Punching at an edge/corner column: NOT ASSESSED. The moment-transfer sign convention is not fixed in the supplied SBC 304 text (0.3 Mo taken in absolute value, plus Vu x g). Information only: Vu(equivalent)=%.1f kN vs phi Vc(concrete only)=%.1f kN, bo=%.0f mm, d=%.0f mm. Gravity-only stress %.2f MPa vs 0.66 sqrt(f'c) = %.2f MPa."),
                punchRes.vu, punchRes.vc, punchRes.bo, punchRes.d, gravityStress, 0.66 * min(sqrt(fc), 8.3)))
            if (punchCertainFail) warn(warnList, "فشل القص الثاقب عند العمود الطرفي/الركني: قص الأحمال الثقالية وحده يتجاوز 0.66 sqrt(f'c) (Table 22.6.6.2)", "Punching shear FAILED at the edge/corner column: gravity shear alone exceeds 0.66 sqrt(f'c) (Table 22.6.6.2)")
        }
        var outerOk = true
        var outerAssessed = true
        if (dropOk) {
            val dOut = dPunchSlab
            val inside = (input.dropSizeX + dOut) / 1000.0 * (input.dropSizeY + dOut) / 1000.0
            val vOut = max(0.0, q - wu * inside * share)
            val od = punch(vOut, mscX, mscY, input.dropSizeX, input.dropSizeY, dOut, input.fcu, input.fy, input.panelType, false, pd.axis)
            if (punchAssessed) {
                outerOk = od.result.isSafe
                safetyChecks.add(SafetyCheckItem("Punching outside drop panel", od.result.vu, od.result.vc, "kN", outerOk))
                codeNotes.add(String.format(fsT("الثقب خارج لوحة السقوط (22.6.4.1 b، مقطع على d/2 من حافة اللوحة): Vu=%.1f kN (Q ناقص الحمل داخل المقطع)، phi Vc=%.1f kN، bo=%.0f mm، d=%.0f mm -> %s", "Punching outside drop (22.6.4.1 b, section d/2 from the drop edge): Vu=%.1f kN (Q less load inside), phi Vc=%.1f kN, bo=%.0f mm, d=%.0f mm -> %s"),
                    od.result.vu, od.result.vc, od.result.bo, od.result.d, if (outerOk) "OK" else fsT("FAIL (لا تُوفَّر مسامير القص خارج لوحة السقوط)", "FAIL (studs are not provided outside the drop)")))
                if (!outerOk) warn(warnList, "فشل القص الثاقب خارج لوحة السقوط (22.6.4.1 b): كبّر لوحة السقوط أو زِد سماكة البلاطة", "Punching shear FAILED outside the drop panel (22.6.4.1 b): enlarge the drop or thicken the slab")
            } else {
                outerAssessed = false
                codeNotes.add(String.format(fsT("الثقب خارج لوحة السقوط عند عمود طرفي/ركني: NOT ASSESSED (غير مُقيَّم) للسبب نفسه (نقل العزم)؛ وتُؤخذ لوحة السقوط متطابقة مع حافة البلاطة. للمعلومة فقط: Vu=%.1f kN، phi Vc=%.1f kN، bo=%.0f mm.", "Punching outside the drop at an edge/corner column: NOT ASSESSED (same moment-transfer reason; the drop is also taken flush with the slab edge). Information only: Vu=%.1f kN, phi Vc=%.1f kN, bo=%.0f mm."),
                    od.result.vu, od.result.vc, od.result.bo))
            }
        }
        if (punchAssessed && !punchRes.isSafe) warn(warnList, "فشل القص الثاقب (22.6): زِد السماكة أو أبعاد العمود، أو أضف لوحة سقوط (وأعد فحص مقطعها الخارجي)، أو عدّل التسليح", "Punching shear FAILED (22.6): increase thickness or column size, add a drop panel (re-check its outer section) or revise reinforcement")
        if (punchAssessed) codeNotes.add(String.format(fsT("الثقب: Vu (المكافئ شاملًا نقل العزم)=%.1f kN، phi Vc (للخرسانة فقط)=%.1f kN، bo=%.0f mm، d=%.0f mm، U (الثقب)=%.0f%%", "Punching: Vu(equivalent, incl. moment transfer)=%.1f kN, phi Vc(concrete only)=%.1f kN, bo=%.0f mm, d=%.0f mm, U(punching)=%.0f%%"),
            punchRes.vu, punchRes.vc, punchRes.bo, punchRes.d, punchUtil * 100))
        codeNotes.add(fsT("اختيارات متحفظة مقصودة: يُطبَّق الحد 0.66 sqrt(f'c) على مقطعي المسامير معًا (Table 22.6.6.2 كما هو مطبوع يذكر 22.6.4.2 فقط)؛ تستخدم Mo في اللوح الخارجي العرض الكامل l2 (البند 8.10.3.2.3 يسمح بالمسافة من الحافة إلى المحور)؛ رد فعل العمود الداخلي = المساحة المحمّلة × wu.", "Conservative choices, kept on purpose: the 0.66 sqrt(f'c) cap is applied at both stud sections (Table 22.6.6.2 as printed names 22.6.4.2 only); exterior-panel Mo uses the full l2 (8.10.3.2.3 would allow the edge-to-centerline distance); interior reaction = tributary area x wu."))

        // ── minimum thickness ────────────────────────────────
        val exterior = input.panelType != PanelType.INTERIOR
        val minThk = minThickness(max(lnX, lnY), dropOk, input.fy, exterior)
        val minThkOk = h >= minThk
        safetyChecks.add(SafetyCheckItem("Min. Thickness", h, minThk, "mm", minThkOk, direction = CheckDirection.MINIMUM))
        if (!minThkOk) warn(warnList, "سماكة البلاطة أقل من الحد الأدنى في Table 8.3.1.1 / 8.3.1.1 (ما لم تتحقق حدود الترخيم المحسوبة في 8.3.2)", "Slab thickness below the Table 8.3.1.1 / 8.3.1.1 minimum (unless the calculated deflection limits of 8.3.2 are met)")
        codeNotes.add(String.format(fsT("أدنى سماكة (Table 8.3.1.1، مع استيفاء fy) = ln/%.1f = %.0f mm، والحد الأدنى %.0f mm (8.3.1.1)، المستخدمة %.0f mm -> %s", "Min thickness (Table 8.3.1.1, fy interpolated) = ln/%.1f = %.0f mm, floor %.0f mm (8.3.1.1), provided %.0f mm -> %s"),
            minThicknessDivisor(input.fy, exterior, dropOk), minThk, if (dropOk) 100.0 else 125.0, h, if (minThkOk) "OK" else "FAIL"))

        val dropRequired = punchAssessed && !punchRes.isSafe && !punchRes.needsReinforcement
        val recommendedDrop = if (dropRequired) max(h / 4.0, 50.0) else input.dropThickness

        // ── quantities (upper bound: no curtailment, laps, hooks) ───
        val concreteVolume = lxM * lyM * h / 1000.0 +
            (if (input.dropThickness > 0 && input.dropSizeX > 0) input.dropSizeX / 1000.0 * input.dropSizeY / 1000.0 * input.dropThickness / 1000.0 else 0.0)
        val asX = dirX.colTop.providedArea + dirX.colBot.providedArea + dirX.midTop.providedArea + dirX.midBot.providedArea
        val asY = dirY.colTop.providedArea + dirY.colBot.providedArea + dirY.midTop.providedArea + dirY.midBot.providedArea
        val steelWeight = (asX * input.lx + asY * input.ly) / 1e9 * STEEL_UNIT_WEIGHT
        codeNotes.add(String.format(fsT("حجم الخرسانة = %.3f m3/لوح؛ الحديد (قيمة عليا) = %.1f kg/لوح", "Concrete volume = %.3f m3/panel; steel (upper bound) = %.1f kg/panel"), concreteVolume, steelWeight))

        // ── flexure checks ───────────────────────────────────
        val groups = listOf(
            "Col-strip top (X)" to dirX.colTop, "Col-strip bottom (X)" to dirX.colBot, "Mid-strip top (X)" to dirX.midTop, "Mid-strip bottom (X)" to dirX.midBot,
            "Col-strip top (Y)" to dirY.colTop, "Col-strip bottom (Y)" to dirY.colBot, "Mid-strip top (Y)" to dirY.midTop, "Mid-strip bottom (Y)" to dirY.midBot
        )
        var flexUtil = 0.0
        groups.forEach { (label, r) ->
            val u = if (r.providedArea > 0) r.requiredArea / r.providedArea else 0.0
            flexUtil = max(flexUtil, u)
            safetyChecks.add(SafetyCheckItem(label, r.providedArea, r.requiredArea, "mm2", r.providedArea >= r.requiredArea, direction = CheckDirection.MINIMUM))
        }
        val flexOk = groups.all { it.second.providedArea >= it.second.requiredArea } && overReinf.isEmpty()
        if (!flexOk) warn(warnList, "الانحناء غير محقق في شريط أو أكثر (التسليح غير كافٍ أو انفعال الشد < 0.004: زِد السماكة)", "Flexure not satisfied in one or more strips (reinforcement insufficient or tension strain < 0.004: increase thickness)")

        // ── deflection estimate ──────────────────────────────
        val dx = deflection("X", input.lx, input.ly, lnX / 1000.0, h, input.fcu, dead, input.liveLoad, sh, dirX, dPosX, dSlab)
        val dy = deflection("Y", input.ly, input.lx, lnY / 1000.0, h, input.fcu, dead, input.liveLoad, sh, dirY, dPosY, dSlab - ASSUMED_BAR_DIA)
        val defl = if (dx.live / dx.limit >= dy.live / dy.limit) dx else dy
        val deflOk = defl.live <= defl.limit
        safetyChecks.add(SafetyCheckItem("Live deflection (estimate, Table 24.2.2)", defl.live, defl.limit, "mm", deflOk))
        codeNotes.add(String.format(fsT("تقدير الترخيم (البحر %s هو الحاكم؛ شريط بعرض اللوح كاملًا، Ec=4700 sqrt(f'c)، Ie المعادلة 24.2.3.5a مع Mcr 24.2.3.5b، ومتوسط Ie للمقطعين الموجب والسالب 24.2.3.6): d(D)=%.2f, d(D+L)=%.2f mm، الحي=%.2f mm مقابل l/360=%.2f mm. الكلي مع الأحمال المستمرة d(D+L)+lambda d(D) = %.2f mm مع lambda=%.1f (24.2.4.1.1, xi=2.0, rho'=0)، للمعلومة.", "Deflection ESTIMATE (%s span governs; strip of the full panel width, Ec=4700 sqrt(f'c), Ie Eq 24.2.3.5a with Mcr 24.2.3.5b, Ie averaged over positive and negative sections 24.2.3.6): d(D)=%.2f, d(D+L)=%.2f mm, live=%.2f mm vs l/360=%.2f mm. Sustained-load total d(D+L)+lambda d(D) = %.2f mm with lambda=%.1f (24.2.4.1.1, xi=2.0, rho'=0), for information."),
            defl.dir, defl.dD, defl.dDL, defl.live, defl.limit, defl.total, defl.lambda))
        codeNotes.add(fsT("الترخيم تقدير: يتطلب 24.2.3.3 مراعاة حجم اللوح وشكله وتقييد الحواف، والنص لا يقدم تحليلًا للبلاطات المسطحة؛ لذلك يُعامل اللوح كشريط بعزوم الخدمة من DDM. حدا l/480 وl/240 في Table 24.2.2 يحتاجان بيانات العناصر غير الإنشائية ولم يُفحصا.", "Deflection is an estimate: 24.2.3.3 requires panel size, shape and edge restraint to be considered and the text gives no flat-slab analysis; the panel is treated as a strip with DDM service moments. The l/480 and l/240 limits of Table 24.2.2 need nonstructural-element data and are not checked."))
        if (!deflOk) warn(warnList, "تقدير ترخيم الحمل الحي يتجاوز l/360 (Table 24.2.2): زِد السماكة", "Live-load deflection estimate exceeds l/360 (Table 24.2.2): increase thickness")

        // The headline names the member that governs it, so the reader can tell which number is speaking:
        //   punching: Vu / with-studs capacity when studs are designed, else Vu / phi Vc;
        //   deflection: live estimate / l/360 (Table 24.2.2);
        //   minimum thickness: required (Table 8.3.1.1) over provided;
        //   flexure: As,req / As,prov of the most loaded strip - a bar-fit ratio, not a capacity margin.
        // Only assessed members are named, and a marked punching row is not named as a ratio at all: the result says
        // n/a and names the check, which is what the marker is for. No member changes value here - naming only.
        val deflUtil = defl.live / defl.limit
        val minThkUtil = if (minThk > 0) minThk / h else 0.0
        val assessedMembers = listOfNotNull(
            if (punchAssessed) fsT("الثقب", "punching shear") to punchUtil else null,
            fsT("الترخيم (الحمل الحي، l/360)", "deflection (live, l/360)") to deflUtil,
            fsT("أقل سماكة (المطلوب / المتاح)", "minimum thickness (required / provided)") to minThkUtil,
            fsT("الانحناء (ملاءمة الأسياخ)", "flexure (bar fit)") to flexUtil
        )
        val assessedMaxUtil = assessedMembers.maxByOrNull { it.second }?.second ?: 0.0
        val maxUtil = assessedMaxUtil
        // A punching placeholder that governs the max must not travel up as a number: the result says n/a and names the
        // check, and the largest real ratio rides along so a genuine overload still reads as its percentage.
        val punchMarkerGoverns = punchAssessed && punchRes.utilizationIsFailureMarker && punchUtil >= assessedMaxUtil
        val headlineBasis = if (punchMarkerGoverns) null
            else assessedMembers.firstOrNull { it.second == assessedMaxUtil }?.first
        val knownFail = (punchAssessed && !punchRes.isSafe) || punchCertainFail || !outerOk || !minThkOk || (applicable && (!flexOk || !deflOk))
        val overallSafe = !knownFail && applicable && punchAssessed
        val naParts = mutableListOf<String>()
        if (!applicable) naParts.add(fsT("طريقة التصميم المباشر (8.10.2) غير قابلة للتطبيق (", "the direct design method (8.10.2) does not apply (") + reasons.joinToString(", ") + fsT("), لذلك لا تُحسب عزوم الشرائح والانحناء والترخيم", "), so strip moments, flexure and deflection are not computed"))
        if (!punchAssessed) naParts.add(fsT("الثقب عند عمود طرفي/ركني غير مُقيَّم: اصطلاح إشارة نقل العزم غير محدد في نص SBC 304 المتاح", "punching at an edge/corner column is not assessed: the moment-transfer sign convention is not fixed in the supplied SBC 304 text"))
        val notAssessed = if (!knownFail && naParts.isNotEmpty()) fsT("غير مُقيَّم: ", "Not assessed: ") + naParts.joinToString("; ") else null

        val punchingReinf = if (punchAssessed && punchRes.needsReinforcement && punchRes.studDia > 0) {
            val n = ceil(punchRes.bo / (2.0 * punchRes.d)).toInt()
            val area = PI * punchRes.studDia * punchRes.studDia / 4.0 * n * punchRes.studRows
            RebarResult(n * punchRes.studRows, punchRes.studDia.toInt(), punchRes.studSpacing.toInt(), area, area * 0.9, 1.0 / punchUtil)
        } else null

        return FlatSlabResult(
            isSafe = overallSafe, utilizationRatio = maxUtil, totalDeadLoad = dead, totalFactoredLoad = wu,
            utilizationBasis = headlineBasis,
            utilizationIsFailureMarker = punchMarkerGoverns,
            utilizationMeasuredRatio = if (punchMarkerGoverns) assessedMaxUtil.takeIf { it.isFinite() && it > 0.0 } else null,
            utilizationMarkerCheck = if (punchMarkerGoverns) punchRes.utilizationMarkerCheck else null,
            panelMomentX = m0X, panelMomentY = m0Y,
            columnStripMomentPos = dirX.cP, columnStripMomentNeg = max(dirX.cNE, dirX.cNI),
            middleStripMomentPos = dirX.mP, middleStripMomentNeg = max(dirX.mNE, dirX.mNI),
            columnStripWidthX = colW, columnStripWidthY = colW,
            columnStripTopRebar = dirX.colTop, columnStripBotRebar = dirX.colBot,
            middleStripTopRebar = dirX.midTop, middleStripBotRebar = dirX.midBot,
            punchingShearOk = punchAssessed && punchRes.isSafe && outerOk, punchingShearVu = punchRes.vu, punchingShearVc = punchRes.vc,
            punchingPerimeter = punchRes.bo, punchingReinforcement = punchingReinf,
            dropRequired = dropRequired, dropThickness = recommendedDrop,
            deflectionOk = deflOk, deflection = defl.live, allowableDeflection = defl.limit,
            concreteVolumePerPanel = concreteVolume, steelWeightPerPanel = steelWeight,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en }, codeNotes = codeNotes, safetyChecks = safetyChecks,
            calculationSteps = flatSlabCalculationSteps(
                code = designCode, wu = wu, moX = m0X, moY = m0Y,
                columnStripMomentNeg = max(dirX.cNE, dirX.cNI), columnStripMomentPos = dirX.cP,
                columnStripTopRebar = dirX.colTop, columnStripBotRebar = dirX.colBot,
                punchingVu = punchRes.vu, punchingVc = punchRes.vc, punchingOk = punchAssessed && punchRes.isSafe && outerOk,
                deflection = defl.live, allowableDeflection = defl.limit, deflectionOk = deflOk,
                punchingStuds = studsDesigned, deflectionAssessed = true
            ),
            columnStripTopRebarY = dirY.colTop, columnStripBotRebarY = dirY.colBot,
            middleStripTopRebarY = dirY.midTop, middleStripBotRebarY = dirY.midBot,
            deflectionAssessed = true, notAssessedReason = notAssessed
        )
    }
}

/**
 * The two-way shear depth, ACI 318-14 22.6.2.1: the average of the effective depths in the two orthogonal
 * directions. The two layers sit at cover + db1/2 and cover + db1 + db2/2, so their average is
 * h - cover - (db1 + db2)/2, which is h - cover - db when both directions carry the same bar.
 */
internal fun punchingDepth(h: Double, cover: Double, db1: Double, db2: Double): Double =
    h - cover - (db1 + db2) / 2.0
