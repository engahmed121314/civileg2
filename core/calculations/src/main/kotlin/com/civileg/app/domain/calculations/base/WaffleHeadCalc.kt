package com.civileg.app.domain.calculations.base

import com.civileg.core.text.Math

import com.civileg.app.domain.calculations.ecp.ECP2025ConcreteShear
import kotlin.math.min
import kotlin.math.sqrt
import com.civileg.core.text.format

/**
 * Punching shear at the solid head of a waffle slab (interior column).
 *
 * Effective depth: d = total depth - 20 mm cover - 1.5 x 16 mm bar (average of two layers, SBC 304-CR-18 22.6.2.1 p.177);
 * the 16 mm bar is the app's assumption because the head steel is not designed here.
 * Critical section d/2 from the column face: bo = 4 c + 4 d (ECP 203-2025 p.4-27; SBC 22.6.4.1 p.177). The section must lie inside
 * the solid head: head size >= c + d, otherwise the outer section in the ribbed zone would govern and is not computed (unsafe).
 * ECP: qcup = ECP2025ConcreteShear.punchingQcup (Eq 4-46, p.4-27/4-28), no phi.
 * SBC/ACI: vc = least of 0.33 sqrt(fc'), 0.17 (1 + 2/beta) sqrt(fc'), 0.083 (2 + as d/bo) sqrt(fc') (Table 22.6.5.2, p.183),
 * as = 40 interior (22.6.5.3 p.177), lambda = 1, phi 0.75 (Table 21.2.1b p.169), f'c = 0.8 fcu (app's rule).
 * Vu = Qup: ECP deducts wu (c+d)^2 from the column reaction (see qup); SBC/ACI use the whole column load (conservative).
 */
object WaffleHeadCalc {
    enum class Code { ECP, SBC_ACI }

    /** Head flexure and waffle deflection have no sourced procedure, so the slab as a whole stays PRELIMINARY. */
    const val HEAD_FLEXURE_AND_DEFLECTION_COMPUTED = false

    const val COVER_MM = 20.0
    const val ASSUMED_BAR_MM = 16.0

    fun effectiveDepth(totalDepthMm: Double) = totalDepthMm - COVER_MM - 1.5 * ASSUMED_BAR_MM

    /**
     * Load inside the critical section, ECP only: Qup = Ru - wu (c + d)^2 (Fig 6-12c p.6-28 shows the column reaction and the
     * shear taken at the critical section; Eq 4-44 p.4-26 gives qup = Qup / (bo d)). Pass wuKnM2 = 0 for no deduction
     * (SBC/ACI keep the whole column load: conservative, no page read states the deduction for them).
     */
    fun qup(ruKn: Double, wuKnM2: Double, columnMm: Double, dMm: Double): Double =
        maxOf(0.0, ruKn - wuKnM2 * (columnMm + dMm) * (columnMm + dMm) / 1e6)

