// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import kotlin.math.PI
import kotlin.math.floor

/**
 * Where the bars of one beam or rib face go: how many per row, how many rows, and where the steel centroid ends up.
 *
 * Sources (every limit is cited, none is invented):
 *  - the design reference: bar dia 12 to 25 mm; at most 3 rows;
 *    at least 2 bars in a row; spacing S = 25 mm; bars per row n = (b - 25) / (dia + 25), from b - 50 = n dia + (n - 1) S.
 *  - same book: with more than one row every upper bar sits above a lower bar; arrangements for n = 3, 4, 5
 *    (n = 4 with 7 bars is marked "not a symmetric section"); two diameters only if consecutive in 12,16,18,20,22,25,
 *    larger bars in the corners, at least 2 bars of each diameter, symmetric as far as possible.
 *  - The 2-per-row and 3-row limits are app rules and are applied on every code, because a single-bar row is
 *    not a designable section for this app. SBC 304-CR 2018 and ACI 318M-14 state no minimum bar count -
 *    their bar-layout clauses set clear spacing and layer contact - so the 2-per-row rule is cited to no
 *    clause and must never be. The diameter table is the design reference's and applies on the ECP path.
 *  - SBC 304-CR 2018 25.2.1: clear spacing in a layer at least the greatest of 25 mm, db and 4/3 dagg;
 *    25.2.2: upper layers directly above the lower layer with at least 25 mm clear between layers.
 */
object BeamBarLayout {

    enum class Code { ECP, SBC_ACI }

    // An app list, not a code list: 12, 16, 20 and 25 mm are ES 262-2/2021 Table 2 diameters (printed 8) and 18
    // and 22 mm are permitted by agreement under clause 5, which prints no nominal diameter for them.
    val DIAMETERS = listOf(12, 16, 18, 20, 22, 25)
    const val MAX_ROWS = 3                            // the design reference
    /** The hard stop on the bar count, behind the layout rules: more bars than this is not a section this app places.
     *  Enforced in [layout], so every caller - the flexure search, the doubly reinforced paths and the ribs - gets the
     *  same limit and the same refusal. */
    const val MAX_BARS = 40
    const val MIN_BARS_PER_ROW = 2                    // the design reference

    data class Layout(
        val diameter: Int,
        val total: Int,
        val perRow: Int,                // n: most bars that fit in one row
        val rows: List<Int>,            // bar count per row, bottom (tension) row first
        val rowCentroidMm: List<Double>,// centre of each row measured from the tension face of the concrete
        val centroidMm: Double,         // steel centroid measured from the tension face
        val symmetric: Boolean,
        val ok: Boolean,
        val problem: String?,           // exact text when it does not fit, else null
        val sentence: String            // plain statement for the user
    )

    /** Clear spacing in a row, mm. ECP: the design reference (25 mm). SBC: 25.2.1 with an assumed 20 mm aggregate. */
    fun clearSpacing(code: Code, dia: Int, aggregateMm: Double = 20.0): Double =
        if (code == Code.ECP) 25.0 else maxOf(25.0, dia.toDouble(), 4.0 / 3.0 * aggregateMm)

    /** Clear distance between rows, mm. ECP: the design reference (S = 25 mm). SBC: 25.2.2. */
    fun rowGap(@Suppress("UNUSED_PARAMETER") code: Code) = 25.0

    /**
     * n = bars that fit in one row. [sideMm] is the distance from the concrete face to the bar surface:
     * cover + stirrup dia. the design reference's own form, n = (b - 25)/(dia + 25), assumes 25 mm on each side of the bar
     * line (b - 50); for it pass sideMm = 25. Otherwise the same equation is solved with the app's cover and stirrup.
     */
    fun barsPerRow(code: Code, widthMm: Double, dia: Int, sideMm: Double, aggregateMm: Double = 20.0): Int {
        val s = clearSpacing(code, dia, aggregateMm)
        return floor((widthMm - 2 * sideMm + s) / (dia + s) + 1e-9).toInt()
    }

    /** Bars per row, bottom row first: the bottom row is filled to n, the rest is split over the upper rows (the design reference). */
    fun distribute(total: Int, n: Int): List<Int> {
        if (n < 1) return emptyList()
        val rows = (total + n - 1) / n
        if (rows <= 1) return listOf(total)
        // as even as possible, larger share at the bottom: 4 bars n=3 -> 2+2; 5 -> 3+2; 6 -> 3+3; 7 (3 rows) -> 3+2+2
        val base = total / rows
        val extra = total % rows
        return List(rows) { i -> base + if (i < extra) 1 else 0 }
    }

    /** Upper row of 2 sits on the outer bars of a lower row; otherwise row counts must share parity to stay symmetric. */
    private fun isSymmetric(rows: List<Int>): Boolean =
        rows.zipWithNext().all { (lo, up) -> up == 2 || up == 1 && lo % 2 == 1 || (lo - up) % 2 == 0 }

