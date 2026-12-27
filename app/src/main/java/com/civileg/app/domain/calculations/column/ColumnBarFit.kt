// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * Relationship between bar diameter and bar count for a column section, per selected code.
 *
 * Every limit carries its source (book page, edition). A limit without a source is not in this file.
 *  - the design reference: bar dia 12..25 mm from the table 12,16,18,20,22,25; bars on the outer
 *    perimeter only; clear spacing at most 250 and at least 70 mm; one bar in every corner; 4 bars at least (rectangular),
 *    6 (circular); the number of bars of each diameter is even and symmetric about the C.G.
 *  - ECP 203-2025 6-4-7 (ب): steel ratio at most 4% / 5% / 6% by column position (middle / edge /
 *    corner), 8% only at lap splices. SBC 304-CR 2018 10.6.1.1 for the other code.
 *  - SBC 304-CR 2018 10.6.1.1: 1% to 8% of Ag. 10.7.3.1: 4 bars in rectangular ties, 6 in spirals/circular.
 *  - SBC 304-CR 2018 25.2.3: clear spacing at least the greatest of 40 mm, 1.5 db and 4/3 dagg.
 * The even, symmetric count is the app's drawing rule (the design reference); SBC 304 itself does not ask for it.
 */
object ColumnBarFit {

    enum class Code { ECP, SBC_ACI }

    /** Diameters allowed by the design reference. */
    val DIAMETERS = listOf(12, 16, 18, 20, 22, 25)

    data class Input(
        val code: Code,
        val widthMm: Double,
        val depthMm: Double,          // for circular: ignored, widthMm is the diameter
        val circular: Boolean,
        val coverMm: Double,
        val tieDiaMm: Double,
        val asRequiredMm2: Double,
        val maxSteelMm2: Double = 0.0, // code maximum steel for the section, 0 when not given
        val aggregateMm: Double = 20.0, // assumed maximum aggregate size, shown in the report when it governs
        /**
         * Where the column sits in the frame, which sets the ECP steel-ratio ceiling (4 / 5 / 6 per cent). Null when
         * the page has no position chosen: the ceiling then falls back to the middle-column 4 per cent and says so in
         * the notes, rather than passing an edge or corner column off as an interior one.
         */
        val position: ColumnPosition? = null
    )

    data class Fit(
        val diameter: Int,
        val countForArea: Int,        // smallest even count that gives As >= As,req
        val count: Int,               // count checked (given, or countForArea)
        val asProvidedMm2: Double,
        val ratioPercent: Double,
        val minClearMm: Double,
        val maxClearMm: Double,
        val maxCountThatFits: Int,    // largest even count with clear spacing >= minClear on the perimeter
        val minCountForMaxSpacing: Int,
        val fits: Boolean,
        val countError: String?,      // exact text for the count field, null if fine
        val diameterError: String?,   // exact text for the diameter field
        val notes: List<String>
    )

    private fun area(d: Int) = PI * d * d / 4.0

    private fun minClear(code: Code, d: Int, aggregate: Double): Double = when (code) {
        Code.ECP -> 70.0
        Code.SBC_ACI -> maxOf(40.0, 1.5 * d, 4.0 / 3.0 * aggregate)
    }

    private fun maxClear(code: Code): Double? = if (code == Code.ECP) 250.0 else null

