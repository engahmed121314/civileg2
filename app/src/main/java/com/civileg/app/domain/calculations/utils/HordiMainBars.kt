package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.detailing.SlabBarDetailing

/**
 * Rib main bottom bars as adopted bar groups, with stock splitting, laps and field cranks from the shared
 * [SlabBarDetailing] helper, so cut lengths agree with every other slab page. No length is computed here.
 *
 * Field crank rule (50% of the bars, 45 degrees): the page's support condition decides whether it applies.
 * Simply supported, one end continuous and both ends continuous cranks; a continuous end is an interior panel end
 * (L/5), a discontinuous end an edge panel end (L/7). A cantilever and an unspecified condition keep straight bars.
 * Crank rise = rib height - 2 x cover - bar diameter (bottom bar level to top bar level).
 */
object HordiMainBars {
    const val FIELD_CRANK_FRACTION = 0.5

    fun codeFor(name: String): SlabBarDetailing.Code = when {
        name.uppercase().startsWith("SBC") -> SlabBarDetailing.Code.SBC
        name.uppercase().startsWith("ACI") -> SlabBarDetailing.Code.ACI
        else -> SlabBarDetailing.Code.ECP
    }

    /** Panel ends for the crank point, or null when the support condition gives no crank. */
    fun panelEnds(support: SlabSupportCondition): Pair<SlabBarDetailing.PanelEnd, SlabBarDetailing.PanelEnd>? = when (support) {
        SlabSupportCondition.SIMPLY_SUPPORTED -> SlabBarDetailing.PanelEnd.EDGE to SlabBarDetailing.PanelEnd.EDGE
        SlabSupportCondition.ONE_END_CONTINUOUS -> SlabBarDetailing.PanelEnd.INTERIOR to SlabBarDetailing.PanelEnd.EDGE
        SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> SlabBarDetailing.PanelEnd.INTERIOR to SlabBarDetailing.PanelEnd.INTERIOR
        SlabSupportCondition.CANTILEVER, SlabSupportCondition.UNSPECIFIED -> null
    }

    /** Rise of the field crank, mm: rib height - 2 x cover - bar diameter. 0 when that is not positive. */
    fun crankRiseMm(totalMm: Double, toppingMm: Double, coverMm: Double, diameterMm: Int): Double {
        val rise = (totalMm - toppingMm) - 2.0 * coverMm - diameterMm
        return if (rise.isFinite() && rise > 0.0) rise else 0.0
    }

    /**
     * @param straightLengthMm body plus end extensions, before splitting, laps and cranks.
     * @param clearSpanMm clear span between support faces, used only for the crank point.
     */
    fun groups(
        markBase: String, role: String, code: String, edition: String?, clause: String?,
        diameterMm: Int, barsPerRib: Int, ribCount: Int,
        straightLengthMm: Double, startExtensionMm: Double, endExtensionMm: Double,
        startStationMm: Double, endStationMm: Double, clearSpanMm: Double,
        fcuMpa: Double, fyMpa: Double, stockLengthMm: Double,
        support: SlabSupportCondition, totalMm: Double, toppingMm: Double, coverMm: Double
    ): List<AdoptedBarGroup> {
        val ctx = SlabBarDetailing.CodeContext(codeFor(code), fcuMpa, fyMpa)
        val ends = panelEnds(support)
        val rise = if (ends == null) 0.0 else crankRiseMm(totalMm, toppingMm, coverMm, diameterMm)
        val g = SlabBarDetailing.Group(
            mark = markBase, diameterMm = diameterMm, count = barsPerRib * ribCount,
            role = SlabBarDetailing.Role.BOTTOM, straightLengthMm = straightLengthMm,
            stockLengthMm = stockLengthMm, clearSpanMm = clearSpanMm,
            end1 = ends?.first ?: SlabBarDetailing.PanelEnd.EDGE, end2 = ends?.second ?: SlabBarDetailing.PanelEnd.EDGE,
            crankRiseMm = rise, crankFraction = if (rise > 0.0) FIELD_CRANK_FRACTION else 0.0
        )
        val planned = SlabBarDetailing.plan(listOf(g), ctx).scheduled.single()
        val pieces = planned.pieces
        return pieces.mapIndexed { i, p ->
            val cranked = p.kind == SlabBarDetailing.PieceKind.CRANKED
            AdoptedBarGroup(
                mark = if (pieces.size == 1) markBase else "$markBase-${i + 1}",
                role = role, diameterMm = diameterMm, barsPerMember = p.count, membersCount = 1,
                bodyLengthMm = p.cutLengthMm - startExtensionMm - endExtensionMm,
                startExtensionMm = startExtensionMm, endExtensionMm = endExtensionMm,
                startStationMm = startStationMm, endStationMm = endStationMm,
                code = code, edition = edition, clause = clause,
                shapeDescription = buildString {
                    append(if (cranked) "Cranked at 45 deg, crank point L/7 (edge end) or L/5 (interior end) from the support face. " else "Straight. ")
                    if (planned.lapCount > 0) append("Piece ${i % (planned.lapCount + 1) + 1} of ${planned.lapCount + 1}, lap ${"%.0f".format(planned.lapLengthMm)} mm. ")
                }.trim()
            )
        }
    }
}