    fun layout(
        code: Code,
        widthMm: Double,
        dia: Int,
        total: Int,
        coverMm: Double,
        stirrupDiaMm: Double,
        aggregateMm: Double = 20.0
    ): Layout {
        val side = coverMm + stirrupDiaMm
        val n = barsPerRow(code, widthMm, dia, side, aggregateMm)
        val rows = distribute(total, n)
        val gap = rowGap(code)
        val first = coverMm + stirrupDiaMm + dia / 2.0
        val centres = rows.indices.map { first + it * (dia + gap) }
        val centroid = if (rows.isEmpty()) first else rows.indices.sumOf { rows[it] * centres[it] } / total
        var problem: String? = null
        val ecp = code == Code.ECP
        // The hard stop applies on every code and every caller: a face that needs more than MAX_BARS bars is not a
        // section this app places, and the layout says so instead of reporting a count nobody can build.
        if (total > MAX_BARS) problem = "The required steel cannot be placed in this section: $total bars of dia $dia mm " +
            "is past the limit of $MAX_BARS bars in one face. Use fewer, larger bars or a larger section. / " +
            "لا يمكن وضع حديد التسليح المطلوب في هذا المقطع: $total سيخاً بقطر $dia مم يتجاوز حد $MAX_BARS سيخاً في الوجه الواحد. " +
            "استخدم أسياخاً أقل وأكبر قطراً أو مقطعاً أكبر."
        else if (ecp && dia !in DIAMETERS) problem = "Bar dia $dia mm is not one of the diameters this layout offers, " +
            "12, 16, 18, 20, 22 and 25 mm. That list is the app's: 12, 16, 20 and 25 mm are ES 262-2/2021 Table 2 " +
            "diameters, and 18 and 22 mm are not in the table but are permitted by agreement between producer and " +
            "purchaser under clause 5."
        else if (n < MIN_BARS_PER_ROW) problem = "At least two bars per row are needed to form a designable section. " +
            "This is an app rule, not a code one: the SBC clear-spacing clauses set spacing and layer contact, " +
            "not a minimum bar count. Widen the rib or reduce the cover."
        else if (ecp && total < MIN_BARS_PER_ROW) problem = "At least $MIN_BARS_PER_ROW bars are required in a row (the design reference)."
        else if (ecp && rows.size > MAX_ROWS) problem = "$total bars of dia $dia mm need ${rows.size} rows at $n per row; at most $MAX_ROWS rows are allowed (the design reference). Use fewer, larger bars or widen the section."
        else if (ecp && rows.size > 1 && rows.last() < MIN_BARS_PER_ROW) problem = "The upper row would hold ${rows.last()} bar; at least $MIN_BARS_PER_ROW per row (the design reference)."
        val sym = isSymmetric(rows)
        val text = if (problem != null) problem else {
            val split = if (rows.size == 1) "one row of ${rows[0]}" else rows.joinToString(" + ")
            "$total dia $dia: $split ($n fit per row at ${"%.0f".format(clearSpacing(code, dia, aggregateMm))} mm clear)" +
                (if (!sym) (if (ecp) ", not a symmetric section (the design reference)" else ", rows are not symmetric about the centre line") else "")
        }
        return Layout(dia, total, n, rows, centres, centroid, sym, problem == null, problem, text)
    }

    /** Effective depth from the steel centroid: d = h - centroid. */
    fun effectiveDepth(heightMm: Double, l: Layout) = heightMm - l.centroidMm

    fun area(dia: Int, count: Int) = count * PI * dia * dia / 4.0

    /** One candidate: [n] bars of [dia], their layout, the effective depth used and the capacity with it (kN.m). */
    class Cand(val dia: Double, val n: Int, val layout: Layout, val dUsed: Double, val cap: Double)

