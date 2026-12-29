package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECP2025ConcreteShear
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Punching shear at the solid head of a waffle slab (interior column).
 *
 * Effective depth: d = total depth - 20 mm cover - 1.5 x 16 mm bar (average of two layers, SBC 304-CR-18 22.6.2.1);
 * the 16 mm bar is the app's assumption because the head steel is not designed here.
 * Critical section d/2 from the column face: bo = 4 c + 4 d (ECP 203; SBC 22.6.4.1). The section must lie inside
 * the solid head: head size >= c + d, otherwise the outer section in the ribbed zone would govern and is not computed (unsafe).
 * ECP: qcup = ECP2025ConcreteShear.punchingQcup (Eq 4-46), no phi.
 * SBC/ACI: vc = least of 0.33 sqrt(fc'), 0.17 (1 + 2/beta) sqrt(fc'), 0.083 (2 + as d/bo) sqrt(fc') (Table 22.6.5.2),
 * as = 40 interior (22.6.5.3), lambda = 1, phi 0.75 (Table 21.2.1b), f'c = 0.8 fcu (app's rule).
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
     * Load inside the critical section, ECP only: Qup = Ru - wu (c + d)^2 (Fig 6-12c shows the column reaction and the
     * shear taken at the critical section; Eq 4-44 gives qup = Qup / (bo d)). Pass wuKnM2 = 0 for no deduction
     * (SBC/ACI keep the whole column load: conservative, no page read states the deduction for them).
     */
    fun qup(ruKn: Double, wuKnM2: Double, columnMm: Double, dMm: Double): Double =
        maxOf(0.0, ruKn - wuKnM2 * (columnMm + dMm) * (columnMm + dMm) / 1e6)

    // ══════════════════════════════════════════════════════════════════════════════════════════════════════════════
    // ECP 203-2025 6-2-5-7-1: the moment transferred to the head, interior column
    // ══════════════════════════════════════════════════════════════════════════════════════════════════════════════

    /**
     * Critical section width for the moment transfer, ECP 203-2025 Fig 6-13, interior column block:
     * b0 = the lesser of (c1 + c2) and (c2 + 3 t), with c1 the column side along the direction the moment is taken in,
     * c2 the side perpendicular to it, and **t the slab thickness**. The block reads "b0 = the lesser of c2 + c1,
     * c2 + 3t".
     *
     * t was transcribed as the rib spacing in the first reading, and a test pinned that transcription, so the wrong
     * quantity survived. It is the thickness: the corner blocks below the interior one bound the strip with (y + x/2)
     * and (y + 1.5t), and 1.5t there is a multiple of a slab thickness, not of a rib layout. The figure does not label
     * t in the crops this project holds, so the app adopts the member's own thickness - a strip width is a dimension of
     * the slab.
     *
     * Read at 400 dpi for the interior block; the edge and corner blocks were read at 600 dpi, and it is that reading
     * which disambiguates this term. The earlier note here said the other five blocks were legible but unmapped, and
     * those are the blocks that caught the error, so the note now says what they settled.
     */
    fun b0InteriorMm(c1Mm: Double, c2Mm: Double, thicknessMm: Double): Double =
        min(c1Mm + c2Mm, c2Mm + 3.0 * thicknessMm)

    /**
     * Polar moment of the interior critical section about its own centroid, ECP 203-2025 Eq 6-23:
     * J_cy = d (c1 + d)^3 / 6 + d^3 (c1 + d) / 6 + d ((c1 + d)^2 (c2 + d)) / 2.
     *
     * The exponent on the first bracket prints as a speck in the scan and is read as 3: with 1 that term is an area
     * while the second term's d^3 is crisp and J must be fourth-order. The reading is stated here rather than hidden.
     */
    fun jcYInteriorMm4(c1Mm: Double, c2Mm: Double, dMm: Double): Double {
        val a = c1Mm + dMm
        return dMm * a * a * a / 6.0 + dMm * dMm * dMm * a / 6.0 + dMm * (a * a * (c2Mm + dMm)) / 2.0
    }

    /**
     * Strip width b0 for an edge column at a free edge, ECP 203-2025 Fig 6-13, the panel that carries the span limit:
     * b0 = the lesser of (c2 + y), (c2 + 3 t) and l2 / 2.
     *
     * Which panel is which is decided by the expressions, not by the sketches: the figure's drawings are printed light
     * enough that the outlines do not survive a legible scan, so the mapping rests on the arithmetic. This panel is the
     * only one carrying l2 / 2, and half the adjacent span bounds a strip only where there is no slab beyond the edge,
     * so it is the free-edge case. The panel without y and without a span term - the lesser of (c2 + c1) and (c2 + 3 t)
     * - bounds the strip by the column's own dimensions and is the spandrel case, which is the larger of the two and is
     * not used here.
     *
     * The second term is three times the slab thickness t - the same t, and the same correction, as [b0InteriorMm]:
     * it arrived here transcribed as three times the rib spacing, which is a different quantity and a larger one at
     * ordinary dimensions, so the minimum could return a strip wider than the print allows.
     *
     * [yMm] is the distance from the column face to the free edge and [l2Mm] the span perpendicular to the edge. ECP
     * 203 does not define y in the text this project holds, so the app adopts the reading the figure draws: the distance
     * from the column face to the free edge, which is the distance ColumnPlacement carries. Where the readings could
     * differ, the smaller b0 is taken, because b0 spreads the transferred moment over the strip and the figure itself
     * takes the lesser of its expressions.
     */
    fun b0EdgeFreeMm(c2Mm: Double, yMm: Double, thicknessMm: Double, l2Mm: Double): Double {
        val terms = listOf(c2Mm + yMm, c2Mm + 3.0 * thicknessMm, l2Mm / 2.0).filter { it.isFinite() && it > 0.0 }
        return if (terms.isEmpty()) Double.NaN else terms.min()
    }

    /**
     * C_AB for the edge column, ECP 203-2025 Eq 6-24b:
     * C_AB = (c1 + 0.5 d)^2 / [(c2 + d) + 2 (c1 + 0.5 d)].
     *
     * It is the distance from the section centroid to side AB of the three-sided section of Fig 6-15. The square in
     * the numerator is read from the arithmetic as well as the print: C_AB is the first moment of a perimeter made of
     * one side of length (c2 + d) lying on AB and two perpendicular legs of length (c1 + 0.5 d); the legs contribute
     * (c1 + 0.5 d)^2, the side on AB contributes nothing, so the numerator is that square over the perimeter, which is
     * the printed denominator. The two agree, which is why the exponent is stated here rather than assumed.
     */
    fun cAbEdgeMm(c1Mm: Double, c2Mm: Double, dMm: Double): Double {
        val leg = c1Mm + 0.5 * dMm
        val perimeter = (c2Mm + dMm) + 2.0 * leg
        return if (perimeter > 0.0) leg * leg / perimeter else Double.NaN
    }

    /**
     * C_CD for the edge column: the distance from the same centroid to the opposite side CD.
     *
     * ECP 203-2025 does not print a formula for it - 6-24a uses it and 6-24b defines only C_AB. Fig 6-15 dimensions
     * the section as (c1 + 0.5 d) across and (c2 + d) down and draws C_AB and C_CD on the same line from the
     * centroidal axis Y-Y to the two parallel sides, so the two distances add to the section's own dimension in that
     * direction: C_CD = (c1 + 0.5 d) - C_AB. That is geometry, not a reading of a formula the print does not have.
     */
    fun cCdEdgeMm(c1Mm: Double, c2Mm: Double, dMm: Double): Double =
        (c1Mm + 0.5 * dMm) - cAbEdgeMm(c1Mm, c2Mm, dMm)

    /**
     * Polar moment of the edge critical section about its own centroid, ECP 203-2025 Eq 6-24a:
     * J_cy = d (c2 + d) C_AB^2 + (2/3) d C_CD^3 + (2/3) d C_AB^3 + (1/6) (c1 + 0.5 d) d^3.
     *
     * Read term by term at 500 dpi. C_CD appears only in the second term, and [cCdEdgeMm] says where it comes from.
     */
    fun jcYEdgeMm4(c1Mm: Double, c2Mm: Double, dMm: Double): Double {
        val cAb = cAbEdgeMm(c1Mm, c2Mm, dMm)
        val cCd = cCdEdgeMm(c1Mm, c2Mm, dMm)
        if (!cAb.isFinite() || !cCd.isFinite()) return Double.NaN
        return dMm * (c2Mm + dMm) * cAb * cAb +
            (2.0 / 3.0) * dMm * cCd * cCd * cCd +
            (2.0 / 3.0) * dMm * cAb * cAb * cAb +
            (1.0 / 6.0) * (c1Mm + 0.5 * dMm) * dMm * dMm * dMm
    }

    /**
     * Fraction of the unbalanced moment taken by flexure, ECP 203-2025 Eq 6-20:
     * gamma_f = 1 / (1 + (2/3) sqrt(b1 / b2)), b1 the critical section in the direction of analysis and b2 the one
     * perpendicular to it. [b0InteriorMm] gives both, each with its own column side in the c1 slot.
     */
    fun gammaF(b1Mm: Double, b2Mm: Double): Double =
        if (!(b1Mm > 0.0 && b2Mm > 0.0)) Double.NaN else 1.0 / (1.0 + (2.0 / 3.0) * sqrt(b1Mm / b2Mm))

    /** Fraction taken by the eccentric shear, ECP 203-2025 Eq 6-21: gamma_q = 1 - gamma_f. */
    fun gammaQ(b1Mm: Double, b2Mm: Double): Double = 1.0 - gammaF(b1Mm, b2Mm)

    /**
     * The geometry and the transfer fraction that Eq 6-22b needs for the interior column, all of it from the print.
     * [armMm] is the distance from the section centroid to the face where the transfer adds: (c1 + d)/2, the
     * dimension chain of Fig 6-14 which splits the c1 + d side of the section at its centroid.
     */
    data class MomentTransferY(
        val b1Mm: Double,
        val b2Mm: Double,
        val b0Mm: Double,
        val jcMm4: Double,
        val armMm: Double,
        val gammaF: Double,
        val gammaQ: Double
    )

    fun momentTransferYInterior(c1Mm: Double, c2Mm: Double, dMm: Double, thicknessMm: Double): MomentTransferY {
        val b1 = b0InteriorMm(c1Mm, c2Mm, thicknessMm)
        val b2 = b0InteriorMm(c2Mm, c1Mm, thicknessMm)
        return MomentTransferY(
            b1Mm = b1,
            b2Mm = b2,
            b0Mm = min(b1, b2),
            jcMm4 = jcYInteriorMm4(c1Mm, c2Mm, dMm),
            armMm = (c1Mm + dMm) / 2.0,
            gammaF = gammaF(b1, b2),
            gammaQ = gammaQ(b1, b2)
        )
    }

    /**
     * The geometry and transfer fraction Eq 6-22b needs for an edge column at a free edge, from the print and from the
     * two adopted readings stated beside [b0EdgeFreeMm].
     *
     * b1 and b2 are the free-edge strip width taken in the direction of analysis and perpendicular to it, each with its
     * own column side in the c2 slot of the printed expression. The free-edge distance y and the adjacent span l2 are
     * the same in both directions: y is a property of the column's position against the edge, and l2 is the span the
     * figure's l2 / 2 term bounds the strip by. Where the figure allows more than one reading, this is the one that
     * gives the smaller b0, and the code says so rather than leaving it to be inferred from the arithmetic.
     *
     * The arm is C_AB from Eq 6-24b, the distance from the section centroid to the side the transfer adds to.
     */
    fun momentTransferYEdge(
        c1Mm: Double,
        c2Mm: Double,
        dMm: Double,
        thicknessMm: Double,
        yMm: Double,
        l2Mm: Double
    ): MomentTransferY {
        val b1 = b0EdgeFreeMm(c2Mm, yMm, thicknessMm, l2Mm)
        val b2 = b0EdgeFreeMm(c1Mm, yMm, thicknessMm, l2Mm)
        return MomentTransferY(
            b1Mm = b1,
            b2Mm = b2,
            b0Mm = min(b1, b2),
            jcMm4 = jcYEdgeMm4(c1Mm, c2Mm, dMm),
            armMm = cAbEdgeMm(c1Mm, c2Mm, dMm),
            gammaF = gammaF(b1, b2),
            gammaQ = gammaQ(b1, b2)
        )
    }

    /**
     * Stress the transferred moment adds to the head, ECP 203-2025 Eq 6-22b:
     * qy = M_fy gamma_qy C_AB / J_cy, in N/mm2 when M_fy is in kN.m, C_AB in mm and J_cy in mm4.
     *
     * C_AB is the arm from the section centroid to the side where the transfer adds. For the interior column that is
     * the half of the c1 + d side that Fig 6-14 splits at the centroid, so the arm is [MomentTransferY.armMm]. The
     * print's C_AB formula, Eq 6-24b, belongs to the offset (edge) section and is not used here.
     */
    fun transferredStressMpa(momentKnM: Double, transfer: MomentTransferY): Double {
        if (!(transfer.jcMm4 > 0.0) || !transfer.gammaQ.isFinite()) return Double.NaN
        return momentKnM * 1e6 * transfer.gammaQ * transfer.armMm / transfer.jcMm4
    }

    /**
     * The three values the head card carries, kept apart so a failure names which half moved it: the vertical-load
     * punching stress of Eq 4-44, the stress the transferred moment adds per Eq 6-22b, and their sum against the
     * concrete resistance of Eq 4-46. Stresses in N/mm2.
     */
    data class HeadPunching(
        val verticalStressMpa: Double,
        val transferredStressMpa: Double,
        val totalStressMpa: Double,
        val capacityMpa: Double,
        val isSafe: Boolean,
        val utilizationRatio: Double,
        val transfer: MomentTransferY
    )

    /**
     * Punching at the interior head with the transferred moment included. bo for the vertical-load stress is the
     * perimeter of 4-2-2-4 (4 c + 4 d); b0 from Fig 6-13 enters only the transfer fraction, through b1 and b2.
     * [momentKnM] is M_fy, the moment the head transfers; the caller states where it took it from.
     *
     * The extent of a solid head is not an input and not a condition. ECP 203-2025 6-2-2-6-3 designs a waffle
     * carried on columns like a flat slab on two conditions only - rib spacing up to 1.50 m and topping not less
     * than max(e/12, 50 mm) - and 6-2-5-7-1 takes its section at the column, so a head is optional and its size
     * changes none of the quantities below. A guard that refused unless the head enclosed the column by a full
     * effective depth stood in both transfer functions until 28 Dec; it refused the case the code permits.
     */
    fun punchingInteriorWithTransfer(
        fcu: Double,
        columnMm: Double,
        ribSpacingMm: Double,
        totalDepthMm: Double,
        ruKn: Double,
        wuKnM2: Double,
        momentKnM: Double
    ): HeadPunching {
        val d = effectiveDepth(totalDepthMm)
        val transfer = momentTransferYInterior(columnMm, columnMm, d, totalDepthMm)
        if (!(totalDepthMm > 0.0 && d > 0.0)) {
            return HeadPunching(Double.NaN, Double.NaN, Double.NaN, 0.0, false, Double.POSITIVE_INFINITY, transfer)
        }
        val bo = 4.0 * columnMm + 4.0 * d
        val vertical = qup(ruKn, wuKnM2, columnMm, d) * 1000.0 / (bo * d)
        val transferred = transferredStressMpa(momentKnM, transfer)
        val total = vertical + transferred
        val capacity = ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnMm, columnMm)
        val ok = total.isFinite() && capacity > 0.0 && total <= capacity + 1e-9
        // The division goes through the shared helper; the guards stay. A non-finite sum and a capacity that could
        // not be formed give a ratio that is a marker, not a number.
        val util = com.civileg.app.domain.calculations.utils.UtilizationDisplay.demandOverCapacity(total, capacity)
            ?: Double.POSITIVE_INFINITY
        return HeadPunching(vertical, transferred, total, capacity, ok, util, transfer)
    }

    /**
     * Punching at an edge or corner head with the transferred moment included, ECP 203-2025 6-2-5-7-1 with 4-2-2-4.
     *
     * The vertical-load perimeter is the truncated one of 4-2-2-4: [PunchingPerimeter.truncated] takes the full 4c + 4d
     * and cuts it by the free-edge distance, and the capacity of Eq 4-46-a takes the position's alpha (3 for an edge, 2
     * for a corner). The reaction is the caller's input - the code takes it as given - and the moment is the one the
     * caller states. [placement] carries the position and the free-edge distance the truncated perimeter and the edge
     * b0 both read.
     */
    fun punchingEdgeWithTransfer(
        fcu: Double,
        columnMm: Double,
        ribSpacingMm: Double,
        totalDepthMm: Double,
        ruKn: Double,
        wuKnM2: Double,
        momentKnM: Double,
        l2Mm: Double,
        placement: com.civileg.app.domain.calculations.ColumnPlacement
    ): HeadPunching {
        val d = effectiveDepth(totalDepthMm)
        val yMm = placement.offsetMm ?: Double.NaN
        val transfer = momentTransferYEdge(columnMm, columnMm, d, totalDepthMm, yMm, l2Mm)
        if (!(totalDepthMm > 0.0 && d > 0.0) || !yMm.isFinite()) {
            return HeadPunching(Double.NaN, Double.NaN, Double.NaN, 0.0, false, Double.POSITIVE_INFINITY, transfer)
        }
        val full = 4.0 * columnMm + 4.0 * d
        val bo = com.civileg.app.domain.calculations.PunchingPerimeter.truncated(full, columnMm, columnMm, d, placement)
        val vertical = qup(ruKn, wuKnM2, columnMm, d) * 1000.0 / (bo * d)
        val transferred = transferredStressMpa(momentKnM, transfer)
        val total = vertical + transferred
        val capacity = ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnMm, columnMm, placement.position)
        val ok = total.isFinite() && capacity > 0.0 && total <= capacity + 1e-9
        val util = com.civileg.app.domain.calculations.utils.UtilizationDisplay.demandOverCapacity(total, capacity)
            ?: Double.POSITIVE_INFINITY
        return HeadPunching(vertical, transferred, total, capacity, ok, util, transfer)
    }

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
        // The division goes through the shared helper. The 2.0 marker for a head that does not enclose the column
        // stays as it was, and so does the infinity when the capacity could not be formed.
        val util = if (!inside) 2.0
        else com.civileg.app.domain.calculations.utils.UtilizationDisplay.demandOverCapacity(vuKn, vc)
            ?: Double.POSITIVE_INFINITY
        return WaffleSlabDesign.PunchingShearCheck(vuKn, vc, ok, util, utilizationIsFailureMarker = !inside || !util.isFinite())
    }

    /** ECP 203 Table 6-2 (first table, ribs both ways with full flange); same values as the design reference Marcus table. r = 1.0 ... 2.0 step 0.1. */
    private val R_ALPHA = doubleArrayOf(0.396, 0.473, 0.543, 0.606, 0.660, 0.706, 0.746, 0.778, 0.806, 0.830, 0.849)
    private val R_BETA = doubleArrayOf(0.396, 0.333, 0.262, 0.212, 0.172, 0.140, 0.113, 0.093, 0.077, 0.063, 0.053)

    private fun interp(tab: DoubleArray, r: Double): Double {
        val x = ((r.coerceIn(1.0, 2.0) - 1.0) * 10.0)
        val i = x.toInt().coerceAtMost(9)
        return tab[i] + (tab[i + 1] - tab[i]) * (x - i)
    }

    /** Verified low-live-load branch only; ECP printed Table 6-2(a). */
    fun loadShare(rLongOverShort: Double, liveKnM2: Double): Triple<Double, Double, String> {
        require(rLongOverShort in 1.0..2.0 && liveKnM2 in 0.0..5.0)
        return Triple(interp(R_ALPHA, rLongOverShort), interp(R_BETA, rLongOverShort), "ECP 203 Table 6-2(a); the design reference")
    }

    data class HeadFlexure(val notes: List<String>, val asReqMm2: Double, val mNegColumnStripKnM: Double)

    /** ECP 203 Table 6-3, interior panel without drop panel: Ln/35 (fy 350), 33 (420), 31 (500), 26 (600), 22 (700); next higher grade used. */
    fun ecpMinThicknessDivisor(fy: Double): Double = when {
        fy <= 350.0 -> 35.0
        fy <= 420.0 -> 33.0
        fy <= 500.0 -> 31.0
        fy <= 600.0 -> 26.0
        else -> 22.0
    }

    /**
     * Head flexure by the ECP flat-slab empirical method, PRELIMINARY (ECP 203 Eq 6-18, Table 6-5 interior panel,
     * column strip negative = 45 % of M; column strip width = half the shorter span). It is the flat-slab method applied to a
     * waffle with solid heads; the conditions that the entered data fail are printed. D = column size (largest circle in the
     * column). Section: strip width x total depth, d = effectiveDepth, single reinforcement, Eq 4-1/4-2, Rmax Table 4-1.
     * Minimum steel is not checked here. Also the Table 6-3 thickness check.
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
        notes.add("Head flexure PRELIMINARY: ECP 203 flat-slab empirical method (Eq 6-18 and Table 6-5) applied to a waffle slab with solid heads; M0 = (wu L2/8)(L1 - 2D/3)^2 = ${"%.1f".format(m0)} kNm (L1 = ${"%.2f".format(l1)} m, L2 = ${"%.2f".format(l2)} m, D = column ${"%.0f".format(columnMm)} mm); interior column-strip negative = 0.45 M0 = ${"%.1f".format(mCol)} kNm over ${"%.0f".format(bStrip)} mm")
        val failed = mutableListOf<String>()
        failed.add("at least 3 rows of panels each way (cond. 1): one panel entered, not met")
        if (l1 / l2 > 1.3) failed.add("panel length/width <= 1.3 (cond. 1): ${"%.2f".format(l1 / l2)}, not met")
        failed.add("adjacent spans differ by <= 20 % and columns offset <= 10 % (cond. 2): single span entered, not verifiable")
        if (liveKnM2 > 2.0 * deadKnM2) failed.add("live load <= 2 x dead load (cond. 3): ${"%.1f".format(liveKnM2)} > ${"%.1f".format(2.0 * deadKnM2)}, not met")
        notes.add(" conditions of the empirical method not met by this input: " + failed.joinToString("; "))
        var asReq = Double.NaN
        if (d > 0.0 && bStrip > 0.0) {
            val fyd = fy / 1.15
            val fcd = 0.67 * fcu / 1.5
            val mu = mCol * 1e6
            val disc = d * d - 2.0 * mu / (fcd * bStrip)
            val muMax = com.civileg.app.domain.calculations.ecp.ECP2025Flexure.rMax(fy) * fcu * bStrip * d * d / 1.5
            if (disc < 0.0 || mu > muMax) {
                notes.add("Head flexure: the head section (b = ${"%.0f".format(bStrip)} mm, d = ${"%.0f".format(d)} mm) exceeds the single-reinforcement limit (Eq 4-4), bars not computed; increase the head depth")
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
        notes.add("Thickness (ECP 203 Table 6-3, interior panel, no drop, fy row >= ${"%.0f".format(fy)}): h = ${"%.0f".format(totalDepthMm)} mm ${if (totalDepthMm >= hMin) ">=" else "<"} Ln/${"%.0f".format(div)} = ${"%.0f".format(hMin)} mm (Ln = ${"%.0f".format(ln)} mm)" + if (totalDepthMm >= hMin) "" else ", not met")
        notes.add("Deflection is not computed: ECP 203 and give only thickness limits for slabs, no waffle deflection procedure; the design reference files not available")
        return HeadFlexure(notes, asReq, mCol)
    }
}
