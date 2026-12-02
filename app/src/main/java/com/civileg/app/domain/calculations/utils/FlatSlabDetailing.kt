package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.RebarResult
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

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
 * Not in the schedule: exterior-edge anchorage, hooks, bent bars, laps. No value here comes from outside the figure.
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
        val extensionLabel: String
    ) {
        val weightKg: Double get() = count * lengthMm / 1000.0 * (rebar.diameter.toDouble().pow(2) / 162.0)
    }

    data class Layout(val bars: List<Bar>, val skipped: List<String>)

    private fun fullCount(stripWidthMm: Double, spacingMm: Double, coverMm: Double): Int =
        (floor((stripWidthMm - 2 * coverMm) / spacingMm).toInt() + 1).coerceAtLeast(1)

    fun layout(
        result: FlatSlabResult,
        lxMm: Double,
        lyMm: Double,
        coverMm: Double,
        columnWidthMm: Double,
        columnDepthMm: Double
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
        return Layout(bars, skipped)
    }

    /** Total schedule steel in kg, or null when any strip could not be scheduled (the quantity is then not issued). */
    fun scheduleSteelKg(result: FlatSlabResult, lxMm: Double, lyMm: Double, coverMm: Double, columnWidthMm: Double, columnDepthMm: Double): Double? {
        if (columnWidthMm <= 0.0 || columnDepthMm <= 0.0) return null
        val l = layout(result, lxMm, lyMm, coverMm, columnWidthMm, columnDepthMm)
        return if (l.skipped.isEmpty() && l.bars.isNotEmpty()) l.bars.sumOf { it.weightKg } else null
    }

    /** Items the schedule does not cover. Always non-empty: these are detailing items the code figure leaves to the designer. */
    fun exclusions(): List<String> = listOf(
        "Bent-up bar option of ECP 203-2025 Figure 7-4-b not issued: all bottom bars are straight (conservative steel)",
        "Exterior-edge anchorage (hooks or bends at the slab edge) not scheduled",
        "No laps and no hooks in the weights",
        "Panel is taken between support centre lines; bars of neighbouring panels are not merged"
    )
}