    /**
     * Same steps for every code: for a diameter take the smallest count that gives As required, lay it out by the width,
     * move d to the steel centroid, check the capacity with that d, and add bars until the capacity holds or the layout stops fitting.
     * [capacity] returns kN.m for (effective depth, steel area).
     */
    fun candidate(
        code: Code, widthMm: Double, dia: Double, astRequired: Double, effectiveDepth: Double,
        coverMm: Double, stirrupMm: Double, demandKnM: Double,
        capacity: (Double, Double) -> Double
    ): Cand {
        val area = PI * dia * dia / 4
        val need = kotlin.math.ceil(astRequired / area - 1e-9).toInt().coerceAtLeast(2)
        var n = need
        var best: Cand? = null
        while (true) {
            val l = layout(code, widthMm, dia.toInt(), n, coverMm, stirrupMm)
            val shift = if (l.rows.size > 1) l.centroidMm - l.rowCentroidMm[0] else 0.0
            val dUsed = effectiveDepth - shift
            val cap = capacity(dUsed, n * area)
            // The layout refuses first, in its own words: it is the rule that says why.
            if (!l.ok) return Cand(dia, n, l, dUsed, cap)
            if (cap >= demandKnM - 1e-9) return Cand(dia, n, l, dUsed, cap)
            // Out of bars with the demand still unmet: the hard stop is a refusal, not a design.
            if (n >= MAX_BARS) {
                val msg = cannotPlace(dia, n, cap, demandKnM, ranOutOfBars = true)
                return Cand(dia, n, l.copy(ok = false, problem = msg, sentence = msg), dUsed, cap)
            }
            val here = Cand(dia, n, l, dUsed, cap)
            val b = best
            if (b != null && cap <= b.cap) {
                // Another bar did not raise the capacity: each extra row moves the steel centroid down, which lowers d.
                // The best count found stays, and it cannot carry the demand.
                val msg = "The required steel cannot be placed in this section: with ${dia.toInt()} mm bars the capacity peaks at " +
                    "${"%.1f".format(b.cap)} kN.m with ${b.n} bars, below the demand of ${"%.1f".format(demandKnM)} kN.m, and more bars lower the " +
                    "effective depth so the capacity falls. / لا يمكن وضع حديد التسليح المطلوب في هذا المقطع: أقصى سعة بأسياخ " +
                    "${dia.toInt()} مم هي ${"%.1f".format(b.cap)} كن.م عند ${b.n} أسياخ، وهي أقل من العزم المطلوب ${"%.1f".format(demandKnM)} كن.م، " +
                    "وزيادة الأسياخ تقلل العمق الفعال فتنخفض السعة."
                return Cand(dia, b.n, b.layout.copy(ok = false, problem = msg, sentence = msg), b.dUsed, b.cap)
            }
            best = here
            n++
        }
    }

    /**
     * The refusal, in both languages, saying which of the two things happened: the search ran out of bars with the
     * demand still unmet, or another bar stopped raising the capacity. Both mean the steel cannot be placed.
     */
    private fun cannotPlace(dia: Double, bars: Int, capacityKnM: Double, demandKnM: Double, ranOutOfBars: Boolean): String {
        val d = dia.toInt()
        val cap = "%.1f".format(capacityKnM)
        val dem = "%.1f".format(demandKnM)
        return if (ranOutOfBars) {
            "The required steel cannot be placed in this section: with $d mm bars the search reaches its limit of $MAX_BARS bars " +
                "at a capacity of $cap kN.m, still below the demand of $dem kN.m. Compression steel or a larger section is required. / " +
                "لا يمكن وضع حديد التسليح المطلوب في هذا المقطع: بأسياخ $d مم يصل البحث إلى حده الأقصى $MAX_BARS سيخاً " +
                "بسعة $cap كن.م، وهي أقل من العزم المطلوب $dem كن.م. ويلزم تسليح ضغط أو مقطع أكبر."
        } else {
            "The required steel cannot be placed in this section: with $d mm bars the capacity peaks at $cap kN.m with $bars bars, " +
                "below the demand of $dem kN.m, and more bars lower the effective depth so the capacity falls. / " +
                "لا يمكن وضع حديد التسليح المطلوب في هذا المقطع: أقصى سعة بأسياخ $d مم هي $cap كن.م عند $bars أسياخ، " +
                "وهي أقل من العزم المطلوب $dem كن.م، وزيادة الأسياخ تقلل العمق الفعال فتنخفض السعة."
        }
    }

    /**
     * The arrangement to build: the fewest bars, and among those the smallest diameter that achieves that count. The
     * owner's order is "fewest bars that is safe", so the search runs over arrangements that already pass - the layout
     * fits the width at the clause's clear distance, and the capacity covers the demand - and takes the one with the
     * least bars, breaking a tie toward the smaller bar. The count is what he asked for; the tie-break only stops that
     * count being filled with the biggest bar on the list, which would put 2 dia 32 in a 250 beam where 2 dia 22 covers
     * the same demand at 2 per cent over the required steel instead of 116. A diameter that fails the layer fit or the
     * capacity is not a candidate at all, so the answer falls to the next size down rather than to a count that does not fit.
     *
     * This is not a relaxation of anything: the demand passed in already carries the minimum-steel rule, and every
     * candidate's capacity is checked against it. Where only one arrangement passes, that is the answer however many bars
     * it has.
     *
     * The previous order took the smallest diameter whose layout and capacity held, which on a 250 x 500 section needing
     * 1300 mm2 gave twelve 12 mm bars where three 25 mm bars fit in one layer.
     */
    fun choose(cands: List<Cand>, demandKnM: Double): Cand {
        val passing = cands.filter { it.layout.ok && it.cap >= demandKnM - 1e-9 }
        return passing.minWithOrNull(compareBy<Cand> { it.n }.thenBy { it.dia })
            ?: cands.filter { it.layout.ok }.minWithOrNull(compareBy<Cand> { it.n }.thenBy { it.dia })
            ?: cands.last()
    }
}
