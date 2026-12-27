// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Straight-bar detailing of one flat slab panel from the printed ECP 203-2025 Figure 7-4-b-1 (no drop panel) and
 * 7-4-b-2 (with drop panel). Both figures give the same lengths, measured from the column face as multiples of the
 * clear span Ln:
 *   b = 0.20 Ln, c = 0.22 Ln, d = 0.30 Ln (minimum lengths).
 * Layout used (detailing choice, conservative steel; the bent-bar option of the figure is NOT issued):
 *  - Bottom bars of both strips, both directions: all straight, full panel length. The figure requires at least 50% of
 *    the bottom bars to continue to the supports; all of them do here. Each end runs min 75 mm past the support
 *    centre line (figure).
 *  - Top bars over the column, column strip: 50% extend d (0.30 Ln) and 50% extend b (0.20 Ln) each side of the column face.
 *  - Top bars over the column, middle strip: all extend c (0.22 Ln) each side of the column face.
 * Cutting lengths, the 12 m stock limit, lap splices and weights come from the shared
 * [SlabBarDetailing] helper: a bar longer than one stock length is cut into pieces and spliced with
 * lap = 1.3 lb (ECP 203-2025 4-2-5-4-1). No field cranks are issued on a flat slab: cranking is the
 * farmat/ghata bottom-mesh rule of the solid slab and hordi/waffle families.
 * Hooks, exterior-edge anchorage and the bent-bar option stay out of the schedule.
 */
object FlatSlabDetailing {
    const val EXT_B = 0.20
    const val EXT_C = 0.22
    const val EXT_D = 0.30
    const val SUPPORT_PAST_CENTRE_MM = 75.0

    enum class Zone { COLUMN_STRIP, MIDDLE_STRIP }

    data class Bar(
        val mark: String,
        val alongX: Boolean,
        val top: Boolean,
        val zone: Zone,
        val rebar: RebarResult,
        val count: Int,
        val lengthMm: Double,
        /** Extension each side of the column face (top bars), 0 for bottom bars. */
        val extensionMm: Double,
        val extensionLabel: String,
        /** Cut pieces of one bar after the stock split; one straight piece when no lap context was supplied. */
        val pieces: List<SlabBarDetailing.Piece> =
            listOf(SlabBarDetailing.Piece(count, lengthMm, SlabBarDetailing.PieceKind.STRAIGHT)),
        /** Whole mark in kg: the sum over pieces of count x cut length x d^2/162. */
        val weightKg: Double = count * SlabBarDetailing.weightKg(rebar.diameter, lengthMm)
    )

    data class Layout(
        val bars: List<Bar>,
        val skipped: List<String>,
        /** Notes from the shared helper: stock limit, lap length, splice spacing. Empty without a lap context. */
        val lapNotes: List<String> = emptyList(),
        /** true when at least one bar of this panel needed a splice. */
        val lapsIssued: Boolean = false
    )

    private fun fullCount(stripWidthMm: Double, spacingMm: Double, coverMm: Double): Int =
        (floor((stripWidthMm - 2 * coverMm) / spacingMm).toInt() + 1).coerceAtLeast(1)

    /**
     * Lap context for [SlabBarDetailing] from the page inputs. Null when the concrete or steel grade is
     * not known: the schedule then issues one piece per bar and the withheld list says that the 12 m
     * stock limit and the lap lengths are not applied.
     * [slabThicknessMm] bounds the concrete cast below a top bar, so the top-bar factor (eta = 1.30)
     * is applied only to a slab deeper than 300 mm, which is where it can actually apply.
     */
    fun codeContext(
        designCode: DesignCode,
        fcuMpa: Double,
        fyMpa: Double,
        slabThicknessMm: Double
    ): SlabBarDetailing.CodeContext? = SlabLapContext.of(designCode, fcuMpa, fyMpa, slabThicknessMm)