    fun punching(code: Code, fcu: Double, headSizeMm: Double, columnMm: Double, totalDepthMm: Double, ruKn: Double, wuKnM2: Double = 0.0): WaffleSlabDesign.PunchingShearCheck {
        val d = effectiveDepth(totalDepthMm)
        val vuKn = if (d > 0.0) qup(ruKn, wuKnM2, columnMm, d) else ruKn
        if (!(totalDepthMm > 0.0 && d > 0.0)) return WaffleSlabDesign.PunchingShearCheck(vuKn, 0.0, false, 2.0)
        val bo = 4.0 * columnMm + 4.0 * d
        val vc = if (code == Code.ECP) {
            ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnMm, columnMm) * bo * d / 1000.0
        } else {
            val fc = 0.8 * fcu
            val root = sqrt(fc)
            val beta = 1.0
            val v = min(min(0.33 * root, 0.17 * (1.0 + 2.0 / beta) * root), 0.083 * (2.0 + 40.0 * d / bo) * root)
            0.75 * v * bo * d / 1000.0
        }
        val inside = headSizeMm >= columnMm + d
        val ok = inside && vuKn <= vc + 1e-9
        val util = if (!inside) 2.0 else if (vc > 0) vuKn / vc else Double.POSITIVE_INFINITY
        return WaffleSlabDesign.PunchingShearCheck(vuKn, vc, ok, util)
    }

    /** ECP 203-2025 Table 6-2 (first table, ribs both ways with full flange), p.6-9; same values as El-Leithy Marcus table p.104. r = 1.0 ... 2.0 step 0.1. */
    private val R_ALPHA = doubleArrayOf(0.396, 0.473, 0.543, 0.606, 0.660, 0.706, 0.746, 0.778, 0.806, 0.830, 0.849)
    private val R_BETA = doubleArrayOf(0.396, 0.333, 0.262, 0.212, 0.172, 0.140, 0.113, 0.093, 0.077, 0.063, 0.053)

    private fun interp(tab: DoubleArray, r: Double): Double {
        val x = ((r.coerceIn(1.0, 2.0) - 1.0) * 10.0)
        val i = x.toInt().coerceAtMost(9)
        return tab[i] + (tab[i + 1] - tab[i]) * (x - i)
    }

    /** Verified low-live-load branch only; ECP printed p.6-9 Table 6-2(a). */
    fun loadShare(rLongOverShort: Double, liveKnM2: Double): Triple<Double, Double, String> {
        require(rLongOverShort in 1.0..2.0 && liveKnM2 in 0.0..5.0)
        return Triple(interp(R_ALPHA, rLongOverShort), interp(R_BETA, rLongOverShort), "ECP 203-2025 Table 6-2(a) p.6-9; El-Leithy p.103-104")
    }

    data class HeadFlexure(val notes: List<String>, val asReqMm2: Double, val mNegColumnStripKnM: Double)

    /** ECP 203-2025 Table 6-3 (p.6-18), interior panel without drop panel: Ln/35 (fy 350), 33 (420), 31 (500), 26 (600), 22 (700); next higher grade used. */
    fun ecpMinThicknessDivisor(fy: Double): Double = when {
        fy <= 350.0 -> 35.0
        fy <= 420.0 -> 33.0
        fy <= 500.0 -> 31.0
        fy <= 600.0 -> 26.0
        else -> 22.0
    }

    /**
     * Head flexure by the ECP flat-slab empirical method, PRELIMINARY (ECP 203-2025 Eq 6-18 p.6-24, Table 6-5 p.6-24 interior panel,
     * column strip negative = 45 % of M; column strip width = half the shorter span, p.6-19). It is the flat-slab method applied to a
     * waffle with solid heads; the p.6-24 conditions that the entered data fail are printed. D = column size (largest circle in the
     * column, p.6-17). Section: strip width x total depth, d = effectiveDepth, single reinforcement, Eq 4-1/4-2 p.4-4/4-5, Rmax Table 4-1 p.4-6.
     * Minimum steel is not checked here. Also the Table 6-3 thickness check (p.6-18).
     */
    fun ecpHeadFlexure(fcu: Double, fy: Double, lxMm: Double, lyMm: Double, columnMm: Double, totalDepthMm: Double,
                       wuKnM2: Double, deadKnM2: Double, liveKnM2: Double): HeadFlexure {
        val notes = mutableListOf<String>()
        val d = effectiveDepth(totalDepthMm)
        val l1 = maxOf(lxMm, lyMm) / 1000.0
        val l2 = minOf(lxMm, lyMm) / 1000.0
        val dc = columnMm / 1000.0
        val m0 = wuKnM2 * l2 / 8.0 * (l1 - 2.0 * dc / 3.0) * (l1 - 2.0 * dc / 3.0)
        val mCol = 0.45 * m0
        val bStrip = l2 / 2.0 * 1000.0
        notes.add("Head flexure PRELIMINARY: ECP 203-2025 flat-slab empirical method (Eq 6-18 and Table 6-5, p.6-24) applied to a waffle slab with solid heads; M0 = (wu L2/8)(L1 - 2D/3)^2 = ${"%.1f".format(m0)} kNm (L1 = ${"%.2f".format(l1)} m, L2 = ${"%.2f".format(l2)} m, D = column ${"%.0f".format(columnMm)} mm); interior column-strip negative = 0.45 M0 = ${"%.1f".format(mCol)} kNm over ${"%.0f".format(bStrip)} mm (p.6-19)")
        val failed = mutableListOf<String>()
        failed.add("at least 3 rows of panels each way (p.6-24 cond. 1): one panel entered, not met")
        if (l1 / l2 > 1.3) failed.add("panel length/width <= 1.3 (cond. 1): ${"%.2f".format(l1 / l2)}, not met")
        failed.add("adjacent spans differ by <= 20 % and columns offset <= 10 % (cond. 2): single span entered, not verifiable")
        if (liveKnM2 > 2.0 * deadKnM2) failed.add("live load <= 2 x dead load (cond. 3): ${"%.1f".format(liveKnM2)} > ${"%.1f".format(2.0 * deadKnM2)}, not met")
        notes.add("p.6-24 conditions of the empirical method not met by this input: " + failed.joinToString("; "))
        var asReq = Double.NaN
        if (d > 0.0 && bStrip > 0.0) {
            val fyd = fy / 1.15
            val fcd = 0.67 * fcu / 1.5
            val mu = mCol * 1e6
            val disc = d * d - 2.0 * mu / (fcd * bStrip)
            val muMax = com.civileg.app.domain.calculations.ecp.ECP2025Flexure.rMax(fy) * fcu * bStrip * d * d / 1.5
            if (disc < 0.0 || mu > muMax) {
                notes.add("Head flexure: the head section (b = ${"%.0f".format(bStrip)} mm, d = ${"%.0f".format(d)} mm) exceeds the single-reinforcement limit (Eq 4-4 p.4-5), bars not computed; increase the head depth")
            } else {
                val x = fcd * bStrip * (d - Math.sqrt(disc))
                val z = minOf(d - x / (fcd * bStrip) / 2.0, 0.95 * d)
                asReq = mu / (fyd * z)
                notes.add("Head top steel in the column strip: As = ${"%.0f".format(asReq)} mm2 (Mu = ${"%.1f".format(mCol)} kNm, d = ${"%.0f".format(d)} mm from the assumed 16 mm bar, z = ${"%.0f".format(z)} mm); minimum steel not checked")
            }
        }
        val ln = l1 * 1000.0 - columnMm
        val div = ecpMinThicknessDivisor(fy)
        val hMin = ln / div
        notes.add("Thickness (ECP 203-2025 Table 6-3 p.6-18, interior panel, no drop, fy row >= ${"%.0f".format(fy)}): h = ${"%.0f".format(totalDepthMm)} mm ${if (totalDepthMm >= hMin) ">=" else "<"} Ln/${"%.0f".format(div)} = ${"%.0f".format(hMin)} mm (Ln = ${"%.0f".format(ln)} mm)" + if (totalDepthMm >= hMin) "" else ", not met")
        notes.add("Deflection is not computed: ECP 203-2025 pp.4-25 to 4-28 and pp.6-7 to 6-9, 6-14 to 6-28 give only thickness limits for slabs, no waffle deflection procedure; El-Leithy files not available")
        return HeadFlexure(notes, asReq, mCol)
    }
}