    /**
     * Steel-ratio band for the section, in per cent.
     *
     * ECP 203-2025 6-4-7 (ب) sets the ceiling by the column's position: 4 per cent for a middle
     * column, 5 for an edge column, 6 for a corner column, and 8 only at lap splices (EcpColumnRules.maxSteelRatio,
     * which carries the same four values). The flat 4 per cent this file used before was the middle-column value
     * applied to every column, so an edge or corner column was reported as over a ceiling the reference does not set
     * for it. SBC 304-CR 2018 10.6.1.1: 1 to 8 per cent.
     */
    internal fun ratioLimits(code: Code, position: ColumnPosition?): Pair<Double, Double> =
        if (code == Code.ECP) {
            val at = position?.let { EcpColumnRules.maxSteelRatio(EcpColumnRules.steelPosition(it)) }
                ?: EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE)
            Pair(0.0, 100.0 * at)
        } else Pair(1.0, 8.0)

    private fun minBars(code: Code, circular: Boolean) = if (circular) 6 else 4

    private fun evenUp(n: Int) = if (n % 2 == 0) n else n + 1

    /** Largest even count that fits on the perimeter at clear spacing >= minClear. */
    fun maxCount(i: Input, d: Int): Int {
        val mc = minClear(i.code, d, i.aggregateMm)
        val edge = i.coverMm + i.tieDiaMm + d / 2.0   // bar centre from the concrete face
        return if (i.circular) {
            val dc = i.widthMm - 2 * edge
            val n = floor(PI * dc / (d + mc)).toInt()
            n - (n % 2)
        } else {
            val nW = floor((i.widthMm - 2 * edge) / (d + mc)).toInt() + 1
            val nD = floor((i.depthMm - 2 * edge) / (d + mc)).toInt() + 1
            if (nW < 2 || nD < 2) 0 else 2 * (nW + nD) - 4   // always even
        }
    }

    /** Smallest count that keeps clear spacing <= the maximum (the design reference, ECP only). */
    fun minCountForMaxSpacing(i: Input, d: Int): Int {
        val mx = maxClear(i.code) ?: return 0
        val edge = i.coverMm + i.tieDiaMm + d / 2.0
        return if (i.circular) {
            val dc = i.widthMm - 2 * edge
            ceil(PI * dc / (d + mx)).toInt()
        } else {
            val gW = ceil((i.widthMm - 2 * edge) / (d + mx)).toInt().coerceAtLeast(1)
            val gD = ceil((i.depthMm - 2 * edge) / (d + mx)).toInt().coerceAtLeast(1)
            2 * (gW + gD)
        }
    }

    fun check(i: Input, d: Int, givenCount: Int? = null): Fit {
        val a = area(d)
        val forArea = evenUp(max(ceil(i.asRequiredMm2 / a - 1e-9).toInt(), minBars(i.code, i.circular)))
        val n = givenCount ?: forArea
        val mc = minClear(i.code, d, i.aggregateMm)
        val mx = maxClear(i.code)
        val maxFit = maxCount(i, d)
        val minForSpacing = minCountForMaxSpacing(i, d)
        val ag = if (i.circular) PI * i.widthMm * i.widthMm / 4.0 else i.widthMm * i.depthMm
        val asProv = n * a
        val rho = asProv / ag * 100.0
        val (rMin, rMax) = ratioLimits(i.code, i.position)
        val src = if (i.code == Code.ECP) "the design reference / ECP 203" else "SBC 304 25.2.3"
        val notes = mutableListOf<String>()
        if (i.code == Code.ECP && i.position == null)
            notes.add("Column position not chosen: the 4 per cent middle-column ceiling of 6-4-7 (ب) is applied until one is chosen.")
        var countErr: String? = null
        var diaErr: String? = null

        if (d !in DIAMETERS) diaErr = "Bar diameter ${d} mm is not in the table 12, 16, 18, 20, 22, 25 mm (the design reference)."
        if (n < minBars(i.code, i.circular))
            countErr = "At least ${minBars(i.code, i.circular)} bars are required for a ${if (i.circular) "circular" else "rectangular"} column (" +
                (if (i.code == Code.ECP) "the design reference" else "SBC 304 10.7.3.1") + ")."
        else if (n % 2 != 0)
            countErr = "The number of bars must be even and symmetric about the C.G. (the design reference): use ${n + 1}."
        else if (n > maxFit)
            countErr = "$n bars of dia $d mm do not fit: the perimeter takes at most $maxFit at ${"%.0f".format(mc)} mm clear spacing ($src)."
        else if (mx != null && n < minForSpacing)
            countErr = "$n bars of dia $d mm leave more than ${"%.0f".format(mx)} mm clear between bars (the design reference): use at least $minForSpacing."
        if (countErr == null && rho > rMax + 1e-9)
            countErr = "Steel ratio ${"%.2f".format(rho)}% is above the ${"%.0f".format(rMax)}% maximum (" +
                (if (i.code == Code.ECP) "the design reference / ECP 203" else "SBC 304 10.6.1.1") + ")."
        if (countErr == null && rho < rMin - 1e-9)
            countErr = "Steel ratio ${"%.2f".format(rho)}% is below the ${"%.0f".format(rMin)}% minimum (SBC 304 10.6.1.1)."
        if (countErr == null && asProv + 1e-6 < i.asRequiredMm2)
            countErr = "$n bars of dia $d mm give ${"%.0f".format(asProv)} mm2, less than the required ${"%.0f".format(i.asRequiredMm2)} mm2: use at least $forArea."

        if (i.code == Code.SBC_ACI) notes.add("Maximum aggregate size taken as ${"%.0f".format(i.aggregateMm)} mm in the 4/3 dagg term of SBC 304 25.2.3 (assumed, not an input).")
        val fits = countErr == null && diaErr == null
        return Fit(d, forArea, n, asProv, rho, mc, mx ?: Double.NaN, maxFit, minForSpacing, fits, countErr, diaErr, notes)
    }

    /**
     * Economic = the fitting diameter with the least steel area (ties: the larger bar, fewer bars).
     * Safer = the economic choice with one more pair of bars of the same diameter, only if that still fits and stays
     * under the maximum steel ratio; otherwise the economic choice is returned unchanged (flag [Choice.saferAvailable]).
     */
    data class Choice(val fit: Fit?, val reason: String, val saferAvailable: Boolean = true)

    /**
     * Smallest even count of dia [d] that fits and carries As,req. The count may have to exceed the count needed for area
     * (maximum clear spacing, ECP); counts up to the perimeter limit are tried in turn.
     */
    fun smallestFitting(i: Input, d: Int): Fit? {
        val start = check(i, d).countForArea
        var n = start
        val limit = maxCount(i, d)
        while (n <= limit) {
            val f = check(i, d, n)
            if (f.fits) return f
            n += 2
        }
        return null
    }

    /** Most steel that any legal bar count and diameter can place in the section (null if no count is legal at all). */
    fun bestLegal(i: Input): Fit? =
        DIAMETERS.flatMap { d ->
            val top = maxCount(i, d)
            (minBars(i.code, i.circular)..top).filter { it % 2 == 0 }.map { check(i, d, it) }
        }.filter { f ->
                // legal apart from the required-steel check
                val e = f.countError
                f.diameterError == null && (e == null || e.contains("less than the required"))
            }
            .maxByOrNull { it.asProvidedMm2 }

    fun economic(i: Input): Choice {
        val ok = DIAMETERS.mapNotNull { smallestFitting(i, it) }
        val best = ok.minWithOrNull(compareBy<Fit> { it.asProvidedMm2 }.thenByDescending { it.diameter })
        if (best == null) {
            val req = "%.0f".format(i.asRequiredMm2)
            val bl = bestLegal(i)
            val reason = if (bl == null)
                "No bar count of dia 12..25 mm can be placed in this section at the minimum clear spacing: increase the section."
            else
                "No layout fits: the most steel that can be placed is ${bl.count} dia ${bl.diameter} = ${"%.0f".format(bl.asProvidedMm2)} mm2 " +
                "(limit: ${bl.maxCountThatFits} bars of dia ${bl.diameter} at ${"%.0f".format(bl.minClearMm)} mm minimum clear spacing, " +
                "perimeter only), below As required = $req mm2" +
                (if (i.maxSteelMm2 > 0.0 && i.asRequiredMm2 > i.maxSteelMm2 + 1e-9)
                    " (required $req mm2 exceeds the maximum steel ${"%.0f".format(i.maxSteelMm2)} mm2)" else "") +
                ": increase the section."
            return Choice(null, reason)
        }
        return Choice(best, "Least steel: ${best.count} dia ${best.diameter} = ${"%.0f".format(best.asProvidedMm2)} mm2 (required ${"%.0f".format(i.asRequiredMm2)} mm2).")
    }

    fun safer(i: Input): Choice {
        val e = economic(i)
        val base = e.fit ?: return e
        val more = check(i, base.diameter, base.count + 2)
        return if (more.fits) Choice(more, "Economic choice plus one pair of bars: ${more.count} dia ${more.diameter} = ${"%.0f".format(more.asProvidedMm2)} mm2, ratio ${"%.2f".format(more.ratioPercent)}%.")
        else Choice(base, "No larger option fits (${more.countError}). Economic choice kept.", false)
    }
}