    fun layout(
        result: FlatSlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double,
        columnWidthMm: Double,
        columnDepthMm: Double,
        lapContext: SlabBarDetailing.CodeContext? = null
    ): Layout {
        require(lxMm > 0 && lyMm > 0 && columnWidthMm > 0 && columnDepthMm > 0)
        val skipped = mutableListOf<String>()
        val bars = mutableListOf<Bar>()
        var n = 1
        fun mk() = String.format(java.util.Locale.US, "%02d", n++)

        // Bars along X span lxMm and are spread across the strip width measured along Y, and the reverse.
        data class Dir(
            val alongX: Boolean, val span: Double, val colDim: Double, val colStripW: Double, val midStripW: Double,
            val colBot: RebarResult?, val midBot: RebarResult?, val colTop: RebarResult?, val midTop: RebarResult?
        )
        val dirs = listOf(
            Dir(true, lxMm, columnWidthMm, result.columnStripWidthX, lyMm - result.columnStripWidthX,
                result.columnStripBotRebar, result.middleStripBotRebar, result.columnStripTopRebar, result.middleStripTopRebar),
            Dir(false, lyMm, columnDepthMm, result.columnStripWidthY, lxMm - result.columnStripWidthY,
                result.columnStripBotRebarY, result.middleStripBotRebarY, result.columnStripTopRebarY, result.middleStripTopRebarY)
        )
        for (d in dirs) {
            val axis = if (d.alongX) "X" else "Y"
            if (d.colStripW <= 2 * coverMm || d.midStripW <= 2 * coverMm) {
                skipped.add("Direction $axis: strip width not larger than twice the cover, no bars scheduled")
                continue
            }
            val ln = d.span - d.colDim
            if (ln <= 0.0) { skipped.add("Direction $axis: clear span not positive"); continue }
            val botLen = d.span + 2 * SUPPORT_PAST_CENTRE_MM
            fun ok(r: RebarResult?, what: String): RebarResult? =
                if (r != null && r.diameter > 0 && r.spacing > 0) r
                else { skipped.add("Direction $axis $what: no reinforcement result, not scheduled"); null }

            ok(d.colBot, "column strip bottom")?.let {
                bars.add(Bar(mk(), d.alongX, false, Zone.COLUMN_STRIP, it, fullCount(d.colStripW, it.spacing.toDouble(), coverMm), botLen, 0.0, "all straight"))
            }
            ok(d.midBot, "middle strip bottom")?.let {
                bars.add(Bar(mk(), d.alongX, false, Zone.MIDDLE_STRIP, it, fullCount(d.midStripW, it.spacing.toDouble(), coverMm), botLen, 0.0, "all straight"))
            }
            ok(d.colTop, "column strip top")?.let {
                val full = fullCount(d.colStripW, it.spacing.toDouble(), coverMm)
                val nD = ceil(full * 0.5).toInt().coerceAtLeast(1)
                val nB = full - nD
                bars.add(Bar(mk(), d.alongX, true, Zone.COLUMN_STRIP, it, nD, d.colDim + 2 * EXT_D * ln, EXT_D * ln, "d = 0.30 Ln"))
                if (nB > 0) bars.add(Bar(mk(), d.alongX, true, Zone.COLUMN_STRIP, it, nB, d.colDim + 2 * EXT_B * ln, EXT_B * ln, "b = 0.20 Ln"))
            }
            ok(d.midTop, "middle strip top")?.let {
                bars.add(Bar(mk(), d.alongX, true, Zone.MIDDLE_STRIP, it, fullCount(d.midStripW, it.spacing.toDouble(), coverMm), d.colDim + 2 * EXT_C * ln, EXT_C * ln, "c = 0.22 Ln"))
            }
        }
        if (lapContext == null || bars.isEmpty()) return Layout(bars, skipped)

        // Stock split and laps for every bar of the panel, from the shared detailing helper.
        val groups = bars.map { b ->
            SlabBarDetailing.Group(
                mark = b.mark,
                diameterMm = b.rebar.diameter,
                count = b.count,
                role = if (b.top) SlabBarDetailing.Role.TOP else SlabBarDetailing.Role.BOTTOM,
                straightLengthMm = b.lengthMm,
                barSpacingMm = b.rebar.spacing.toDouble()
            )
        }
        val plan = SlabBarDetailing.plan(groups, lapContext)
        val scheduled = bars.mapIndexed { i, b ->
            val s = plan.scheduled[i]
            b.copy(pieces = s.pieces, weightKg = s.weightKg)
        }
        return Layout(scheduled, skipped, plan.notes, plan.scheduled.any { it.lapCount > 0 })
    }

    /** Total schedule steel in kg, or null when any strip could not be scheduled (the quantity is then not issued). */
    fun scheduleSteelKg(
        result: FlatSlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double,
        columnWidthMm: Double,
        columnDepthMm: Double,
        lapContext: SlabBarDetailing.CodeContext? = null,
        /** Slab thickness, mm: with [coverMm] it gives the stud length, so the total carries the stud ring. */
        slabThicknessMm: Double = 0.0
    ): Double? {
        if (columnWidthMm <= 0.0 || columnDepthMm <= 0.0) return null
        val l = layout(result, lxMm, lyMm, coverMm, columnWidthMm, columnDepthMm, lapContext)
        if (l.skipped.isNotEmpty() || l.bars.isEmpty()) return null
        // The same stud weight the schedule row carries, from the same helper, so the figure and the row agree.
        val studKg = FlatSlabStuds.weightKg(result, slabThicknessMm, coverMm) ?: 0.0
        return l.bars.sumOf { it.weightKg } + studKg
    }
}
